package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names what an order is aimed at: nothing, a point, a unit, or a point and a unit (a unit pointed at a position, such as a click on a unit).
 * Positions are world units. A target of a unit without a point stands at the unit's position.
 * <p>
 * The factories create read-only targets; a caller that gives orders in a hot path keeps one {@link MutableOrderTarget} and refills it for each
 * order, so giving an order allocates nothing. The order system copies what it keeps of a target, so a caller may change or reuse it after the
 * call.
 */
public class OrderTarget {
    /**
     * The target of an order aimed at nothing.
     */
    public static final @NotNull OrderTarget NONE = new OrderTarget();

    /**
     * Creates an {@link OrderTarget} instance of a point.
     *
     * @param x the x coordinate of the point
     * @param y the y coordinate of the point
     * @return the created {@link OrderTarget} instance
     */
    public static @NotNull OrderTarget ofPoint(int x, int y) {
        OrderTarget target = new OrderTarget();

        target.assign(true, x, y, null);

        return target;
    }

    /**
     * Creates an {@link OrderTarget} instance of a unit, without a point of its own.
     *
     * @param unit the target unit
     * @return the created {@link OrderTarget} instance
     */
    public static @NotNull OrderTarget ofUnit(@NotNull Unit unit) {
        OrderTarget target = new OrderTarget();

        target.assign(false, 0, 0, unit);

        return target;
    }

    /**
     * Creates an {@link OrderTarget} instance of a point and, if there is one, a unit at it.
     *
     * @param x    the x coordinate of the point
     * @param y    the y coordinate of the point
     * @param unit the target unit, or {@code null} for a point target
     * @return the created {@link OrderTarget} instance
     */
    public static @NotNull OrderTarget of(int x, int y, @Nullable Unit unit) {
        OrderTarget target = new OrderTarget();

        target.assign(true, x, y, unit);

        return target;
    }

    private boolean point;
    private int x;
    private int y;
    private @Nullable Unit unit;

    /**
     * Creates an {@link OrderTarget} instance aimed at nothing. Only the factories and {@link MutableOrderTarget} create targets.
     */
    OrderTarget() {
        this.point = false;
        this.x     = 0;
        this.y     = 0;
        this.unit  = null;
    }

    /**
     * @return {@code true} if the target names neither a point nor a unit, {@code false} otherwise
     */
    public boolean isNone() {
        return !this.point && this.unit == null;
    }

    /**
     * @return {@code true} if the target names a point of its own, {@code false} for nothing or a unit without a point
     */
    public boolean hasPoint() {
        return this.point;
    }

    /**
     * @return {@code true} if the target names a unit, {@code false} otherwise
     */
    public boolean hasUnit() {
        return this.unit != null;
    }

    /**
     * @return the x coordinate of the point, of the target unit's position for a unit without a point, {@code 0} for nothing
     */
    public int getX() {
        Unit target = this.unit;

        return this.point || target == null ? this.x : target.getPositionX();
    }

    /**
     * @return the y coordinate of the point, of the target unit's position for a unit without a point, {@code 0} for nothing
     */
    public int getY() {
        Unit target = this.unit;

        return this.point || target == null ? this.y : target.getPositionY();
    }

    /**
     * @return the target unit, or {@code null} if the target names none
     */
    public @Nullable Unit getUnit() {
        return this.unit;
    }


    /**
     * @return the point and the unit, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        Unit target = this.unit;
        String unitText = target != null ? "unit " + target.getIndex() : "no unit";

        return this.point ? "(" + this.x + ", " + this.y + ", " + unitText + ")" : "(" + unitText + ")";
    }

    /**
     * Replaces the values of the target.
     *
     * @param point whether the target names a point of its own
     * @param x     the x coordinate of the point, {@code 0} without one
     * @param y     the y coordinate of the point, {@code 0} without one
     * @param unit  the target unit, or {@code null} for none
     */
    final void assign(boolean point, int x, int y, @Nullable Unit unit) {
        this.point = point;
        this.x     = x;
        this.y     = y;
        this.unit  = unit;
    }
}
