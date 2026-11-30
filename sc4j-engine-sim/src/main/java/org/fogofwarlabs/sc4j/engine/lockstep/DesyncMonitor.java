package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Detects desyncs of a lockstep session: it checks every received turn with the session's {@link SyncCheck}, counts the mismatches and
 * reports each one to its {@link DesyncListener}. A mismatch does not stop the session; what to do about it (a message, a log, ending the
 * game) is the listener's decision.
 */
public final class DesyncMonitor {
    private final @NotNull SyncCheck check;
    private final @Nullable DesyncListener listener;

    private int mismatchCount;

    /**
     * Creates a {@link DesyncMonitor} instance without mismatches.
     *
     * @param check    the check of the received turns
     * @param listener the receiver of the detected desyncs, or {@code null} to only count them
     */
    public DesyncMonitor(@NotNull SyncCheck check, @Nullable DesyncListener listener) {
        this.check    = check;
        this.listener = listener;

        this.mismatchCount = 0;
    }

    /**
     * @return the received turns that did not match the local simulation so far
     */
    public int getMismatchCount() {
        return this.mismatchCount;
    }


    /**
     * Checks one received turn and reports a mismatch.
     *
     * @param turn the received turn
     * @param tick the tick about to run, with the game in its state before it
     * @return {@code true} if the turn matches or carries no sync value, {@code false} otherwise
     */
    public boolean check(@NotNull PeerTurn turn, int tick) {
        String failure = this.check.check(turn);

        if (failure == null) {
            return true;
        }

        this.report(turn.getPeer(), tick, failure);

        return false;
    }

    /**
     * Counts a mismatch that a session found itself, for example in a turn it decoded already, and reports it.
     *
     * @param peer    the participant whose sync value did not match
     * @param tick    the tick about to run, with the game in its state before it
     * @param failure the description of the mismatch
     */
    public void report(@NotNull LockstepPeer peer, int tick, @NotNull String failure) {
        this.mismatchCount++;

        DesyncListener desyncListener = this.listener;

        if (desyncListener != null) {
            desyncListener.onDesync(peer, tick, failure, this.mismatchCount);
        }
    }
}
