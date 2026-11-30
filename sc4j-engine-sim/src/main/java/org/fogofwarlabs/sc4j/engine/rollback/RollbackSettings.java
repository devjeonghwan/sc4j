package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the rules of a tick-stamped network game that its room fixes at the start, the same on every machine: the longest input delay a
 * machine may choose, whether a machine may predict and roll back or only wait, the most ticks a machine runs ahead of its confirmed
 * ticks, and the ticks between two state hashes of the desync check. Every machine chooses its own delay and mode within these rules
 * ({@link DelayPolicy}); nothing is agreed during the game.
 */
public final class RollbackSettings {
    /**
     * The longest input delay of a room that chose none, in ticks.
     */
    public static final int DEFAULT_MAXIMUM_DELAY = 8;
    /**
     * The most ticks a machine runs ahead of its confirmed ticks in a room that chose none.
     */
    public static final int DEFAULT_MAXIMUM_ROLLBACK_TICKS = 8;
    /**
     * The ticks between two state hashes in a room that chose none.
     */
    public static final int DEFAULT_HASH_INTERVAL = 8;
    /**
     * The largest value of each setting, which the lobby's start message encodes in two bytes.
     */
    public static final int MAXIMUM_VALUE = 0xFFFF;
    /**
     * The settings of a room that chose none: rollback allowed, with the default delay, depth and hash interval.
     */
    public static final @NotNull RollbackSettings DEFAULTS = new RollbackSettings(DEFAULT_MAXIMUM_DELAY, true, DEFAULT_MAXIMUM_ROLLBACK_TICKS,
                                                                                  DEFAULT_HASH_INTERVAL);

    private final int maximumDelay;
    private final boolean rollbackAllowed;
    private final int maximumRollbackTicks;
    private final int hashInterval;

    /**
     * Creates a {@link RollbackSettings} instance.
     *
     * @param maximumDelay         the longest input delay a machine may choose, in ticks, {@code 0} to {@link #MAXIMUM_VALUE}
     * @param rollbackAllowed      {@code true} if a machine may predict and roll back, {@code false} if every machine waits (delay mode)
     * @param maximumRollbackTicks the most ticks a machine runs ahead of its confirmed ticks, {@code 1} to {@link #MAXIMUM_VALUE}
     * @param hashInterval         the ticks between two state hashes of the desync check, {@code 1} to {@link #MAXIMUM_VALUE}
     * @throws IllegalArgumentException if a value is out of its range
     */
    public RollbackSettings(int maximumDelay, boolean rollbackAllowed, int maximumRollbackTicks, int hashInterval) {
        if (maximumDelay < 0 || maximumDelay > MAXIMUM_VALUE || maximumRollbackTicks < 1 || maximumRollbackTicks > MAXIMUM_VALUE ||
            hashInterval < 1 || hashInterval > MAXIMUM_VALUE) {
            throw Exceptions.newIllegalArgumentException("Invalid rollback settings: delay up to {0}, {1} ticks ahead, a hash every {2} ticks.",
                                                         maximumDelay, maximumRollbackTicks, hashInterval);
        }

        this.maximumDelay         = maximumDelay;
        this.rollbackAllowed      = rollbackAllowed;
        this.maximumRollbackTicks = maximumRollbackTicks;
        this.hashInterval         = hashInterval;
    }

    /**
     * @return the longest input delay a machine may choose, in ticks
     */
    public int getMaximumDelay() {
        return this.maximumDelay;
    }

    /**
     * @return {@code true} if a machine may predict and roll back, {@code false} if every machine waits (delay mode)
     */
    public boolean isRollbackAllowed() {
        return this.rollbackAllowed;
    }

    /**
     * @return the most ticks a machine runs ahead of its confirmed ticks, the deepest rollback
     */
    public int getMaximumRollbackTicks() {
        return this.maximumRollbackTicks;
    }

    /**
     * @return the ticks between two state hashes of the desync check
     */
    public int getHashInterval() {
        return this.hashInterval;
    }


    /**
     * @return the settings, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "RollbackSettings[delay up to " + this.maximumDelay + ", rollback " + (this.rollbackAllowed ? "allowed" : "off") + ", " +
               this.maximumRollbackTicks + " ticks ahead, hash every " + this.hashInterval + " ticks]";
    }
}
