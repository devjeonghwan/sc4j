package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Represents what a state snapshot captures and restores: a whole simulation state with its tick, its state hash, the content its type
 * references name and the players its player references name. The game is one ({@link org.fogofwarlabs.sc4j.engine.game.Game}).
 */
public interface SnapshotSubject extends SnapshotContributor {
    /**
     * @return the tick the state is at, between two ticks
     */
    int getTick();

    /**
     * @return the content whose registries the type references of the state name
     */
    @NotNull TypeResolver getTypes();

    /**
     * @return the number of players the player references of the state name
     */
    int getPlayerCount();

    /**
     * Returns the player of a slot index.
     *
     * @param index the player slot index, {@code 0} up to {@link #getPlayerCount()} minus one
     * @return the player
     */
    @NotNull Player getPlayer(int index);

    /**
     * Computes the state hash of the state.
     *
     * @return the state hash
     */
    long computeStateHash();
}
