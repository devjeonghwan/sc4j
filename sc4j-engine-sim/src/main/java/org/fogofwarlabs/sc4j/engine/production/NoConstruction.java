package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds nothing: the {@link ConstructionSystem} of a game without construction, which the game definition registers when the mod registers none.
 * No worker constructs, every construction is {@link ActionVerdict#UNSUPPORTED}, and its placement rules take no site. It keeps no state, and its
 * phase does nothing.
 */
public final class NoConstruction implements ConstructionSystem, TickPhase {
    /**
     * Takes no building anywhere: the placement rules of a game without construction. A footprint is one world unit, and no unit blocks.
     */
    private static final class NoSites implements PlacementRules {
        /**
         * Returns the width of a building's footprint.
         *
         * @param type the building type
         * @return {@code 1}: no building is placed
         */
        @Override
        public int getFootprintWidth(@NotNull UnitType type) {
            return 1;
        }

        /**
         * Returns the height of a building's footprint.
         *
         * @param type the building type
         * @return {@code 1}: no building is placed
         */
        @Override
        public int getFootprintHeight(@NotNull UnitType type) {
            return 1;
        }

        /**
         * Returns the distance between two neighbouring sites of a building type that a search for a site tries, for example the computer
         * players' search around their base.
         *
         * @param type the building type
         * @return {@code 1}: no building is placed
         */
        @Override
        public int getSiteStep(@NotNull UnitType type) {
            return 1;
        }

        /**
         * Checks whether a unit keeps a building from being placed over it.
         *
         * @param unit the unit
         * @return {@code false}: no building is placed
         */
        @Override
        public boolean isPlacementBlocker(@NotNull Unit unit) {
            return false;
        }

        /**
         * Returns the grid whose cells a building's footprint covers and on which sites line up.
         *
         * @return {@code null}: no site takes a building
         */
        @Override
        public @Nullable GridTopology findSiteGrid() {
            return null;
        }

        /**
         * Checks whether a site takes a building that a builder places, as a viewer knows it: the terrain under its footprint and the units on
         * it that the viewer sees, the builder only when it stays where it stands.
         *
         * @param builder the unit that places the building, or {@code null} for a site without builder
         * @param type    the building type
         * @param x       the x coordinate of the site's center
         * @param y       the y coordinate of the site's center
         * @param viewer  the player whose view counts, or {@code null} for every unit
         * @return {@link PlacementVerdict#NOT_BUILDABLE}: no site takes a building
         */
        @Override
        public @NotNull PlacementVerdict checkSite(@Nullable Unit builder, @NotNull UnitType type, int x, int y, @Nullable Player viewer) {
            return PlacementVerdict.NOT_BUILDABLE;
        }

        /**
         * Checks one cell of the site grid under the footprint of a building that a builder places, as a viewer knows it: the cell's terrain
         * and the units the viewer sees on the part of the footprint the cell covers, the builder only when it stays where it stands.
         *
         * @param builder the unit that places the building, or {@code null} for a site without builder
         * @param type    the building type
         * @param x       the x coordinate of the site's center
         * @param y       the y coordinate of the site's center
         * @param column  the column of the cell on the site grid
         * @param row     the row of the cell on the site grid
         * @param viewer  the player whose view counts, or {@code null} for every unit
         * @return {@link PlacementVerdict#NOT_BUILDABLE}: no site takes a building
         */
        @Override
        public @NotNull PlacementVerdict checkCell(@Nullable Unit builder, @NotNull UnitType type, int x, int y, int column, int row,
                                                   @Nullable Player viewer) {
            return PlacementVerdict.NOT_BUILDABLE;
        }
    }

    private final @NotNull PlacementRules placementRules;

    /**
     * Creates a {@link NoConstruction} instance.
     */
    public NoConstruction() {
        this.placementRules = new NoSites();
    }

    /**
     * @return the rules of where buildings may stand, which take no site
     */
    @Override
    public @NotNull PlacementRules getPlacementRules() {
        return this.placementRules;
    }

    /**
     * Returns the building type a worker is ordered to construct.
     *
     * @param worker the worker
     * @return {@code null}: no worker constructs
     */
    @Override
    public @Nullable UnitType getConstructionType(@NotNull Unit worker) {
        return null;
    }

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return {@code null}: no worker constructs
     */
    @Override
    public @Nullable Unit getConstructedBuilding(@NotNull Unit worker) {
        return null;
    }

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return {@code 0}: no building is under construction here
     */
    @Override
    public int getConstructionRemainingTime(@NotNull Unit building) {
        return 0;
    }

    /**
     * Returns the ticks the construction of a building takes in all, so that its progress is the share of this time that has passed.
     *
     * @param building the building
     * @return {@code 0}: no building is under construction here
     */
    @Override
    public int getConstructionTotalTime(@NotNull Unit building) {
        return 0;
    }

    /**
     * Returns what constructing a building type costs.
     *
     * @param type the building type
     * @return {@link ResourceCost#NONE}: nothing is constructed
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return ResourceCost.NONE;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The system without construction uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether a worker may construct a building type now, wherever its site will be, by the rules {@link #orderConstruction} applies. The
     * owner of the worker is the player the check is for.
     *
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#UNSUPPORTED}: no worker constructs
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a worker may construct a building type at a site now: {@link #checkConstruction(Unit, UnitType)}, then the site by the
     * placement rules, as {@link #placeBuilding} checks it.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#UNSUPPORTED}: no worker constructs
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a worker is close enough to a building site to place the building.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param reach  the largest distance in world units between the worker and the footprint
     * @return {@code false}: no worker places a building
     */
    @Override
    public boolean isNearSite(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach) {
        return false;
    }

    /**
     * Orders a worker to construct a building at a site after checking it ({@link #checkConstruction(Unit, UnitType)}): the worker goes there and
     * places the building; the cost is spent when the building is placed.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#UNSUPPORTED}: no worker constructs
     */
    @Override
    public @NotNull ActionVerdict orderConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Places a building under construction for a worker's owner at a site after checking it ({@link #checkConstruction(Unit, UnitType, int, int)})
     * and spending its cost; the step of the worker's build order that reached the site.
     *
     * @param worker the worker, the actor of the check
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@code null}: no building is placed
     */
    @Override
    public @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return null;
    }

    /**
     * Sets the building a worker constructs, after the worker placed it and stays by it.
     * <p>
     * No worker constructs, so nothing changes.
     *
     * @param worker   the worker
     * @param building the building
     */
    @Override
    public void setConstructedBuilding(@NotNull Unit worker, @NotNull Unit building) {
    }

    /**
     * Clears the construction type and the constructed building of a worker, when its build order ends.
     * <p>
     * No worker constructs, so nothing changes.
     *
     * @param worker the worker
     */
    @Override
    public void clearConstruction(@NotNull Unit worker) {
    }

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game.
     *
     * @param building the building
     * @return {@code false}: no building is under construction here
     */
    @Override
    public boolean cancelConstruction(@NotNull Unit building) {
        return false;
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * No construction advances.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
