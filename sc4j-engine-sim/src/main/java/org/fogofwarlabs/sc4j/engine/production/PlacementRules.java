package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Decides where a building may stand: its footprint around a site's center and whether the site takes it. The construction system places its
 * buildings by these rules ({@link ConstructionSystem#getPlacementRules()}); the computer players look for sites and the client draws the
 * placement footprint with the same rules, so a site the client shows as free is free in the game.
 * <p>
 * Positions are world units; the footprint is centered on the site.
 * <p>
 * Determinism contract: the checks read the game state, change nothing, draw no random value and allocate nothing.
 */
public interface PlacementRules {
    /**
     * Returns the width of a building's footprint.
     *
     * @param type the building type
     * @return the width in world units
     */
    int getFootprintWidth(@NotNull UnitType type);

    /**
     * Returns the height of a building's footprint.
     *
     * @param type the building type
     * @return the height in world units
     */
    int getFootprintHeight(@NotNull UnitType type);

    /**
     * Returns the distance between two neighbouring sites of a building type that a search for a site tries, for example the computer players'
     * search around their base.
     *
     * @param type the building type
     * @return the distance in world units, at least {@code 1}
     */
    int getSiteStep(@NotNull UnitType type);

    /**
     * Checks whether a unit keeps a building from being placed over it.
     *
     * @param unit the unit
     * @return {@code true} if the unit blocks a building's placement, {@code false} otherwise
     */
    boolean isPlacementBlocker(@NotNull Unit unit);

    /**
     * Checks whether a site takes a building: the terrain under its footprint and the units on it.
     *
     * @param type the building type
     * @param x    the x coordinate of the site's center
     * @param y    the y coordinate of the site's center
     * @return the verdict of the site
     */
    @NotNull PlacementVerdict checkSite(@NotNull UnitType type, int x, int y);
}
