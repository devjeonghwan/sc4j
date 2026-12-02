package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.PlaybackInputs;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.BooleanSupplier;

/**
 * Plays a recorded game back without any presentation: the {@link SimulationDriver} of a replay session
 * ({@link SessionFactory#createReplay}). The player runs the game's ticks with the replay's {@link TickInputs} (for an engine replay its
 * {@link org.fogofwarlabs.sc4j.engine.replay.ReplayInputs}, which also compare the recorded checkpoints) from the game's tick when the player
 * is created up to the replay's {@link ReplayEnd}, a tick known up front or a state the inputs decide, and paces them in real time with its
 * {@link SimulationPacer}: play, pause and speed.
 * <p>
 * A game that can snapshot ({@link Game#canSnapshot()}) plays through a {@link Timeline}: {@link #seek} brings the game to any tick of the
 * replay, forward by running the ticks, back by restoring the nearest earlier snapshot and running the ticks from there. The inputs of a
 * replay never change, so the player never confirms its timeline: the timeline keeps a snapshot every {@link #getSnapshotInterval() snapshot
 * interval} ticks and a reference to the inputs for every tick it ran. The player confirms the effects of every tick it reached in the
 * simulation's journal ({@link Simulation#confirm}), so the effects of a tick that runs again after a seek play again.
 * <p>
 * A game that cannot snapshot plays forward only ({@link #canSeekBack()}): the player runs the simulation directly and confirms each tick,
 * and a seek goes forward only. A seek back is refused rather than played by a restart from the setup, because only the mod that created the
 * game (its setup ticks, initializers, start snapshot, and inputs with their own stream position) can create it again; it creates a new
 * game, inputs and player for that. Each tick of a forward-only playback runs once with final inputs, so the simulation records it
 * ({@link Simulation#tick}): a {@link org.fogofwarlabs.sc4j.engine.simulation.TickRecorder} of the simulation hears every tick of the
 * playback, paused ticks included, for example a live game that records its replay. A playback through a timeline runs its ticks unrecorded,
 * since a seek back runs them again.
 * <p>
 * A replay format creates the player of its replays ({@link org.fogofwarlabs.sc4j.engine.file.GamePlayback#createPlayer}): by default over the
 * replay's inputs up to its end tick, or with the game's own inputs, end, tick listener and setup ticks.
 * <p>
 * The pause has two modes ({@link PauseMode}): a viewer pause that runs no tick, or a pause that keeps running ticks held paused
 * ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#holdTick()}): the inputs still hand over their commands, so inputs that act while
 * paused (a viewer's controls that come back through the game's own command stream) still run, and only the phases that run while paused
 * run. Paused ticks count as ticks, so that mode suits inputs that follow the game time or their own stream rather than tick numbers, with an
 * end their inputs decide.
 * <p>
 * A headless run calls {@link #runTick} until {@link #isFinished()}; a client calls {@link #update} with the time between two frames. The player
 * is not thread-safe; it runs on the game's thread.
 */
public final class ReplayPlayer implements SimulationDriver {
    /**
     * The ticks between two snapshots of a player created without its own interval.
     */
    public static final int DEFAULT_SNAPSHOT_INTERVAL = 1000;

    /**
     * Says what the pause of a player does.
     */
    public enum PauseMode {
        /**
         * A viewer pause: no tick runs while paused.
         */
        NO_TICKS,
        /**
         * Ticks keep running at the pace of the playback while paused, each held paused: the inputs hand over their commands, then only the
         * phases that run while paused run.
         */
        PAUSED_TICKS
    }

    /**
     * Hands over the commands of the replay at a tick held paused: holds the tick, then lets the replay's inputs prepare and submit it.
     */
    private final class HeldInputs implements TickInputs {
        /**
         * Holds the tick paused, then lets the replay's inputs prepare it.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(@NotNull Game game, int tick) {
            game.getClock().holdTick();
            ReplayPlayer.this.inputs.prepare(game, tick);
        }

        /**
         * Hands over the commands of the replay's inputs at the tick.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            ReplayPlayer.this.inputs.submitInputs(game, tick, sink);
        }
    }

    /**
     * Hands over the commands of the running tick of a forward-only playback: the inputs of its simulation.
     */
    private final class RunningInputs implements TickInputs {
        /**
         * Lets the running tick's inputs prepare it.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(@NotNull Game game, int tick) {
            ReplayPlayer.this.running.prepare(game, tick);
        }

        /**
         * Hands over the commands of the running tick's inputs.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            ReplayPlayer.this.running.submitInputs(game, tick, sink);
        }
    }

    private final @NotNull TickInputs inputs;
    private final @NotNull ReplayEnd end;
    private final @NotNull PauseMode pauseMode;
    private final int startTick;

    private final @NotNull Simulation simulation;
    private final @Nullable Timeline timeline;
    private final @NotNull SimulationPacer pacer;
    private final @NotNull TickInputs heldInputs;
    private final @NotNull BooleanSupplier tickRunner;
    private final @NotNull BooleanSupplier pausedTickRunner;
    private @NotNull TickInputs running;
    private boolean paused;

    /**
     * Creates a {@link ReplayPlayer} instance at the game's tick with a snapshot every {@value #DEFAULT_SNAPSHOT_INTERVAL} ticks and a pause
     * that runs no tick.
     *
     * @param game    the game, created from the replay's setup and brought to the replay's start, between ticks
     * @param inputs  the inputs of the replay
     * @param endTick the tick the replay ends at, the first tick it does not run
     * @throws IllegalArgumentException if the end tick lies before the game's tick
     */
    public ReplayPlayer(@NotNull Game game, @NotNull TickInputs inputs, int endTick) {
        this(game, inputs, endTick, DEFAULT_SNAPSHOT_INTERVAL);
    }

