package org.fogofwarlabs.sc4j.engine.spatial;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds units by scanning the unit pool: the {@link SpatialIndex} of a game without an index of its own, which the game definition registers when
 * the mod registers none. A unit's bounds are its position, so a rectangle search finds the units whose position lies in the rectangle and a
 * nearest-unit search measures the Euclidean distance to the positions. The index order is the unit slot order; the index keeps no state, so
 * inserting, removing and relocating change nothing.
 * <p>
 * Determinism contract: the queries visit the units in slot order, change nothing, draw no random value and allocate nothing.
 */
public final class ScanningSpatialIndex implements SpatialIndex {
    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The scanning spatial index is not attached.");
        }

        return value;
    }

    private @Nullable EntityPool<Unit> units;

    /**
     * Creates a {@link ScanningSpatialIndex} instance; it is attached to its game afterwards.
     */
    public ScanningSpatialIndex() {
        this.units = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit pool.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.units = game.getPool(Unit.KIND);
    }

    /**
     * Adds a unit with its current bounds.
     * <p>
     * The scan finds every unit of the pool, so nothing changes.
     *
     * @param unit the unit
     */
    @Override
    public void insert(@NotNull Unit unit) {
    }

    /**
     * Removes a unit.
     * <p>
     * The scan finds every unit of the pool, so nothing changes.
     *
     * @param unit the unit
     */
    @Override
    public void remove(@NotNull Unit unit) {
    }

    /**
     * Moves a unit in the index by the displacement of its position; the unit has already moved. Its size is unchanged.
     * <p>
     * The scan reads the positions when it searches, so nothing changes.
     *
     * @param unit             the unit
     * @param horizontalChange the horizontal displacement
     * @param verticalChange   the vertical displacement
     */
    @Override
    public void relocate(@NotNull Unit unit, int horizontalChange, int verticalChange) {
    }

    /**
     * Finds the units whose bounds intersect a rectangle. The result is cleared first and collects the accepted units in
     * index order up to its capacity.
     * <p>
     * The units whose position lies in the rectangle, in slot order.
     *
     * @param left   the left edge
     * @param top    the top edge
     * @param right  the right edge
     * @param bottom the bottom edge
     * @param filter selects the returned units
     * @param result receives the units
     * @throws IllegalStateException if the index is not attached
     */
    @Override
    public void findInRectangle(int left, int top, int right, int bottom, @NotNull UnitFilter filter, @NotNull UnitList result) {
        EntityPool<Unit> pool = requireAttached(this.units);

        result.clear();

        for (Unit unit = pool.getFirstUsed(); unit != null && !result.isFull(); unit = pool.getNextUsed(unit)) {
            int x = unit.getPositionX();
            int y = unit.getPositionY();

            if (x >= left && x <= right && y >= top && y <= bottom && filter.accepts(unit)) {
                result.add(unit);
            }
        }
    }

    /**
     * Finds the unit nearest to a point, measured between the point and the unit bounds.
     * <p>
     * The distance is the Euclidean distance between the point and the unit's position.
     *
     * @param x               the x coordinate of the point
     * @param y               the y coordinate of the point
     * @param maximumDistance the largest distance searched
     * @param filter          selects the candidate units
     * @return the nearest accepted unit, the first in index order among equally near ones, or {@code null} if none is within the distance
     * @throws IllegalStateException if the index is not attached
     */
    @Override
    public @Nullable Unit findNearest(int x, int y, int maximumDistance, @NotNull UnitFilter filter) {
        EntityPool<Unit> pool = requireAttached(this.units);
        Unit nearest = null;
        long nearestDistance = (long) maximumDistance * maximumDistance;

        for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
            long distanceX = unit.getPositionX() - (long) x;
            long distanceY = unit.getPositionY() - (long) y;
            long distance = distanceX * distanceX + distanceY * distanceY;

            if (distance <= nearestDistance && (nearest == null || distance < nearestDistance) && filter.accepts(unit)) {
                nearest         = unit;
                nearestDistance = distance;
            }
        }

        return nearest;
    }
}
