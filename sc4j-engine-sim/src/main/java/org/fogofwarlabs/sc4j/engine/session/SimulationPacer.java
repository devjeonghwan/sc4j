package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Paces the ticks of a game in real time: from the time elapsed between two updates, the game's {@link TickRate} and a speed multiplier it
 * says how many ticks are due and runs them. Time a driver could not use (a network wait, the end of a game) and time beyond the most ticks of
 * one update are dropped down to one tick duration, so a client that falls behind does not catch up in a burst. A paused pacer runs no tick
 * and gathers no time.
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

    private final long tickMilliseconds;
    private final int maximumTicksPerUpdate;

    private int speed;
    private boolean paused;
    private long pendingMilliseconds;

    /**
     * Creates a {@link SimulationPacer} instance at normal speed with {@value #DEFAULT_MAXIMUM_TICKS_PER_UPDATE} ticks per update at most.
     *
     * @param tickRate the nominal tick duration of the game
     */
    public SimulationPacer(@NotNull TickRate tickRate) {
        this(tickRate, DEFAULT_MAXIMUM_TICKS_PER_UPDATE);
    }

    /**
     * Creates a {@link SimulationPacer} instance at normal speed.
     *
     * @param tickRate              the nominal tick duration of the game
     * @param maximumTicksPerUpdate the most ticks one update runs at normal speed, at least {@code 1}
     * @throws IllegalArgumentException if the most ticks are below {@code 1}
     */
    public SimulationPacer(@NotNull TickRate tickRate, int maximumTicksPerUpdate) {
        if (maximumTicksPerUpdate < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid most ticks per update: {0}", maximumTicksPerUpdate);
        }

        this.tickMilliseconds      = tickRate.getMilliseconds();
        this.maximumTicksPerUpdate = maximumTicksPerUpdate;

        this.speed               = NORMAL_SPEED;
        this.paused              = false;
        this.pendingMilliseconds = 0L;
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
     * Runs the ticks due after some time elapsed: the time times the speed is added to the pending time, and while at least one tick duration
     * is pending a tick runs, at most the most ticks per update times the speed. A tick that does not run stops the update. The pending time
     * left is then dropped down to one tick duration.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds, a negative time counts as none
     * @param tick                runs one tick: {@code true} if it ran, {@code false} if it could not run now (the update stops)
     * @return the ticks that ran
     */
    public int update(long elapsedMilliseconds, @NotNull BooleanSupplier tick) {
        if (this.paused) {
            return 0;
        }

        int limit = this.maximumTicksPerUpdate * this.speed;
        int ran = 0;

        this.pendingMilliseconds += Math.max(0L, elapsedMilliseconds) * this.speed;

        while (ran < limit && this.pendingMilliseconds >= this.tickMilliseconds && tick.getAsBoolean()) {
            this.pendingMilliseconds -= this.tickMilliseconds;
            ran++;
        }

        this.pendingMilliseconds = Math.min(this.pendingMilliseconds, this.tickMilliseconds);

        return ran;
    }
}