    /**
     * Creates a {@link ReplayPlayer} instance at the game's tick with a pause that runs no tick.
     *
     * @param game             the game, created from the replay's setup and brought to the replay's start, between ticks
     * @param inputs           the inputs of the replay
     * @param endTick          the tick the replay ends at, the first tick it does not run
     * @param snapshotInterval the ticks between two snapshots of the timeline, at least {@code 1}: a seek back runs at most that many ticks
     *                         before its target
     * @throws IllegalArgumentException if the end tick lies before the game's tick or the interval is below {@code 1}
     */
    public ReplayPlayer(@NotNull Game game, @NotNull TickInputs inputs, int endTick, int snapshotInterval) {
        this(new Simulation(game), inputs, ReplayEnd.atTick(endTick), PauseMode.NO_TICKS, snapshotInterval);
    }

    /**
     * Creates a {@link ReplayPlayer} instance at the game's tick over a simulation created without inputs, before its first regular tick
     * (after the game's setup ticks): the player binds the simulation's inputs.
     *
     * @param simulation       the simulation of the game, created from the replay's setup and brought to the replay's start, without inputs
     * @param inputs           the inputs of the replay
     * @param end              where the replay ends
     * @param pauseMode        what the pause does
     * @param snapshotInterval the ticks between two snapshots of the timeline of a game that can snapshot, at least {@code 1}: a seek back
     *                         runs at most that many ticks before its target
     * @throws IllegalArgumentException if the end tick is known and lies before the game's tick, or the interval is below {@code 1}
     * @throws IllegalStateException    if the simulation is bound to its inputs already or ran a regular tick
     */
    public ReplayPlayer(@NotNull Simulation simulation, @NotNull TickInputs inputs, @NotNull ReplayEnd end, @NotNull PauseMode pauseMode,
                        int snapshotInterval) {
        Game game = simulation.getGame();
        int start = game.getClock().getTick();

        if (end.getTick() != ReplayEnd.UNKNOWN_TICK && end.getTick() < start) {
            throw Exceptions.newIllegalArgumentException("The replay ends at tick {0}, before its start tick {1}.", end.getTick(), start);
        }

        if (snapshotInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
        }

        this.inputs    = inputs;
        this.end       = end;
        this.pauseMode = pauseMode;
        this.startTick = start;

        this.simulation       = simulation;
        this.timeline         = game.canSnapshot() ? new Timeline(simulation, snapshotInterval) : null;
        this.pacer            = new SimulationPacer(game.getDefinition().getTickRate());
        this.heldInputs       = new HeldInputs();
        this.tickRunner       = this::runTick;
        this.pausedTickRunner = this::runPausedTick;
        this.running          = inputs;
        this.paused           = false;

        if (this.timeline == null) {
            simulation.setInputs(new RunningInputs());
        }
    }

    /**
     * @return the simulation of the replayed game, which the player runs
     */
    @Override
    public @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return the timeline the player runs the ticks through, or {@code null} for a game that cannot snapshot, which plays forward only
     */
    public @Nullable Timeline findTimeline() {
        return this.timeline;
    }

    /**
     * @return {@code true} if a seek may go back (the game can snapshot), {@code false} if the playback runs forward only
     */
    public boolean canSeekBack() {
        return this.timeline != null;
    }

    /**
     * @return the pacer of the playback: its speed and its current tick rate
     */
    public @NotNull SimulationPacer getPacer() {
        return this.pacer;
    }

    /**
     * @return the inputs of the replay
     */
    public @NotNull TickInputs getInputs() {
        return this.inputs;
    }

    /**
     * @return the state hash checkpoints of the recording the playback did not reach so far: those of the replay's inputs when they compare
     *         checkpoints ({@link PlaybackInputs#getMismatchCount()}), {@code 0} otherwise
     */
    public int getMismatchCount() {
        return this.inputs instanceof PlaybackInputs playbackInputs ? playbackInputs.getMismatchCount() : 0;
    }

    /**
     * @return where the replay ends
     */
    public @NotNull ReplayEnd getEnd() {
        return this.end;
    }

