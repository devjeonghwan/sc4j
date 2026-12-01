package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.jetbrains.annotations.NotNull;

/**
 * Lays out the pool of one entity kind per game: the game whose memory rules fix the order of its slots, such as a free list that the game's own
 * memory writes steer, creates the entity factory and the slot policy of each game itself instead of sharing those of the definition
 * ({@link GameDefinition.Builder#setPoolLayout}). The factory and the policy may keep per-game state: the factory may give every entity a
 * reference to a system of its game, and the policy may keep the lists the pool hands it ({@link SlotPolicy#initialize}) and write their raw links
 * ({@link org.fogofwarlabs.sc4j.engine.entity.pool.SlotList}).
 * <p>
 * The game calls the layout while it is created, after its systems and before any system is attached: {@link #createFactory} and
 * {@link #createPolicy} once each, then the pool is created, then {@link #onPoolCreated}. The kind's units stay engine entities: the unit lifecycle,
 * its listeners, the player actions and the visual state see them whatever the layout.
 * <p>
 * Determinism contract: what the layout creates depends only on the context; it draws no random value and calls nothing on the systems, which are
 * not attached yet.
 *
 * @param <E> the entity type of the kind
 */
public interface PoolLayout<E extends Entity> {
    /**
     * Creates the entity factory of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     */
    @NotNull EntityFactory<? extends E> createFactory(@NotNull SystemContext context);

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     */
    @NotNull SlotPolicy createPolicy(@NotNull SystemContext context);


    /**
     * Called when the pool of one game is created, before any system is attached. The layout may hand the allocator to the part of its game that
     * restores or writes the slot state as its own memory rules do (saved games, memory writes); the owner of the kind claims the same allocator
     * ({@link Game#claimAllocator}). By default nothing happens.
     *
     * @param context   the setup, the map and the systems of the new game
     * @param allocator the allocator of the created pool
     */
    default void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<E> allocator) {
    }
}
