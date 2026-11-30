package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the rules of a frame-stamped network game that its room fixes at the start, the same on every machine: the longest input delay a
 * machine may choose, whether a machine may predict and roll back or only wait, the most game loops a machine runs ahead of its confirmed
 * loops, and the game loops between two state hashes of the desync check. Every machine chooses its own delay and mode within these rules
 * ({@link DelayPolicy}); nothing is agreed during the game.
 */
public final class RollbackSettings {
    /**
     * The longest input delay of a room that chose none, in game loops.
     */
    public static final int DEFAULT_MAXIMUM_DELAY = 8;
    /**
     * The most game loops a machine runs ahead of its confirmed loops in a room that chose none.
     */
    public static final int DEFAULT_MAXIMUM_ROLLBACK_FRAMES = 8;
    /**
     * The game loops between two state hashes in a room that chose none.
     */
    public static final int DEFAULT_HASH_INTERVAL = 8;
    /**
     * The largest value of each setting, which the lobby's start message encodes in two bytes.
     */
    public static final int MAXIMUM_VALUE = 0xFFFF;
    /**
     * The settings of a room that chose none: rollback allowed, with the default delay, depth and hash interval.
     */
    public static final @NotNull RollbackSettings DEFAULTS = new RollbackSettings(DEFAULT_MAXIMUM_DELAY, true, DEFAULT_MAXIMUM_ROLLBACK_FRAMES,
                                                                                  DEFAULT_HASH_INTERVAL);

    private final int maximumDelay;
    private final boolean rollbackAllowed;
    private final int maximumRollbackFrames;
    private final int hashInterval;

    /**
     * Creates a {@link RollbackSettings} instance.
     *
     * @param maximumDelay          the longest input delay a machine may choose, in game loops, {@code 0} to {@link #MAXIMUM_VALUE}
     * @param rollbackAllowed       {@code true} if a machine may predict and roll back, {@code false} if every machine waits (delay mode)
     * @param maximumRollbackFrames the most game loops a machine runs ahead of its confirmed loops, {@code 1} to {@link #MAXIMUM_VALUE}
     * @param hashInterval          the game loops between two state hashes of the desync check, {@code 1} to {@link #MAXIMUM_VALUE}
     * @throws IllegalArgumentException if a value is out of its range
     */
    public RollbackSettings(int maximumDelay, boolean rollbackAllowed, int maximumRollbackFrames, int hashInterval) {
        if (maximumDelay < 0 || maximumDelay > MAXIMUM_VALUE || maximumRollbackFrames < 1 || maximumRollbackFrames > MAXIMUM_VALUE ||
            hashInterval < 1 || hashInterval > MAXIMUM_VALUE) {
            throw Exceptions.newIllegalArgumentException("Invalid rollback settings: delay up to {0}, {1} frames ahead, a hash every {2} frames.",
                                                         maximumDelay, maximumRollbackFrames, hashInterval);
        }

        this.maximumDelay          = maximumDelay;
        this.rollbackAllowed       = rollbackAllowed;
        this.maximumRollbackFrames = maximumRollbackFrames;
        this.hashInterval          = hashInterval;
    }

    /**
     * @return the longest input delay a machine may choose, in game loops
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
     * @return the most game loops a machine runs ahead of its confirmed loops, the deepest rollback
     */
    public int getMaximumRollbackFrames() {
        return this.maximumRollbackFrames;
    }

    /**
     * @return the game loops between two state hashes of the desync check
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
               this.maximumRollbackFrames + " frames ahead, hash every " + this.hashInterval + " frames]";
    }
}