    /**
     * @return what the pause does
     */
    public @NotNull PauseMode getPauseMode() {
        return this.pauseMode;
    }

    /**
     * @return {@code true} if the playback is paused, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Pauses or resumes the playback: while paused, {@link #update} runs no tick or ticks held paused, as the {@link PauseMode} says.
     *
     * @param paused whether the playback pauses
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * @return the ticks between two snapshots of the timeline, {@code 0} for a playback that runs forward only
     */
    public int getSnapshotInterval() {
        return this.timeline != null ? this.timeline.getSnapshotInterval() : 0;
    }

    /**
     * @return the first tick of the playback: the game's tick when the player was created
     */
    public int getStartTick() {
        return this.startTick;
    }

    /**
     * @return the tick the replay ends at, the first tick the player does not run, or {@link ReplayEnd#UNKNOWN_TICK} if the inputs decide the
     *         end
     */
    public int getEndTick() {
        return this.end.getTick();
    }

    /**
     * @return the tick the playback reached, the tick that runs next
     */
    public int getTick() {
        return this.timeline != null ? this.timeline.getTick() : this.simulation.getTick();
    }

    /**
     * @return {@code true} if the playback reached the replay's end, so that no further tick of the playback runs, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.end.isReached(this.simulation.getGame(), false);
    }


    /**
     * Runs the next tick of the playback: a tick of the timeline again after a seek back, otherwise the next tick of the replay.
     *
     * @return {@code true} if a tick ran, {@code false} at the end of the replay
     * @throws UncheckedIOException if a snapshot does not restore
     */
    @Override
    public boolean runTick() {
        if (this.end.isReached(this.simulation.getGame(), false)) {
            return false;
        }

        Timeline current = this.timeline;

        if (current != null && current.getTick() < current.getPresentTick()) {
            current.resimulate(1);
        } else {
            this.runNewTick(this.inputs);
        }

        return true;
    }

    /**
     * Runs the next tick of the playback held paused ({@link PauseMode#PAUSED_TICKS}): the inputs hand over their commands, then only the
     * phases that run while paused run. After a seek back the ticks after the playback's tick are dropped first, so that the playback goes on
     * from there.
     *
     * @return {@code true} if a tick ran, {@code false} if the replay's end lets no paused tick run
     */
    public boolean runPausedTick() {
        if (this.end.isReached(this.simulation.getGame(), true)) {
            return false;
        }

        Timeline current = this.timeline;

        if (current != null && current.getTick() < current.getPresentTick()) {
            current.truncate();
        }

        this.runNewTick(this.heldInputs);

        return true;
    }

    /**
     * Plays the ticks that some elapsed time allows at the playback speed through the pacer. A paused playback runs no tick, or ticks held
     * paused at the same pace ({@link PauseMode#PAUSED_TICKS}).
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     * @return the ticks that ran
     * @throws UncheckedIOException if a snapshot does not restore
     */
    public int update(long elapsedMilliseconds) {
        if (!this.paused) {
            return this.pacer.update(elapsedMilliseconds, this.tickRunner);
        }

        if (this.pauseMode == PauseMode.NO_TICKS) {
            return 0;
        }

        return this.pacer.update(elapsedMilliseconds, this.pausedTickRunner);
    }

    /**
     * Brings the game to a tick of the replay at once: forward by running the ticks up to it or the replay's end, back by restoring the
     * nearest earlier snapshot and running the ticks from there. The pacer keeps its speed and the playback its pause.
     *
     * @param tick the tick, limited to the replay's start tick and to its end tick if known
     * @throws IOException                   if a snapshot does not restore; the game is then in a partly restored state
     * @throws UnsupportedOperationException if the tick lies before the playback's tick and the playback runs forward only
     */
    public void seek(int tick) throws IOException {
        int endTick = this.end.getTick();
        int target = endTick != ReplayEnd.UNKNOWN_TICK ? Math.clamp(tick, this.startTick, endTick) : Math.max(tick, this.startTick);
        Timeline current = this.timeline;

        if (current == null && target < this.simulation.getTick()) {
            throw Exceptions.newUnsupportedOperationException("The game cannot snapshot; its replay plays forward only, not back to tick {0}.",
                                                              target);
        }

        try {
            if (current != null && target < current.getPresentTick()) {
                current.rewind(target);
            }

            while (this.getTick() < target && this.runTick()) {
                // Each run brings the game one tick closer to the target.
            }
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }
    }

    /**
     * Runs a new tick at the present with its inputs, through the timeline or, forward only, the simulation, which records it, and confirms its
     * effects.
     */
    private void runNewTick(@NotNull TickInputs tickInputs) {
        Timeline current = this.timeline;

        if (current != null) {
            current.advance(tickInputs);
            this.simulation.confirm(current.getPresentTick());

            return;
        }

        this.running = tickInputs;

        try {
            this.simulation.tick();
        } finally {
            this.running = this.inputs;
        }

        this.simulation.confirm(this.simulation.getTick());
    }
}
