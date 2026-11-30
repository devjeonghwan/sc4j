package org.fogofwarlabs.sc4j.engine.game.tick;

/**
 * Receives the state hash at the sync hash point, for example to exchange it with the other players or to compare it
 * with a recording.
 */
@FunctionalInterface
public interface SyncHashListener {
    /**
     * Called when the state hash of a tick is computed.
     *
     * @param tick the tick the hash belongs to
     * @param hash the state hash of the tick: between ticks, before the tick's commands
     */
    void onSyncHash(int tick, long hash);
}
