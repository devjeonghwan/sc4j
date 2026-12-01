package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRef;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the decoded payload of one order command of an {@link IssueOrderCommandType}: a reference to the ordered unit, the index of the order
 * type in the game content, the target point, a reference to the target unit and whether the order is queued. A command carries references
 * and indices, because it is read without a game; {@link IssueOrderCommandType#create} makes them from the objects and
 * {@link IssueOrderCommandType#execute} resolves them against the game.
 */
public final class IssueOrderCommand {
    private final @NotNull EntityRef<Unit> unit;
    private final int orderTypeIndex;
    private final int targetX;
    private final int targetY;
    private final @Nullable EntityRef<Unit> targetUnit;
    private final boolean queued;

    /**
     * Creates an {@link IssueOrderCommand} instance.
     *
     * @param unit           the reference to the ordered unit in the game's unit pool
     * @param orderTypeIndex the index of the order type in the game content
     * @param targetX        the x coordinate of the target point
     * @param targetY        the y coordinate of the target point
     * @param targetUnit     the reference to the target unit, or {@code null} for none
     * @param queued         whether the order is queued after the unit's orders instead of replacing them
     */
    public IssueOrderCommand(@NotNull EntityRef<Unit> unit, int orderTypeIndex, int targetX, int targetY, @Nullable EntityRef<Unit> targetUnit,
                             boolean queued) {
        this.unit           = unit;
        this.orderTypeIndex = orderTypeIndex;
        this.targetX        = targetX;
        this.targetY        = targetY;
        this.targetUnit     = targetUnit;
        this.queued         = queued;
    }

    /**
     * @return the reference to the ordered unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getUnit() {
        return this.unit;
    }

    /**
     * @return the index of the order type in the game content
     */
    public int getOrderTypeIndex() {
        return this.orderTypeIndex;
    }

    /**
     * @return the x coordinate of the target point
     */
    public int getTargetX() {
        return this.targetX;
    }

    /**
     * @return the y coordinate of the target point
     */
    public int getTargetY() {
        return this.targetY;
    }

    /**
     * @return the reference to the target unit, or {@code null} for none
     */
    public @Nullable EntityRef<Unit> getTargetUnit() {
        return this.targetUnit;
    }

    /**
     * @return {@code true} if the order is queued after the unit's orders, {@code false} if it replaces them
     */
    public boolean isQueued() {
        return this.queued;
    }
}
