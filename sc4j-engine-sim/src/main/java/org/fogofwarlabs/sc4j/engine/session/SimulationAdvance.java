package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * Asks a {@link SimulationControl} to run ticks of the held game ({@link SimulationControl#advance}) and holds the result. An advance serves one
 * request.
 * <p>
 * The advance stops for one reason ({@link #findStop}), which no longer changes. It is done ({@link #isDone}) at the end of the frame that shows
 * the state it stopped at ({@link SimulationControl#endFrame}); the result is complete then.
 */
public final class SimulationAdvance {
    /**
     * The time limit of an advance without one.
     */
    public static final long NO_TIME_LIMIT = 0L;

    private static final long NO_HOST_TIME = -1L;

    /**
     * Names why an advance stopped. If several reasons apply after a tick, the first of {@link #ENDED}, {@link #ERROR}, {@link #UNTIL} and
     * {@link #TICKS} counts.
     */
    public enum Stop {
        /**
         * The wanted ticks ran.
         */
        TICKS,
        /**
         * The condition was {@code true} after a tick ({@link Builder#setUntil}).
         */
        UNTIL,
        /**
         * The game ended ({@link SimulationControl#findEnd}).
         */
        ENDED,
        /**
         * The time limit passed ({@link Builder#setTimeLimit}).
         */
        TIME_LIMIT,
        /**
         * The condition threw an exception ({@link #findFailure}).
         */
        ERROR,
        /**
         * The game did not run a tick it was asked for, for example while a menu pauses it, or the shown game is a network game, which is never
         * held.
         */
        BLOCKED,
        /**
         * The driver of the control took the advance back ({@link SimulationControl#hold}, {@link SimulationControl#release}).
         */
        CANCELED
    }

    /**
     * Builds {@link SimulationAdvance} instances.
     */
    public static final class Builder {
        private final int ticks;
        private @Nullable BooleanSupplier until;
        private long timeLimit;

        /**
         * Creates a {@link Builder} instance without condition and without time limit.
         *
         * @param ticks the most ticks the advance runs, at least {@code 1}
         * @throws IllegalArgumentException if the ticks are below {@code 1}
         */
        public Builder(int ticks) {
            if (ticks < 1) {
                throw Exceptions.newIllegalArgumentException("Invalid ticks of an advance: {0}", ticks);
            }

            this.ticks     = ticks;
            this.until     = null;
            this.timeLimit = NO_TIME_LIMIT;
        }

        /**
         * Sets the condition that stops the advance. It is asked after each tick of the advance, once the scene's update returned
         * ({@link SimulationControl#endUpdate}), never before the first tick and not after a tick that ended the game.
         *
         * @param until the condition, {@code true} to stop, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setUntil(@Nullable BooleanSupplier until) {
            this.until = until;

            return this;
        }

        /**
         * Sets the most host time the advance takes. It counts from the first frame that begins after the advance was asked for, so the wait for
         * a game to load counts too, and is looked at between two ticks only.
         *
         * @param milliseconds the time in milliseconds, or {@link #NO_TIME_LIMIT}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the time is negative
         */
        public @NotNull Builder setTimeLimit(long milliseconds) {
            if (milliseconds < 0) {
                throw Exceptions.newIllegalArgumentException("Invalid time limit of an advance: {0}", milliseconds);
            }

            this.timeLimit = milliseconds;

            return this;
        }

        /**
         * Builds a {@link SimulationAdvance} instance for one request.
         *
         * @return the created {@link SimulationAdvance} instance
         */
        public @NotNull SimulationAdvance build() {
            return new SimulationAdvance(this);
        }
    }


    private final int ticks;
    private final @Nullable BooleanSupplier until;
    private final long timeLimit;

    private boolean taken;
    private long startHostTime;

    private int ticksRun;
    private @Nullable Stop stop;
    private @Nullable RuntimeException failure;
    private boolean done;

    private SimulationAdvance(@NotNull Builder builder) {
        this.ticks     = builder.ticks;
        this.until     = builder.until;
        this.timeLimit = builder.timeLimit;

        this.taken         = false;
        this.startHostTime = NO_HOST_TIME;

        this.ticksRun = 0;
        this.stop     = null;
        this.failure  = null;
        this.done     = false;
    }

    /**
     * @return the most ticks the advance runs
     */
    public int getTicks() {
        return this.ticks;
    }

    /**
     * @return the most host time the advance takes in milliseconds, or {@link #NO_TIME_LIMIT}
     */
    public long getTimeLimit() {
        return this.timeLimit;
    }

    /**
     * @return the ticks of the game the advance ran so far; ticks a replay runs on a seek do not count
     */
    public int getTicksRun() {
        return this.ticksRun;
    }

    /**
     * @return why the advance stopped, or {@code null} while it waits for a game or runs
     */
    public @Nullable Stop findStop() {
        return this.stop;
    }

    /**
     * @return the exception of the condition if the advance stopped with {@link Stop#ERROR}, {@code null} otherwise
     */
    public @Nullable RuntimeException findFailure() {
        return this.failure;
    }

    /**
     * @return {@code true} once the advance stopped and the frame that shows its result ended, {@code false} otherwise
     */
    public boolean isDone() {
        return this.done;
    }


    /**
     * Takes the advance for its one request.
     *
     * @throws IllegalStateException if the advance was taken before
     */
    void take() {
        if (this.taken) {
            throw Exceptions.newIllegalStateException("An advance serves one request.");
        }

        this.taken = true;
    }

    /**
     * Tests whether the time limit passed. The first call starts the time.
     *
     * @param hostTime the host time of the frame in milliseconds
     * @return {@code true} if the advance has a time limit and took it, {@code false} otherwise
     */
    boolean isTimeUp(long hostTime) {
        if (this.startHostTime == NO_HOST_TIME) {
            this.startHostTime = hostTime;
        }

        return this.timeLimit != NO_TIME_LIMIT && hostTime - this.startHostTime >= this.timeLimit;
    }

    /**
     * Counts one tick the advance ran.
     */
    void countTick() {
        this.ticksRun++;
    }

    /**
     * Decides after a tick whether the advance stops: asks the condition, then compares the ticks.
     */
    void checkTick() {
        BooleanSupplier condition = this.until;

        try {
            if (condition != null && condition.getAsBoolean()) {
                this.stop = Stop.UNTIL;

                return;
            }
        } catch (RuntimeException exception) {
            this.failure = exception;
            this.stop    = Stop.ERROR;

            return;
        }

        if (this.ticksRun >= this.ticks) {
            this.stop = Stop.TICKS;
        }
    }

    /**
     * Stops the advance.
     *
     * @param reason why the advance stops
     */
    void stop(@NotNull Stop reason) {
        this.stop = reason;
    }

    /**
     * Ends the stopped advance.
     */
    void finish() {
        this.done = true;
    }
}
