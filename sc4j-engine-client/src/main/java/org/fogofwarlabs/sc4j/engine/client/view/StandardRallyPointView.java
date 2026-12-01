package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the rally point of one engine producer through the game's {@link RallyPoints}: the engine default {@link RallyPointView}.
 */
final class StandardRallyPointView implements RallyPointView {
    /**
     * Creates the rally point facet of a unit: a {@link StandardRallyPointView} instance over the game's rally points.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardRallyPointView} instance
     */
    static @NotNull RallyPointView create(@NotNull Game game, @NotNull Unit unit) {
        return new StandardRallyPointView(unit, game.getSystem(RallyPoints.KEY));
    }


    private final @NotNull Unit unit;
    private final @NotNull RallyPoints rallyPoints;

    private final @NotNull MutablePoint point;

    private StandardRallyPointView(@NotNull Unit unit, @NotNull RallyPoints rallyPoints) {
        this.unit        = unit;
        this.rallyPoints = rallyPoints;

        this.point = new MutablePoint();
    }

    /**
     * @return {@code true} while the producer has a rally point, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.rallyPoints.getRallyPoint(this.unit, this.point);
    }

    /**
     * @return the world x of the rally point, {@code 0} without one
     */
    @Override
    public int getX() {
        return this.isPresent() ? this.point.getX() : 0;
    }

    /**
     * @return the world y of the rally point, {@code 0} without one
     */
    @Override
    public int getY() {
        return this.isPresent() ? this.point.getY() : 0;
    }
}
