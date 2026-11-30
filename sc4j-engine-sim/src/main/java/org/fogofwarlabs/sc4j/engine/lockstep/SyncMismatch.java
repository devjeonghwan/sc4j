package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

/**
 * Holds what a {@link SyncCheck} found when a participant's sync value did not match the local simulation: the participant, the tick the
 * value belongs to, the local and the received value as far as they exist, and a description. The engine check compares state hashes
 * ({@link StateHashCheck}); a mod with its own sync format reports its own values (a checksum record) the same way, so that its
 * {@link DesyncListener} can log them or dump its own diagnostics of the tick.
 * <p>
 * A mismatch is immutable.
 */
public final class SyncMismatch {
    /**
     * The tick of a mismatch whose sync value names none, below every tick.
     */
    public static final int NO_TICK = -1;

    /**
     * Says what did not match.
     */
    public enum Kind {
        /**
         * The received value differs from the local value of its tick.
         */
        DIFFERENT_VALUE,
        /**
         * The received value belongs to a tick whose local value is no longer or not yet kept.
         */
        NO_LOCAL_VALUE,
        /**
         * The received sync value could not be read.
         */
        UNREADABLE_VALUE
    }

    /**
     * Creates a {@link SyncMismatch} instance of a received value that differs from the local value of its tick.
     *
     * @param peer          the participant whose value did not match
     * @param tick          the tick the values belong to
     * @param localValue    the local value of the tick
     * @param receivedValue the received value
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofDifferentValue(@NotNull LockstepPeer peer, int tick, long localValue, long receivedValue) {
        return new SyncMismatch(Kind.DIFFERENT_VALUE, peer, tick, localValue, receivedValue,
                                "tick " + tick + ": " + peer + " sent " + Long.toHexString(receivedValue) + ", local " +
                                Long.toHexString(localValue));
    }

    /**
     * Creates a {@link SyncMismatch} instance of a received value whose tick has no local value kept.
     *
     * @param peer          the participant whose value did not match
     * @param tick          the tick the received value belongs to
     * @param receivedValue the received value
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofNoLocalValue(@NotNull LockstepPeer peer, int tick, long receivedValue) {
        return new SyncMismatch(Kind.NO_LOCAL_VALUE, peer, tick, 0L, receivedValue,
                                "tick " + tick + ": " + peer + " sent " + Long.toHexString(receivedValue) + ", no local value");
    }

    /**
     * Creates a {@link SyncMismatch} instance of a sync value that could not be read.
     *
     * @param peer   the participant whose value could not be read
     * @param reason why the value could not be read
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofUnreadableValue(@NotNull LockstepPeer peer, @NotNull String reason) {
        return new SyncMismatch(Kind.UNREADABLE_VALUE, peer, NO_TICK, 0L, 0L, peer + ": " + reason);
    }


    private final @NotNull Kind kind;
    private final @NotNull LockstepPeer peer;
    private final int tick;
    private final long localValue;
    private final long receivedValue;
    private final @NotNull String description;

    private SyncMismatch(@NotNull Kind kind, @NotNull LockstepPeer peer, int tick, long localValue, long receivedValue,
                         @NotNull String description) {
        this.kind          = kind;
        this.peer          = peer;
        this.tick          = tick;
        this.localValue    = localValue;
        this.receivedValue = receivedValue;
        this.description   = description;
    }

    /**
     * @return what did not match
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the participant whose sync value did not match
     */
    public @NotNull LockstepPeer getPeer() {
        return this.peer;
    }

    /**
     * @return the tick the sync values belong to, {@link #NO_TICK} for an unreadable value
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return {@code true} if the local value of the tick is known ({@link Kind#DIFFERENT_VALUE}), {@code false} otherwise
     */
    public boolean hasLocalValue() {
        return this.kind == Kind.DIFFERENT_VALUE;
    }

    /**
     * @return the local value of the tick (the local state hash or the mod's sync value), {@code 0} without one
     */
    public long getLocalValue() {
        return this.localValue;
    }

    /**
     * @return {@code true} if the received value was read, {@code false} for an unreadable value
     */
    public boolean hasReceivedValue() {
        return this.kind != Kind.UNREADABLE_VALUE;
    }

    /**
     * @return the received value (the participant's state hash or the mod's sync value), {@code 0} for an unreadable value
     */
    public long getReceivedValue() {
        return this.receivedValue;
    }

    /**
     * @return the description of the mismatch, for logs
     */
    public @NotNull String getDescription() {
        return this.description;
    }


    /**
     * @return the description, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "SyncMismatch[" + this.description + "]";
    }
}
