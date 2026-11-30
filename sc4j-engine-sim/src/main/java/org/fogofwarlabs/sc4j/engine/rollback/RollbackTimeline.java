package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.controller.ControllerSource;
import org.fogofwarlabs.sc4j.engine.controller.PlayerController;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Rolls one game back and runs it again, without any network: the shared core of a {@link RollbackSession} and of a replay seek. The timeline
 * runs the ticks of its game with their {@link TickCommands} and keeps the commands of every tick it can still reach. Before a run of a
 * tick whose commands are not confirmed yet it captures the game's state into a ring of reused {@link StateSnapshotBuffer}s: every
 * {@link #getSnapshotInterval()}-th tick, and any tick with no snapshot within one interval before it. A snapshot is captured between ticks,
 * before the tick's commands, and holds the state hash of the tick.
 * <ul>
 *     <li>{@link #advance} runs the next new tick with its commands;</li>
 *     <li>{@link #setCommands} replaces the commands of a tick; a tick that ran is dirty from then on;</li>
 *     <li>{@link #resimulate} restores the nearest snapshot at or before the first dirty tick and runs the ticks up to the present again, at
 *     most a budget of ticks per call;</li>
 *     <li>{@link #rewind} restores the nearest snapshot at or before a tick and runs the ticks up to it;</li>
 *     <li>{@link #confirm} makes the commands of the ticks below a count final: the timeline releases the snapshots no rewind needs any more and
 *     confirms the effects of the ticks that ran with final commands.</li>
 * </ul>
 * The game's command source asks only the timeline's {@link #getController()}, which hands over the commands of the running tick. The effects
 * of the ticks that may run again go through the timeline's {@link TickEffects} journal, fed by its {@link TickListener}; the timeline
 * measures its captures, restores and simulation in its {@link RollbackCosts}. An owner that never confirms (a replay viewer) keeps every
 * snapshot and the commands of every tick, so its timeline rewinds to any tick it ran.
 * <p>
 * Determinism contract: the game state is complete in the game's snapshot, the commands of a tick depend only on the tick and the game, and a
 * tick listener only reads. The timeline is not thread-safe; it runs on the game's thread.
 */
public final class RollbackTimeline {
    /**
     * The ticks between two snapshots of a timeline created without its own interval: a snapshot before every tick.
     */
    public static final int DEFAULT_SNAPSHOT_INTERVAL = 1;
    /**
     * The value of a tick that names none, above every tick.
     */
    private static final int NO_TICK = Integer.MAX_VALUE;
    /**
     * The value of a snapshot tick when the timeline holds no snapshot, below every tick.
     */
    private static final int NO_SNAPSHOT = Integer.MIN_VALUE;
    /**
     * The first capacity of the rings of commands and snapshots, a power of two.
     */
    private static final int INITIAL_CAPACITY = 16;

    private static final @NotNull Logger LOGGER = Logger.of(RollbackTimeline.class);

    /**
     * Hands over the commands of the running tick.
     */
    private final class TimelineController implements PlayerController {
        /**
         * @return where the commands of this controller come from, the timeline's source
         */
        @Override
        public @NotNull ControllerSource getSource() {
            return RollbackTimeline.this.source;
        }

        /**
         * Hands over the commands due at the tick about to run, in their order: the commands of the running tick.
         *
         * @param game the game
         * @param sink the sink of the commands
         * @throws IllegalStateException if the game runs a tick outside the timeline
         */
        @Override
        public void collectCommands(@NotNull Game game, @NotNull CommandSink sink) {
            TickCommands commands = RollbackTimeline.this.running;

            if (commands == null) {
                throw Exceptions.newIllegalStateException("The game runs a tick outside its rollback timeline.");
            }

            commands.submitCommands(game, RollbackTimeline.this.runningTick, sink);
        }
    }

    private final @NotNull ControllerSource source;
    private final int snapshotInterval;

    private final @NotNull TimelineController controller;
    private final @NotNull TickEffects effects;
    private final @NotNull RollbackCosts costs;

    private @Nullable TickCommands @NotNull [] commands;
    private @Nullable StateSnapshotBuffer @NotNull [] snapshots;
    private int @NotNull [] snapshotTicks;
    private int snapshotStart;
    private int snapshotCount;

    private @Nullable TickListener tickListener;
    private int tick;
    private int present;
    private int confirmed;
    private int dirty;
    private @Nullable TickCommands running;
    private int runningTick;
    private int rollbackCount;
    private int resimulatedTicks;

    /**
     * Creates a {@link RollbackTimeline} instance before the first tick, with a snapshot before every tick that is not confirmed yet.
     *
     * @param source where the commands of the timeline's controller come from, for example {@link ControllerSource#NETWORK}
     */
    public RollbackTimeline(@NotNull ControllerSource source) {
        this(source, DEFAULT_SNAPSHOT_INTERVAL);
    }

    /**
     * Creates a {@link RollbackTimeline} instance before the first tick.
     *
     * @param source           where the commands of the timeline's controller come from, for example {@link ControllerSource#NETWORK}
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}: a rewind restores at most that many ticks before its
     *                         target and runs the ticks between again
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public RollbackTimeline(@NotNull ControllerSource source, int snapshotInterval) {
        if (snapshotInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
        }

        this.source           = source;
        this.snapshotInterval = snapshotInterval;

        this.controller = new TimelineController();
        this.effects    = new TickEffects();
        this.costs      = new RollbackCosts();

        this.commands      = new TickCommands[INITIAL_CAPACITY];
        this.snapshots     = new StateSnapshotBuffer[INITIAL_CAPACITY];
        this.snapshotTicks = new int[INITIAL_CAPACITY];
        this.snapshotStart = 0;
        this.snapshotCount = 0;

        this.tickListener     = null;
        this.tick             = 0;
        this.present          = 0;
        this.confirmed        = 0;
        this.dirty            = NO_TICK;
        this.running          = null;
        this.runningTick      = 0;
        this.rollbackCount    = 0;
        this.resimulatedTicks = 0;
    }

    /**
     * @return the ticks between two snapshots
     */
    public int getSnapshotInterval() {
        return this.snapshotInterval;
    }

    /**
     * @return the controller that hands over the commands of the running tick, the only one the game's command source asks
     */
    public @NotNull PlayerController getController() {
        return this.controller;
    }

    /**
     * @return the journal of the effects of the ticks that may run again
     */
    public @NotNull TickEffects getEffects() {
        return this.effects;
    }

    /**
     * @return the measured costs of the timeline's captures, restores and simulation
     */
    public @NotNull RollbackCosts getCosts() {
        return this.costs;
    }

    /**
     * Sets the listener of the ticks the timeline runs, including the runs again after a restore, and of its restores.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setTickListener(@Nullable TickListener listener) {
        this.tickListener = listener;
    }

    /**
     * @return the tick of the game in the current timeline, the tick that runs next
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the ticks of the timeline: the present that a re-simulation reaches, {@link #getTick()} or later after a restore
     */
    public int getPresentTick() {
        return this.present;
    }

    /**
     * @return the ticks whose commands are final
     */
    public int getConfirmedTick() {
        return this.confirmed;
    }

    /**
     * @return the oldest tick a rewind reaches: the tick of the oldest snapshot the timeline holds, or {@link #getTick()} without one
     */
    public int getOldestTick() {
        return this.snapshotCount > 0 ? this.getSnapshotTick(0) : this.tick;
    }

    /**
     * @return {@code true} if a tick that ran got other commands since, so that the ticks from there run again, {@code false} otherwise
     */
    public boolean isDirty() {
        return this.dirty != NO_TICK;
    }

    /**
     * @return the snapshots the timeline holds
     */
    public int getSnapshotCount() {
        return this.snapshotCount;
    }

    /**
     * Tests whether the timeline holds a snapshot of the game before a tick.
     *
     * @param tick the tick
     * @return {@code true} if the timeline holds a snapshot of the tick, {@code false} otherwise
     */
    public boolean hasSnapshot(int tick) {
        int index = this.findSnapshot(tick);

        return index >= 0 && this.getSnapshotTick(index) == tick;
    }

    /**
     * Returns the state hash of the snapshot of a tick: the game's state hash at the tick's command point.
     *
     * @param tick the tick
     * @return the state hash
     * @throws IllegalStateException if the timeline holds no snapshot of the tick
     */
    public long getSnapshotHash(int tick) {
        int index = this.findSnapshot(tick);

        if (index < 0 || this.getSnapshotTick(index) != tick) {
            throw Exceptions.newIllegalStateException("The rollback timeline holds no snapshot of tick {0}.", tick);
        }

        return this.requireSnapshot(index).getStateHash();
    }

    /**
     * @return the restores of the game to an earlier tick so far
     */
    public int getRollbackCount() {
        return this.rollbackCount;
    }

    /**
     * @return the ticks run again after restores so far
     */
    public int getResimulatedTicks() {
        return this.resimulatedTicks;
    }


    /**
     * Runs the next new tick at the present with its commands: the timeline keeps them for the runs again of the tick.
     *
     * @param game     the game of the timeline
     * @param commands the commands of the tick
     * @throws IllegalStateException if the game is not at the present or a tick is dirty
     */
    public void advance(@NotNull Game game, @NotNull TickCommands commands) {
        if (this.tick != this.present || this.dirty != NO_TICK) {
            throw Exceptions.newIllegalStateException("The rollback timeline runs a new tick only at its present {0} without dirty tick, not at {1}.",
                                                      this.present, this.tick);
        }

        this.ensureCommandCapacity(this.present + 1 - this.getOldestTick());
        this.commands[this.present & (this.commands.length - 1)] = commands;
        this.runTick(game);
    }

    /**
     * Replaces the commands of a tick of the timeline. A tick that ran is dirty from then on: the next {@link #resimulate} restores the
     * game to it and runs it again, also when the same commands object holds other commands now.
     *
     * @param tick     the tick, from {@link #getConfirmedTick()} and {@link #getOldestTick()} up to before {@link #getPresentTick()}
     * @param commands the commands of the tick
     * @throws IllegalArgumentException if the tick is confirmed or outside the timeline
     */
    public void setCommands(int tick, @NotNull TickCommands commands) {
        if (tick < this.confirmed || tick < this.getOldestTick() || tick >= this.present) {
            throw Exceptions.newIllegalArgumentException("The rollback timeline reaches ticks {0} to {1} confirmed below {2}, not tick {3}.",
                                                         this.getOldestTick(), this.present - 1, this.confirmed, tick);
        }

        this.commands[tick & (this.commands.length - 1)] = commands;

        if (tick < this.tick) {
            this.dirty = Math.min(this.dirty, tick);
        }
    }

    /**
     * Brings the game up to the present: restores the nearest snapshot at or before the first dirty tick, if a tick is dirty, and runs the ticks
     * up to the present again, at most a budget of ticks; a longer re-simulation continues at the next call.
     *
     * @param game   the game of the timeline
     * @param budget the most ticks this call runs, at least {@code 1}
     * @return {@code true} if the game reached the present, {@code false} if the re-simulation continues at the next call
     * @throws IllegalArgumentException if the budget is below {@code 1}
     * @throws IllegalStateException    if the timeline holds no snapshot at or before the dirty tick
     * @throws UncheckedIOException     if a snapshot does not restore
     */
    public boolean resimulate(@NotNull Game game, int budget) {
        if (budget < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid re-simulation budget: {0}", budget);
        }

        if (this.dirty != NO_TICK) {
            this.restore(game, this.dirty);
        }

        int remaining = budget;

        while (this.tick < this.present) {
            if (remaining == 0) {
                return false;
            }

            this.runTick(game);
            this.resimulatedTicks++;
            remaining--;
        }

        return true;
    }

    /**
     * Brings the game to a tick of the timeline: restores the nearest snapshot at or before the tick, or at or before the first dirty tick
     * if that is earlier, when the game is past it, and runs the ticks up to it. The ticks after it stay in the timeline; {@link #resimulate}
     * runs them again.
     *
     * @param game the game of the timeline
     * @param tick the tick, from {@link #getOldestTick()} up to {@link #getPresentTick()}
     * @throws IllegalArgumentException if the tick is outside the timeline
     * @throws IllegalStateException    if the timeline holds no snapshot at or before the restored tick
     * @throws UncheckedIOException     if a snapshot does not restore
     */
    public void rewind(@NotNull Game game, int tick) {
        if (tick < this.getOldestTick() || tick > this.present) {
            throw Exceptions.newIllegalArgumentException("The rollback timeline reaches ticks {0} to {1}, not tick {2}.", this.getOldestTick(),
                                                         this.present, tick);
        }

        int target = Math.min(tick, this.dirty);

        if (target < this.tick) {
            this.restore(game, target);
        }

        while (this.tick < tick) {
            this.runTick(game);
            this.resimulatedTicks++;
        }
    }

    /**
     * Makes the commands of the ticks below a count final: no {@link #setCommands} reaches them any more, and the ticks from there on are
     * captured before they run. The timeline releases the snapshots that no rewind needs any more and confirms the effects of the ticks that
     * ran with final commands.
     *
     * @param ticks the ticks whose commands are final, a count lower than the current one changes nothing
     */
    public void confirm(int ticks) {
        if (ticks <= this.confirmed) {
            return;
        }

        this.confirmed = ticks;
        this.releaseSnapshots();
        this.effects.confirm(Math.min(this.confirmed, this.getOldestTick()));
    }

    /**
     * Runs the tick {@link #tick}: lets its commands prepare, captures its snapshot if its commands are not final and the snapshot interval
     * asks for one, and runs the game's tick; the timeline's tick then follows the game's clock.
     */
    private void runTick(@NotNull Game game) {
        int tick = this.tick;
        TickCommands tickCommands = this.commands[tick & (this.commands.length - 1)];

        if (game.getClock().getTick() != tick) {
            throw Exceptions.newIllegalStateException("The game is at tick {0}, outside its rollback timeline at tick {1}.",
                                                      game.getClock().getTick(), tick);
        }

        if (tickCommands == null) {
            throw Exceptions.newIllegalStateException("The rollback timeline holds no commands of tick {0}.", tick);
        }

        tickCommands.prepareRun(game, tick);

        if (tick >= this.confirmed && this.isCaptureTick(tick)) {
            this.capture(game, tick);
        }

        long start = System.nanoTime();

        this.running     = tickCommands;
        this.runningTick = tick;

        try {
            game.getTickRunner().runTick();
        } finally {
            this.running = null;
        }

        this.costs.addSimulation(System.nanoTime() - start);

        this.tick    = game.getClock().getTick();
        this.present = Math.max(this.present, this.tick);

        TickListener listener = this.tickListener;

        if (listener != null) {
            listener.onTick(game, tick);
        }

        this.effects.endTick(tick);
        this.releaseSnapshots();
        this.effects.confirm(Math.min(this.confirmed, this.getOldestTick()));
    }

    /**
     * Restores the nearest snapshot at or before a tick and drops the later ones; the ticks from there up to the present run again.
     */
    private void restore(@NotNull Game game, int target) {
        int index = this.findSnapshot(target);

        if (index < 0) {
            throw Exceptions.newIllegalStateException("The rollback timeline holds no snapshot at or before tick {0}.", target);
        }

        int tick = this.getSnapshotTick(index);
        long start = System.nanoTime();

        try {
            this.requireSnapshot(index).restore(game);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.costs.addRestore(System.nanoTime() - start);
        this.rollbackCount++;
        LOGGER.debug("ROLLBACK: back to tick {0}, {1} ticks run again.", tick, this.present - tick);

        this.snapshotCount = index + 1;
        this.tick          = game.getClock().getTick();
        this.dirty         = NO_TICK;

        this.effects.rollback(tick);

        TickListener listener = this.tickListener;

        if (listener != null) {
            listener.onRestore(game, tick);
        }
    }

    /**
     * Tests whether a run of a tick captures its snapshot: unless the timeline holds one of the tick, at every snapshot interval and when no
     * snapshot lies within one interval before the tick.
     */
    private boolean isCaptureTick(int tick) {
        int newest = this.snapshotCount > 0 ? this.getSnapshotTick(this.snapshotCount - 1) : NO_SNAPSHOT;

        if (newest == tick) {
            return false;
        }

        return tick % this.snapshotInterval == 0 || newest <= tick - this.snapshotInterval;
    }

    /**
     * Captures the game before a tick into the next buffer of the snapshot ring, between ticks: its hash is the state hash of the tick.
     */
    private void capture(@NotNull Game game, int tick) {
        if (this.snapshotCount == this.snapshots.length) {
            this.growSnapshots();
        }

        int slot = this.toSnapshotSlot(this.snapshotCount);
        StateSnapshotBuffer snapshot = this.snapshots[slot];

        if (snapshot == null) {
            snapshot = new StateSnapshotBuffer();

            this.snapshots[slot] = snapshot;
        }

        long start = System.nanoTime();

        snapshot.capture(game);
        this.costs.addCapture(System.nanoTime() - start);

        this.snapshotTicks[slot] = tick;
        this.snapshotCount++;
    }

    /**
     * Releases the snapshots that no rewind needs: those before the newest snapshot at or before the first tick whose commands may still
     * change, and that one too unless it lies within one snapshot interval of the tick. Their buffers stay in the ring for later captures.
     */
    private void releaseSnapshots() {
        int reach = Math.min(this.confirmed, this.dirty);

        while (this.snapshotCount > 0) {
            int oldest = this.getSnapshotTick(0);

            if (oldest > reach) {
                return;
            }

            boolean newer = this.snapshotCount > 1 && this.getSnapshotTick(1) <= reach;

            if (!newer && oldest > reach - this.snapshotInterval) {
                return;
            }

            this.snapshotStart = this.toSnapshotSlot(1);
            this.snapshotCount--;
        }
    }

    /**
     * Returns the index in the ring order of the newest snapshot at or before a tick, or {@code -1} if there is none.
     */
    private int findSnapshot(int tick) {
        for (int index = this.snapshotCount - 1; index >= 0; index--) {
            if (this.getSnapshotTick(index) <= tick) {
                return index;
            }
        }

        return -1;
    }

    private int getSnapshotTick(int index) {
        return this.snapshotTicks[this.toSnapshotSlot(index)];
    }

    private @NotNull StateSnapshotBuffer requireSnapshot(int index) {
        StateSnapshotBuffer snapshot = this.snapshots[this.toSnapshotSlot(index)];

        if (snapshot == null) {
            throw Exceptions.newIllegalStateException("The rollback timeline lost the buffer of snapshot {0}.", index);
        }

        return snapshot;
    }

    private int toSnapshotSlot(int index) {
        return (this.snapshotStart + index) & (this.snapshots.length - 1);
    }

    /**
     * Doubles the snapshot ring, keeping the order of its snapshots and the buffers it holds for later captures.
     */
    private void growSnapshots() {
        int capacity = this.snapshots.length;
        StateSnapshotBuffer[] grownSnapshots = new StateSnapshotBuffer[capacity * 2];
        int[] grownTicks = new int[capacity * 2];

        for (int index = 0; index < capacity; index++) {
            grownSnapshots[index] = this.snapshots[this.toSnapshotSlot(index)];
            grownTicks[index]     = this.snapshotTicks[this.toSnapshotSlot(index)];
        }

        this.snapshots     = grownSnapshots;
        this.snapshotTicks = grownTicks;
        this.snapshotStart = 0;
    }

    /**
     * Grows the ring of the commands so that it holds a number of ticks from the oldest reachable one on.
     */
    private void ensureCommandCapacity(int ticks) {
        int capacity = this.commands.length;

        if (ticks <= capacity) {
            return;
        }

        while (capacity < ticks) {
            capacity *= 2;
        }

        TickCommands[] grown = new TickCommands[capacity];

        for (int tick = this.getOldestTick(); tick < this.present; tick++) {
            grown[tick & (capacity - 1)] = this.commands[tick & (this.commands.length - 1)];
        }

        this.commands = grown;
    }
}
