package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Paces the ticks of a game in real time: from the time elapsed between two updates, the current {@link TickRate} and a speed multiplier it
 * says how many ticks are due and runs them, at most the most ticks per update times the speed. The elapsed time that no tick used yet is the
 * owed time; a tick that could not run (a network wait, the end of a game) uses none. The pacer's {@link OwedTimePolicy} says how much owed
 * time stays: by default ({@link OwedTimePolicy#ONE_TICK}) what an update leaves is dropped down to one tick duration, so a client that falls
 * behind does not catch up in a burst; a game with a schedule of its own sets its own policy ({@link #setOwedTimePolicy}). A paused pacer runs
 * no tick and gathers no time.
 * <p>
 * The pacer starts at the game's nominal tick rate ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition#getTickRate()}). A game whose
 * speed is a tick duration of its own (game speed settings, a game rule that changes the speed) sets the current tick rate at run time
 * ({@link #setTickRate}), at any duration; the speed multiplier fast-forwards on top of it. An unpaced pacer ({@link #setUnpaced}) runs ticks
 * as fast as they run, regardless of the time, for a fastest speed or a test harness; the most ticks per update ({@link #setMaximumTicksPerUpdate})
 * still bound one update.
 * <p>
 * The pacer is not thread-safe; a client updates it on its own thread.
 */
public final class SimulationPacer {
    /**
     * The speed multiplier of normal speed: one tick per tick duration.
     */
    public static final int NORMAL_SPEED = 1;
    /**
     * The most ticks one update runs at normal speed by default; at a higher speed the most is that many times the speed.
     */
    public static final int DEFAULT_MAXIMUM_TICKS_PER_UPDATE = 64;

    private static void requireMaximumTicksPerUpdate(int maximumTicksPerUpdate) {
        if (maximumTicksPerUpdate < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid most ticks per update: {0}", maximumTicksPerUpdate);
        }
    }


    private int maximumTicksPerUpdate;
    private @NotNull OwedTimePolicy owedTimePolicy;
    private @NotNull TickRate tickRate;
    private int speed;
    private boolean paused;
    private boolean unpaced;

    private long owedMilliseconds;

    /**
     * Creates a {@link SimulationPacer} instance at normal speed with {@value #DEFAULT_MAXIMUM_TICKS_PER_UPDATE} ticks per update at most and
     * the default {@link OwedTimePolicy#ONE_TICK}.
     *
     * @param tickRate the tick duration of the game at the start, its nominal one or that of its game speed
     */
    public SimulationPacer(@NotNull TickRate tickRate) {
        this(tickRate, DEFAULT_MAXIMUM_TICKS_PER_UPDATE);
    }

    /**
     * Creates a {@link SimulationPacer} instance at normal speed with the default {@link OwedTimePolicy#ONE_TICK}.
     *
     * @param tickRate              the tick duration of the game at the start, its nominal one or that of its game speed
     * @param maximumTicksPerUpdate the most ticks one update runs at normal speed, at least {@code 1}
     * @throws IllegalArgumentException if the most ticks are below {@code 1}
     */
    public SimulationPacer(@NotNull TickRate tickRate, int maximumTicksPerUpdate) {
        requireMaximumTicksPerUpdate(maximumTicksPerUpdate);

        this.maximumTicksPerUpdate = maximumTicksPerUpdate;
        this.owedTimePolicy        = OwedTimePolicy.ONE_TICK;
        this.tickRate              = tickRate;
        this.speed                 = NORMAL_SPEED;
        this.paused                = false;
        this.unpaced               = false;

        this.owedMilliseconds = 0L;
    }

    /**
     * @return the most ticks one update runs at normal speed; at a higher speed the most is that many times the speed
     */
    public int getMaximumTicksPerUpdate() {
        return this.maximumTicksPerUpdate;
    }

    /**
     * Sets the most ticks one update runs at normal speed, from the next update on; at a higher speed the most is that many times the speed.
     *
     * @param maximumTicksPerUpdate the most ticks, at least {@code 1}
     * @throws IllegalArgumentException if the most ticks are below {@code 1}
     */
    public void setMaximumTicksPerUpdate(int maximumTicksPerUpdate) {
        requireMaximumTicksPerUpdate(maximumTicksPerUpdate);

        this.maximumTicksPerUpdate = maximumTicksPerUpdate;
    }

    /**
     * @return the policy that says how much owed time stays across updates
     */
    public @NotNull OwedTimePolicy getOwedTimePolicy() {
        return this.owedTimePolicy;
    }

    /**
     * Sets the policy that says how much owed time stays across updates, from the next update on; the owed time is kept.
     *
     * @param owedTimePolicy the policy
     */
    public void setOwedTimePolicy(@NotNull OwedTimePolicy owedTimePolicy) {
        this.owedTimePolicy = owedTimePolicy;
    }

    /**
     * @return the current tick duration the pacer runs the ticks at
     */
    public @NotNull TickRate getTickRate() {
        return this.tickRate;
    }

    /**
     * Sets the current tick duration, for example when the game speed setting or a game rule changes the speed: from the next update on the
     * ticks run at it. The owed time is limited by the policy as after an update ({@link OwedTimePolicy#limitAfterTicks}), so with the default
     * policy a shorter duration starts no burst.
     *
     * @param tickRate the tick duration
     */
    public void setTickRate(@NotNull TickRate tickRate) {
        this.tickRate         = tickRate;
        this.owedMilliseconds = this.owedTimePolicy.limitAfterTicks(this.owedMilliseconds, tickRate.getMilliseconds(), false);
    }

    /**
     * @return the speed multiplier: how many ticks run in the time of one tick duration
     */
    public int getSpeed() {
        return this.speed;
    }

    /**
     * Sets the speed multiplier.
     *
     * @param speed how many ticks run in the time of one tick duration, at least {@value #NORMAL_SPEED}
     * @throws IllegalArgumentException if the speed is below {@value #NORMAL_SPEED}
     */
    public void setSpeed(int speed) {
        if (speed < NORMAL_SPEED) {
            throw Exceptions.newIllegalArgumentException("Invalid speed: {0}", speed);
        }

        this.speed = speed;
    }

    /**
     * @return {@code true} if the pacer is paused, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Pauses or resumes the pacer.
     *
     * @param paused whether the pacer pauses
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * @return {@code true} if the pacer runs ticks regardless of the elapsed time, {@code false} if it paces them
     */
    public boolean isUnpaced() {
        return this.unpaced;
    }

    /**
     * Sets whether the pacer runs ticks regardless of the elapsed time: an unpaced update runs ticks until one cannot run or the update ran its
     * most ticks, and gathers no owed time. Either way the owed time starts again at none.
     *
     * @param unpaced whether the pacer runs ticks regardless of the elapsed time
     */
    public void setUnpaced(boolean unpaced) {
        this.unpaced          = unpaced;
        this.owedMilliseconds = 0L;
    }

    /**
     * @return the elapsed time that no tick used yet, in milliseconds
     */
    public long getOwedMilliseconds() {
        return this.owedMilliseconds;
    }


    /**
     * Runs the ticks due after some time elapsed: the time times the speed is added to the owed time and limited by the policy
     * ({@link OwedTimePolicy#limitBeforeTicks}); while at least one tick duration is owed a tick runs and uses one tick duration, at most the
     * most ticks per update times the speed. A tick that does not run stops the update and uses no time. The policy then limits the owed time
     * left ({@link OwedTimePolicy#limitAfterTicks}). An unpaced pacer runs ticks until one does not run or the update ran its most ticks.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds, a negative time counts as none
     * @param tick                runs one tick: {@code true} if it ran, {@code false} if it could not run now (the update stops)
     * @return the ticks that ran
     */
    public int update(long elapsedMilliseconds, @NotNull BooleanSupplier tick) {
        if (this.paused) {
            return 0;
        }

        int limit = (int) Math.min((long) this.maximumTicksPerUpdate * this.speed, Integer.MAX_VALUE);
        int ran = 0;

        if (this.unpaced) {
            while (ran < limit && tick.getAsBoolean()) {
                ran++;
            }

            return ran;
        }

        long tickMilliseconds = this.tickRate.getMilliseconds();
        boolean stopped = false;

        this.owedMilliseconds += Math.max(0L, elapsedMilliseconds) * this.speed;
        this.owedMilliseconds = this.owedTimePolicy.limitBeforeTicks(this.owedMilliseconds, tickMilliseconds);

        while (ran < limit && this.owedMilliseconds >= tickMilliseconds) {
            if (!tick.getAsBoolean()) {
                stopped = true;

                break;
            }

            this.owedMilliseconds -= tickMilliseconds;
            ran++;
        }

        this.owedMilliseconds = this.owedTimePolicy.limitAfterTicks(this.owedMilliseconds, tickMilliseconds, stopped);

        return ran;
    }

    /**
     * Drops the owed time, for example when the playback restarts or a seek ends: the next update counts only its own elapsed time.
     */
    public void reset() {
        this.owedMilliseconds = 0L;
    }
}
