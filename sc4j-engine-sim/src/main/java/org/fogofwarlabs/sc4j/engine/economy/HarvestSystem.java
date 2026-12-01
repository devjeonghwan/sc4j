package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the resources on the map and in the hands of workers: what a resource container ({@link UnitTag#RESOURCE_CONTAINER}) holds and what a
 * worker carries. The gather and return orders of workers use it; the map setup fills the containers; computer players ask it where the
 * resources are.
 * <p>
 * Positions are world units.
 * <p>
 * Determinism contract: the queries read the game state only, draw no random value and allocate nothing; a search visits the units in slot
 * order.
 */
public interface HarvestSystem extends GameSystem {
    /**
     * The key of the harvest system.
     */
    @NotNull SystemKey<HarvestSystem> KEY = SystemKey.of("harvest", HarvestSystem.class);

    /**
     * Fills a resource container.
     *
     * @param container the container unit
     * @param kind      the kind of resource it holds
     * @param amount    the amount it holds, at least {@code 0}
     */
    void setResources(@NotNull Unit container, @NotNull ResourceKind kind, int amount);

    /**
     * Returns the kind of resource a container holds.
     *
     * @param container the container unit
     * @return the kind, or {@code null} if the unit holds no resources
     */
    @Nullable ResourceKind getResourceKind(@NotNull Unit container);

    /**
     * Returns the amount a container holds.
     *
     * @param container the container unit
     * @return the amount, {@code 0} if the unit holds no resources
     */
    int getResourceAmount(@NotNull Unit container);

    /**
     * Returns the kind of resource a worker carries.
     *
     * @param worker the worker unit
     * @return the kind, or {@code null} if the worker carries nothing
     */
    @Nullable ResourceKind getCarriedKind(@NotNull Unit worker);

    /**
     * Returns the amount a worker carries.
     *
     * @param worker the worker unit
     * @return the amount, {@code 0} if the worker carries nothing
     */
    int getCarriedAmount(@NotNull Unit worker);

    /**
     * Finds the resource container nearest to a point that holds resources.
     *
     * @param kind  the kind of resource, or {@code null} for any
     * @param x     the x coordinate of the point
     * @param y     the y coordinate of the point
     * @param range the largest distance in world units from the point
     * @return the container, the first in slot order among equally near ones, or {@code null} if none is within the range
     */
    @Nullable Unit findResourceContainer(@Nullable ResourceKind kind, int x, int y, int range);

    /**
     * Finds where a worker delivers what it carries.
     *
     * @param worker the worker
     * @return the drop-off, or {@code null} if the worker's owner has none for what it carries
     */
    @Nullable Unit findDropOff(@NotNull Unit worker);

    /**
     * Returns the container a worker gathers from.
     *
     * @param worker the worker
     * @return the container, or {@code null} if the worker has none, or its container left the game or holds nothing
     */
    @Nullable Unit getGatherTarget(@NotNull Unit worker);


    /**
     * Checks whether a worker is close enough to a container or drop-off to gather or deliver.
     *
     * @param worker the worker
     * @param target the container or drop-off
     * @return {@code true} if the worker reaches the target, {@code false} otherwise
     */
    boolean isInReach(@NotNull Unit worker, @NotNull Unit target);

    /**
     * Sets the container a worker gathers from, and restarts its gathering trip.
     *
     * @param worker    the worker
     * @param container the container, or {@code null} for none
     */
    void setGatherTarget(@NotNull Unit worker, @Nullable Unit container);

    /**
     * Runs one tick of a worker's gathering trip at a container in reach; the step of the worker's gather order.
     *
     * @param worker    the worker, which carries nothing of another kind
     * @param container the container, which holds resources
     * @return {@code true} if the trip is complete and the worker carries resources, {@code false} if it goes on
     */
    boolean gather(@NotNull Unit worker, @NotNull Unit container);

    /**
     * Delivers what a worker carries to its owner; the step of the worker's return order at a drop-off.
     *
     * @param worker the worker
     * @return the delivered amount, {@code 0} if the worker carried nothing or has no owner
     */
    int deliver(@NotNull Unit worker);
}
