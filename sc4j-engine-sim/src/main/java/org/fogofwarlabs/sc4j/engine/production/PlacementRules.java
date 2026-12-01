package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides where a building may stand: its footprint around a site's center and whether the site takes it. The construction system places its
 * buildings by these rules ({@link ConstructionSystem#getPlacementRules()}); the computer players look for sites and the client draws the
 * placement footprint with the same rules, so a site the client shows as free is free in the game.
 * <p>
 * Positions are world units; the footprint is centered on the site. A check for a viewer ({@code viewer} not {@code null}) counts only the
 * blockers the viewer sees, as a client shows a site to its player; the game itself checks without viewer.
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
     * Returns the grid whose cells a building's footprint covers and on which sites line up, for example the tile grid of the terrain of the
     * game's map; a client snaps its placement footprint to the grid and shows the verdict of each covered cell ({@link #checkCell}).
     *
     * @return the grid, or {@code null} if sites do not line up on cells
     */
    @Nullable GridTopology findSiteGrid();

    /**
     * Checks whether a site takes a building: the terrain under its footprint and the units on it.
     *
     * @param type the building type
     * @param x    the x coordinate of the site's center
     * @param y    the y coordinate of the site's center
     * @return the verdict of the site
     */
    default @NotNull PlacementVerdict checkSite(@NotNull UnitType type, int x, int y) {
        return this.checkSite(type, x, y, null);
    }

    /**
     * Checks whether a site takes a building as a viewer knows it: the terrain under its footprint and the units on it that the viewer sees.
     *
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param viewer the player whose view counts, or {@code null} for every unit
     * @return the verdict of the site
     */
    @NotNull PlacementVerdict checkSite(@NotNull UnitType type, int x, int y, @Nullable Player viewer);

    /**
     * Checks one cell of the site grid under a building's footprint as a viewer knows it: the cell's terrain and the units the viewer sees on
     * the part of the footprint the cell covers. The site takes the building when it takes the footprint and every covered cell is placeable.
     *
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param column the column of the cell on the site grid ({@link #findSiteGrid})
     * @param row    the row of the cell on the site grid
     * @param viewer the player whose view counts, or {@code null} for every unit
     * @return the verdict of the cell
     */
    @NotNull PlacementVerdict checkCell(@NotNull UnitType type, int x, int y, int column, int row, @Nullable Player viewer);
}
