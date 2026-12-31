package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.jetbrains.annotations.NotNull;

/**
 * Describes the maximum host time of one tick of a game ({@link SimulationControl#findTickTimeLimit()}). The time of a tick includes its
 * commands and its phases, and not the listeners that are called after them.
 * <p>
 * A limit is immutable.
 */
public final class TickTimeLimit {
    private final @NotNull TickRunner tickRunner;
    private final long milliseconds;

    /**
     * Creates a {@link TickTimeLimit} instance.
     *
     * @param tickRunner   the runner of the game's ticks
     * @param milliseconds the time in milliseconds
     * @throws IllegalArgumentException if the time is not positive
     */
    public TickTimeLimit(@NotNull TickRunner tickRunner, long milliseconds) {
        if (milliseconds <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid time limit of a tick: {0}", milliseconds);
        }

        this.tickRunner   = tickRunner;
        this.milliseconds = milliseconds;
    }

    /**
     * @return the runner of the game's ticks, which receives the request to end a tick ({@link TickRunner#requestStop})
     */
    public @NotNull TickRunner getTickRunner() {
        return this.tickRunner;
    }

    /**
     * @return the maximum host time of one tick in milliseconds
     */
    public long getMilliseconds() {
        return this.milliseconds;
    }
}
