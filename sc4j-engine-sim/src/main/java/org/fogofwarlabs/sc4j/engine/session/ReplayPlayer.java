package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.BooleanSupplier;

/**
 * Plays a recorded game back without any presentation: the {@link SimulationDriver} of a replay session
 * ({@link SessionFactory#createReplay}). The player runs the game's ticks through a {@link Timeline} with the replay's {@link TickInputs}
 * (for an engine replay its {@link org.fogofwarlabs.sc4j.engine.replay.ReplayInputs}, which also compare the recorded checkpoints) from the
 * game's tick when the player is created up to the replay's end tick, and paces them in real time with its {@link SimulationPacer}: play,
 * pause and speed. {@link #seek} brings the game to any tick of the replay: forward by running the ticks, back by restoring the nearest
 * earlier snapshot of the timeline and running the ticks from there.
 * <p>
 * The inputs of a replay never change, so the player never confirms its timeline: the timeline keeps a snapshot every
 * {@link #getSnapshotInterval() snapshot interval} ticks and a reference to the inputs for every tick it ran. The player confirms the effects
 * of every tick it reached in the simulation's journal ({@link Simulation#confirm}), so the effects of a tick that runs again after a seek
 * play again.
 * <p>
 * A headless run calls {@link #runTick} until {@link #isFinished()}; a client calls {@link #update} with the time between two frames. The player
 * is not thread-safe; it runs on the game's thread.
 */
public final class ReplayPlayer implements SimulationDriver {
    /**
     * The ticks between two snapshots of a player created without its own interval.
     */
    public static final int DEFAULT_SNAPSHOT_INTERVAL = 1000;

    private final @NotNull TickInputs inputs;
    private final int startTick;
    private final int endTick;

    private final @NotNull Timeline timeline;
    private final @NotNull SimulationPacer pacer;
    private final @NotNull BooleanSupplier tickRunner;

    /**
     * Creates a {@link ReplayPlayer} instance at the game's tick with a snapshot every {@value #DEFAULT_SNAPSHOT_INTERVAL} ticks.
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
     * Creates a {@link ReplayPlayer} instance at the game's tick.
     *
     * @param game             the game, created from the replay's setup and brought to the replay's start, between ticks
     * @param inputs           the inputs of the replay
     * @param endTick          the tick the replay ends at, the first tick it does not run
     * @param snapshotInterval the ticks between two snapshots of the timeline, at least {@code 1}: a seek back runs at most that many ticks
     *                         before its target
     * @throws IllegalArgumentException if the end tick lies before the game's tick or the interval is below {@code 1}
     */
    public ReplayPlayer(@NotNull Game game, @NotNull TickInputs inputs, int endTick, int snapshotInterval) {
        int start = game.getClock().getTick();

        if (endTick < start) {
            throw Exceptions.newIllegalArgumentException("The replay ends at tick {0}, before its start tick {1}.", endTick, start);
        }

        this.inputs    = inputs;
        this.startTick = start;
        this.endTick   = endTick;

        this.timeline   = new Timeline(game, snapshotInterval);
        this.pacer      = new SimulationPacer(game.getDefinition().getTickRate());
        this.tickRunner = this::runTick;
    }

    /**
     * @return the simulation of the replayed game, which the player's timeline runs
     */
    @Override
    public @NotNull Simulation getSimulation() {
        return this.timeline.getSimulation();
    }

    /**
     * @return the timeline the player runs the ticks through
     */
    public @NotNull Timeline getTimeline() {
        return this.timeline;
    }

    /**
     * @return the pacer of the playback: its speed and whether it is paused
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
     * @return the ticks between two snapshots of the timeline
     */
    public int getSnapshotInterval() {
        return this.timeline.getSnapshotInterval();
    }

    /**
     * @return the first tick of the playback: the game's tick when the player was created
     */
    public int getStartTick() {
        return this.startTick;
    }

    /**
     * @return the tick the replay ends at, the first tick the player does not run
     */
    public int getEndTick() {
        return this.endTick;
    }

    /**
     * @return the tick the playback reached, the tick that runs next
     */
    public int getTick() {
        return this.timeline.getTick();
    }

    /**
     * @return {@code true} if the playback reached the replay's end tick, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.timeline.getTick() >= this.endTick;
    }


    /**
     * Runs the next tick of the playback: a tick of the timeline again after a seek back, otherwise the next tick of the replay.
     *
     * @return {@code true} if a tick ran, {@code false} at the end of the replay
     * @throws UncheckedIOException if a snapshot does not restore
     */
    @Override
    public boolean runTick() {
        Timeline current = this.timeline;

        if (current.getTick() >= this.endTick) {
            return false;
        }

        if (current.getTick() < current.getPresentTick()) {
            current.resimulate(1);
        } else {
            current.advance(this.inputs);
            current.getSimulation().confirm(current.getPresentTick());
        }

        return true;
    }

    /**
     * Plays the ticks that some elapsed time allows at the playback speed through the pacer; a paused playback runs none.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     * @return the ticks that ran
     * @throws UncheckedIOException if a snapshot does not restore
     */
    public int update(long elapsedMilliseconds) {
        return this.pacer.update(elapsedMilliseconds, this.tickRunner);
    }

    /**
     * Brings the game to a tick of the replay at once: forward by running the ticks, back by restoring the nearest earlier snapshot and
     * running the ticks from there. The pacer keeps its speed and pause.
     *
     * @param tick the tick, limited to the replay's start and end ticks
     * @throws IOException if a snapshot does not restore; the game is then in a partly restored state
     */
    public void seek(int tick) throws IOException {
        int target = Math.clamp(tick, this.startTick, this.endTick);
        Timeline current = this.timeline;

        try {
            if (target < current.getPresentTick()) {
                current.rewind(target);
            }

            while (current.getTick() < target) {
                this.runTick();
            }
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }
    }
}
