package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.controller.ControllerSource;
import org.fogofwarlabs.sc4j.engine.controller.PlayerController;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Rolls one game back and runs it again, without any network: the shared core of a {@link RollbackSession} and of a replay seek. The timeline
 * runs the game loops of its game with their {@link LoopCommands} and keeps the commands of every loop it can still reach. Before a run of a
 * loop whose commands are not confirmed yet it captures the game's state into a ring of reused {@link StateSnapshotBuffer}s: every
 * {@link #getSnapshotInterval()}-th loop, and any loop with no snapshot within one interval before it. A snapshot is captured at the loop's
 * command point, with the game's random range active, and holds the state hash there.
 * <ul>
 *     <li>{@link #advance} runs the next new game loop with its commands;</li>
 *     <li>{@link #setCommands} replaces the commands of a loop; a loop that ran is dirty from then on;</li>
 *     <li>{@link #resimulate} restores the nearest snapshot at or before the first dirty loop and runs the loops up to the present again, at
 *     most a budget of loops per call;</li>
 *     <li>{@link #rewind} restores the nearest snapshot at or before a loop and runs the loops up to it;</li>
 *     <li>{@link #confirm} makes the commands of the loops below a count final: the timeline releases the snapshots no rewind needs any more and
 *     confirms the effects of the loops that ran with final commands.</li>
 * </ul>
 * The game's command source asks only the timeline's {@link #getController()}, which hands over the commands of the running loop. The effects
 * of the loops that may run again go through the timeline's {@link FrameEffects} journal, fed by its {@link FrameListener}; the timeline
 * measures its captures, restores and simulation in its {@link RollbackCosts}. An owner that never confirms (a replay viewer) keeps every
 * snapshot and the commands of every loop, so its timeline rewinds to any loop it ran.
 * <p>
 * Determinism contract: the game state is complete in the game's snapshot, the commands of a loop depend only on the loop and the game, and a
 * frame listener only reads. The timeline is not thread-safe; it runs on the game's thread.
 */
public final class RollbackTimeline {
    /**
     * The game loops between two snapshots of a timeline created without its own interval: a snapshot before every loop.
     */
    public static final int DEFAULT_SNAPSHOT_INTERVAL = 1;
    /**
     * The value of a game loop that names none, above every loop.
     */
    private static final int NO_LOOP = Integer.MAX_VALUE;
    /**
     * The value of a snapshot loop when the timeline holds no snapshot, below every loop.
     */
    private static final int NO_SNAPSHOT = Integer.MIN_VALUE;
    /**
     * The first capacity of the rings of commands and snapshots, a power of two.
     */
    private static final int INITIAL_CAPACITY = 16;

    private static final @NotNull Logger LOGGER = Logger.of(RollbackTimeline.class);

    /**
     * Hands over the commands of the running game loop.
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
         * Hands over the commands due at the frame about to run, in their order: the commands of the running game loop.
         *
         * @param game the game
         * @param sink the sink of the commands
         * @throws IllegalStateException if the game runs a loop outside the timeline
         */
        @Override
        public void collectCommands(@NotNull Game game, @NotNull CommandSink sink) {
            LoopCommands commands = RollbackTimeline.this.running;

            if (commands == null) {
                throw Exceptions.newIllegalStateException("The game runs a loop outside its rollback timeline.");
            }

            commands.submitCommands(game, RollbackTimeline.this.runningLoop, sink);
        }
    }

    private final @NotNull ControllerSource source;
    private final int snapshotInterval;

    private final @NotNull TimelineController controller;
    private final @NotNull FrameEffects effects;
    private final @NotNull RollbackCosts costs;

    private @Nullable LoopCommands @NotNull [] commands;
    private @Nullable StateSnapshotBuffer @NotNull [] snapshots;
    private int @NotNull [] snapshotLoops;
    private int snapshotStart;
    private int snapshotCount;

    private @Nullable FrameListener frameListener;
    private int frame;
    private int present;
    private int confirmed;
    private int dirty;
    private @Nullable LoopCommands running;
    private int runningLoop;
    private int rollbackCount;
    private int resimulatedFrames;

    /**
     * Creates a {@link RollbackTimeline} instance before the first game loop, with a snapshot before every loop that is not confirmed yet.
     *
     * @param source where the commands of the timeline's controller come from, for example {@link ControllerSource#NETWORK}
     */
    public RollbackTimeline(@NotNull ControllerSource source) {
        this(source, DEFAULT_SNAPSHOT_INTERVAL);
    }

    /**
     * Creates a {@link RollbackTimeline} instance before the first game loop.
     *
     * @param source           where the commands of the timeline's controller come from, for example {@link ControllerSource#NETWORK}
     * @param snapshotInterval the game loops between two snapshots, at least {@code 1}: a rewind restores at most that many loops before its
     *                         target and runs the loops between again
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public RollbackTimeline(@NotNull ControllerSource source, int snapshotInterval) {
        if (snapshotInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
        }

        this.source           = source;
        this.snapshotInterval = snapshotInterval;

        this.controller = new TimelineController();
        this.effects    = new FrameEffects();
        this.costs      = new RollbackCosts();

        this.commands      = new LoopCommands[INITIAL_CAPACITY];
        this.snapshots     = new StateSnapshotBuffer[INITIAL_CAPACITY];
        this.snapshotLoops = new int[INITIAL_CAPACITY];
        this.snapshotStart = 0;
        this.snapshotCount = 0;

        this.frameListener     = null;
        this.frame             = 0;
        this.present           = 0;
        this.confirmed         = 0;
        this.dirty             = NO_LOOP;
        this.running           = null;
        this.runningLoop       = 0;
        this.rollbackCount     = 0;
        this.resimulatedFrames = 0;
    }

    /**
     * @return the game loops between two snapshots
     */
    public int getSnapshotInterval() {
        return this.snapshotInterval;
    }

    /**
     * @return the controller that hands over the commands of the running game loop, the only one the game's command source asks
     */
    public @NotNull PlayerController getController() {
        return this.controller;
    }

    /**
     * @return the journal of the effects of the game loops that may run again
     */
    public @NotNull FrameEffects getEffects() {
        return this.effects;
    }

    /**
     * @return the measured costs of the timeline's captures, restores and simulation
     */
    public @NotNull RollbackCosts getCosts() {
        return this.costs;
    }

    /**
     * Sets the listener of the game loops the timeline runs, including the runs again after a restore, and of its restores.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setFrameListener(@Nullable FrameListener listener) {
        this.frameListener = listener;
    }

    /**
     * @return the game loops that ran in the current timeline: the loop that runs next
     */
    public int getFrame() {
        return this.frame;
    }

    /**
     * @return the game loops of the timeline: the present that a re-simulation reaches, {@link #getFrame()} or later after a restore
     */
    public int getPresentFrame() {
        return this.present;
    }

    /**
     * @return the game loops whose commands are final
     */
    public int getConfirmedFrame() {
        return this.confirmed;
    }

    /**
     * @return the oldest game loop a rewind reaches: the loop of the oldest snapshot the timeline holds, or {@link #getFrame()} without one
     */
    public int getOldestFrame() {
        return this.snapshotCount > 0 ? this.getSnapshotLoop(0) : this.frame;
    }

    /**
     * @return {@code true} if a game loop that ran got other commands since, so that the loops from there run again, {@code false} otherwise
     */
    public boolean isDirty() {
        return this.dirty != NO_LOOP;
    }

    /**
     * @return the snapshots the timeline holds
     */
    public int getSnapshotCount() {
        return this.snapshotCount;
    }

    /**
     * Tests whether the timeline holds a snapshot of the game before a game loop.
     *
     * @param loop the game loop
     * @return {@code true} if the timeline holds a snapshot of the loop, {@code false} otherwise
     */
    public boolean hasSnapshot(int loop) {
        int index = this.findSnapshot(loop);

        return index >= 0 && this.getSnapshotLoop(index) == loop;
    }

    /**
     * Returns the state hash of the snapshot of a game loop: the game's state hash at the loop's command point.
     *
     * @param loop the game loop
     * @return the state hash
     * @throws IllegalStateException if the timeline holds no snapshot of the loop
     */
    public long getSnapshotHash(int loop) {
        int index = this.findSnapshot(loop);

        if (index < 0 || this.getSnapshotLoop(index) != loop) {
            throw Exceptions.newIllegalStateException("The rollback timeline holds no snapshot of loop {0}.", loop);
        }

        return this.requireSnapshot(index).getStateHash();
    }

    /**
     * @return the restores of the game to an earlier loop so far
     */
    public int getRollbackCount() {
        return this.rollbackCount;
    }

    /**
     * @return the game loops run again after restores so far
     */
    public int getResimulatedFrames() {
        return this.resimulatedFrames;
    }


    /**
     * Runs the next new game loop at the present with its commands: the timeline keeps them for the runs again of the loop.
     *
     * @param game     the game of the timeline
     * @param commands the commands of the loop
     * @throws IllegalStateException if the game is not at the present or a loop is dirty
     */
    public void advance(@NotNull Game game, @NotNull LoopCommands commands) {
        if (this.frame != this.present || this.dirty != NO_LOOP) {
            throw Exceptions.newIllegalStateException("The rollback timeline runs a new loop only at its present {0} without dirty loop, not at loop {1}.",
                                                      this.present, this.frame);
        }

        this.ensureCommandCapacity(this.present + 1 - this.getOldestFrame());
        this.commands[this.present & (this.commands.length - 1)] = commands;
        this.runLoop(game);
    }

    /**
     * Replaces the commands of a game loop of the timeline. A loop that ran is dirty from then on: the next {@link #resimulate} restores the
     * game to it and runs it again, also when the same commands object holds other commands now.
     *
     * @param loop     the game loop, from {@link #getConfirmedFrame()} and {@link #getOldestFrame()} up to before {@link #getPresentFrame()}
     * @param commands the commands of the loop
     * @throws IllegalArgumentException if the loop is confirmed or outside the timeline
     */
    public void setCommands(int loop, @NotNull LoopCommands commands) {
        if (loop < this.confirmed || loop < this.getOldestFrame() || loop >= this.present) {
            throw Exceptions.newIllegalArgumentException("The rollback timeline reaches loops {0} to {1} confirmed below {2}, not loop {3}.",
                                                         this.getOldestFrame(), this.present - 1, this.confirmed, loop);
        }

        this.commands[loop & (this.commands.length - 1)] = commands;

        if (loop < this.frame) {
            this.dirty = Math.min(this.dirty, loop);
        }
    }

    /**
     * Brings the game up to the present: restores the nearest snapshot at or before the first dirty loop, if a loop is dirty, and runs the loops
     * up to the present again, at most a budget of loops; a longer re-simulation continues at the next call.
     *
     * @param game   the game of the timeline
     * @param budget the most game loops this call runs, at least {@code 1}
     * @return {@code true} if the game reached the present, {@code false} if the re-simulation continues at the next call
     * @throws IllegalArgumentException if the budget is below {@code 1}
     * @throws IllegalStateException    if the timeline holds no snapshot at or before the dirty loop
     * @throws UncheckedIOException     if a snapshot does not restore
     */
    public boolean resimulate(@NotNull Game game, int budget) {
        if (budget < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid re-simulation budget: {0}", budget);
        }

        if (this.dirty != NO_LOOP) {
            this.restore(game, this.dirty);
        }

        int remaining = budget;

        while (this.frame < this.present) {
            if (remaining == 0) {
                return false;
            }

            this.runLoop(game);
            this.resimulatedFrames++;
            remaining--;
        }

        return true;
    }

    /**
     * Brings the game to a game loop of the timeline: restores the nearest snapshot at or before the loop, or at or before the first dirty loop
     * if that is earlier, when the game is past it, and runs the loops up to it. The loops after it stay in the timeline; {@link #resimulate}
     * runs them again.
     *
     * @param game the game of the timeline
     * @param loop the game loop, from {@link #getOldestFrame()} up to {@link #getPresentFrame()}
     * @throws IllegalArgumentException if the loop is outside the timeline
     * @throws IllegalStateException    if the timeline holds no snapshot at or before the restored loop
     * @throws UncheckedIOException     if a snapshot does not restore
     */
    public void rewind(@NotNull Game game, int loop) {
        if (loop < this.getOldestFrame() || loop > this.present) {
            throw Exceptions.newIllegalArgumentException("The rollback timeline reaches loops {0} to {1}, not loop {2}.", this.getOldestFrame(),
                                                         this.present, loop);
        }

        int target = Math.min(loop, this.dirty);

        if (target < this.frame) {
            this.restore(game, target);
        }

        while (this.frame < loop) {
            this.runLoop(game);
            this.resimulatedFrames++;
        }
    }

    /**
     * Makes the commands of the game loops below a count final: no {@link #setCommands} reaches them any more, and the loops from there on are
     * captured before they run. The timeline releases the snapshots that no rewind needs any more and confirms the effects of the loops that
     * ran with final commands.
     *
     * @param loops the game loops whose commands are final, a count lower than the current one changes nothing
     */
    public void confirm(int loops) {
        if (loops <= this.confirmed) {
            return;
        }

        this.confirmed = loops;
        this.releaseSnapshots();
        this.effects.confirm(Math.min(this.confirmed, this.getOldestFrame()));
    }

    /**
     * Runs the loop {@link #frame}: lets its commands prepare, captures its snapshot if its commands are not final and the snapshot interval
     * asks for one, and runs the game's frame.
     */
    private void runLoop(@NotNull Game game) {
        int loop = this.frame;
        LoopCommands loopCommands = this.commands[loop & (this.commands.length - 1)];

        if (loopCommands == null) {
            throw Exceptions.newIllegalStateException("The rollback timeline holds no commands of loop {0}.", loop);
        }

        loopCommands.prepareRun(game, loop);

        if (loop >= this.confirmed && this.isCaptureLoop(loop)) {
            this.capture(game, loop);
        }

        long start = System.nanoTime();

        this.running     = loopCommands;
        this.runningLoop = loop;

        try {
            game.getFrameRunner().runFrame();
        } finally {
            this.running = null;
        }

        this.costs.addSimulation(System.nanoTime() - start);

        this.frame++;
        this.present = Math.max(this.present, this.frame);

        FrameListener listener = this.frameListener;

        if (listener != null) {
            listener.onFrame(game, loop);
        }

        this.effects.endFrame(loop);
        this.releaseSnapshots();
        this.effects.confirm(Math.min(this.confirmed, this.getOldestFrame()));
    }

    /**
     * Restores the nearest snapshot at or before a loop and drops the later ones; the loops from there up to the present run again.
     */
    private void restore(@NotNull Game game, int target) {
        int index = this.findSnapshot(target);

        if (index < 0) {
            throw Exceptions.newIllegalStateException("The rollback timeline holds no snapshot at or before loop {0}.", target);
        }

        int loop = this.getSnapshotLoop(index);
        long start = System.nanoTime();

        try {
            this.requireSnapshot(index).restore(game);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        // The game is between two frames again, where the random range is inactive.
        game.getRandom().setActive(false);
        this.costs.addRestore(System.nanoTime() - start);
        this.rollbackCount++;
        LOGGER.debug("ROLLBACK: back to loop {0}, {1} loops run again.", loop, this.present - loop);

        this.snapshotCount = index + 1;
        this.frame         = loop;
        this.dirty         = NO_LOOP;

        this.effects.rollback(loop);

        FrameListener listener = this.frameListener;

        if (listener != null) {
            listener.onRestore(game, loop);
        }
    }

    /**
     * Tests whether a run of a loop captures its snapshot: unless the timeline holds one of the loop, at every snapshot interval and when no
     * snapshot lies within one interval before the loop.
     */
    private boolean isCaptureLoop(int loop) {
        int newest = this.snapshotCount > 0 ? this.getSnapshotLoop(this.snapshotCount - 1) : NO_SNAPSHOT;

        if (newest == loop) {
            return false;
        }

        return loop % this.snapshotInterval == 0 || newest <= loop - this.snapshotInterval;
    }

    /**
     * Captures the game before a loop into the next buffer of the snapshot ring, at the loop's command point.
     */
    private void capture(@NotNull Game game, int loop) {
        if (this.snapshotCount == this.snapshots.length) {
            this.growSnapshots();
        }

        int slot = this.toSnapshotSlot(this.snapshotCount);
        StateSnapshotBuffer snapshot = this.snapshots[slot];

        if (snapshot == null) {
            snapshot = new StateSnapshotBuffer();

            this.snapshots[slot] = snapshot;
        }

        DeterministicRandom random = game.getRandom();
        boolean active = random.setActive(true);

        try {
            long start = System.nanoTime();

            snapshot.capture(game);
            this.costs.addCapture(System.nanoTime() - start);
        } finally {
            random.setActive(active);
        }

        this.snapshotLoops[slot] = loop;
        this.snapshotCount++;
    }

    /**
     * Releases the snapshots that no rewind needs: those before the newest snapshot at or before the first loop whose commands may still
     * change, and that one too unless it lies within one snapshot interval of the loop. Their buffers stay in the ring for later captures.
     */
    private void releaseSnapshots() {
        int reach = Math.min(this.confirmed, this.dirty);

        while (this.snapshotCount > 0) {
            int oldest = this.getSnapshotLoop(0);

            if (oldest > reach) {
                return;
            }

            boolean newer = this.snapshotCount > 1 && this.getSnapshotLoop(1) <= reach;

            if (!newer && oldest > reach - this.snapshotInterval) {
                return;
            }

            this.snapshotStart = this.toSnapshotSlot(1);
            this.snapshotCount--;
        }
    }

    /**
     * Returns the index in the ring order of the newest snapshot at or before a loop, or {@code -1} if there is none.
     */
    private int findSnapshot(int loop) {
        for (int index = this.snapshotCount - 1; index >= 0; index--) {
            if (this.getSnapshotLoop(index) <= loop) {
                return index;
            }
        }

        return -1;
    }

    private int getSnapshotLoop(int index) {
        return this.snapshotLoops[this.toSnapshotSlot(index)];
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
        int[] grownLoops = new int[capacity * 2];

        for (int index = 0; index < capacity; index++) {
            grownSnapshots[index] = this.snapshots[this.toSnapshotSlot(index)];
            grownLoops[index]     = this.snapshotLoops[this.toSnapshotSlot(index)];
        }

        this.snapshots     = grownSnapshots;
        this.snapshotLoops = grownLoops;
        this.snapshotStart = 0;
    }

    /**
     * Grows the ring of the commands so that it holds a number of loops from the oldest reachable one on.
     */
    private void ensureCommandCapacity(int loops) {
        int capacity = this.commands.length;

        if (loops <= capacity) {
            return;
        }

        while (capacity < loops) {
            capacity *= 2;
        }

        LoopCommands[] grown = new LoopCommands[capacity];

        for (int loop = this.getOldestFrame(); loop < this.present; loop++) {
            grown[loop & (capacity - 1)] = this.commands[loop & (this.commands.length - 1)];
        }

        this.commands = grown;
    }
}
