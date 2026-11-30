package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

/**
 * Receives the desyncs a {@link DesyncMonitor} detects: participants whose sent sync value does not match the local one.
 */
@FunctionalInterface
public interface DesyncListener {
    /**
     * Called when a participant's sync value does not match the local simulation.
     *
     * @param peer          the participant whose sync value did not match
     * @param tick          the tick about to run when the sync value was checked, with the game in its state before it
     * @param failure       the description of the mismatch
     * @param mismatchCount the mismatches detected so far, this one included
     */
    void onDesync(@NotNull LockstepPeer peer, int tick, @NotNull String failure, int mismatchCount);
}
