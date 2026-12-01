package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives no unit an order: the {@link OrderSystem} of a game without orders, which the game definition registers when the mod registers none.
 * Issued orders are ignored and queued orders refused, so every unit stays without order and its target is its own position. It keeps no state,
 * and its phase does nothing.
 */
public final class NoOrders implements OrderSystem {
    /**
     * Creates a {@link NoOrders} instance.
     */
    public NoOrders() {
    }

    /**
     * Returns the current order type of a unit.
     *
     * @param unit the unit
     * @return {@code null}: no unit has an order
     */
    @Override
    public @Nullable OrderType getOrderType(@NotNull Unit unit) {
        return null;
    }

    /**
     * Returns the horizontal map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the x coordinate of the unit's position, as no unit has an order
     */
    @Override
    public int getOrderTargetX(@NotNull Unit unit) {
        return unit.getPositionX();
    }

    /**
     * Returns the vertical map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the y coordinate of the unit's position, as no unit has an order
     */
    @Override
    public int getOrderTargetY(@NotNull Unit unit) {
        return unit.getPositionY();
    }

    /**
     * Returns the target unit of a unit's current order.
     *
     * @param unit the unit
     * @return {@code null}: no unit has an order
     */
    @Override
    public @Nullable Unit getOrderTargetUnit(@NotNull Unit unit) {
        return null;
    }

    /**
     * Moves the target point of a unit's current order, for a behavior that retargets its order.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the new target point
     * @param targetY the y coordinate of the new target point
     */
    @Override
    public void setOrderTarget(@NotNull Unit unit, int targetX, int targetY) {
    }

    /**
     * Sets the target unit of a unit's current order, for a behavior that retargets its order.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit       the unit
     * @param targetUnit the new target unit, or {@code null} for the target point
     */
    @Override
    public void setOrderTargetUnit(@NotNull Unit unit, @Nullable Unit targetUnit) {
    }

    /**
     * Returns the number of orders queued after a unit's current order.
     *
     * @param unit the unit
     * @return {@code 0}: no order is ever queued
     */
    @Override
    public int getQueuedOrderCount(@NotNull Unit unit) {
        return 0;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The system without orders uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Replaces a unit's orders with one order, which becomes the current order.
     * <p>
     * The system without orders ignores it.
     *
     * @param unit       the unit
     * @param orderType  the order type
     * @param targetX    the x coordinate of the target point
     * @param targetY    the y coordinate of the target point
     * @param targetUnit the target unit, or {@code null}
     */
    @Override
    public void issue(@NotNull Unit unit, @NotNull OrderType orderType, int targetX, int targetY, @Nullable Unit targetUnit) {
    }

    /**
     * Appends an order after a unit's queued orders.
     *
     * @param unit       the unit
     * @param orderType  the order type
     * @param targetX    the x coordinate of the target point
     * @param targetY    the y coordinate of the target point
     * @param targetUnit the target unit, or {@code null}
     * @return {@code false}: no order is queued
     */
    @Override
    public boolean queue(@NotNull Unit unit, @NotNull OrderType orderType, int targetX, int targetY, @Nullable Unit targetUnit) {
        return false;
    }

    /**
     * Ends a unit's current order; the next queued order, or the idle order of the unit's type, becomes current.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit the unit
     */
    @Override
    public void finishOrder(@NotNull Unit unit) {
    }

    /**
     * Runs the current order of one unit for one tick.
     * <p>
     * No unit has an order to run.
     *
     * @param unit the unit
     */
    @Override
    public void update(@NotNull Unit unit) {
    }

    /**
     * Removes the current and the queued orders of a unit, for example of a unit that leaves the game or changes owner; the queued orders return
     * to the order pool.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit the unit
     */
    @Override
    public void removeOrders(@NotNull Unit unit) {
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * No unit has an order to run.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
