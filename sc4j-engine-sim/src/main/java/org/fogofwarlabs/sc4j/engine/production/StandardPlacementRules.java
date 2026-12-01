package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.FootprintProperty;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.CellRange;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.UnitLayerRules;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places buildings on the buildable tiles of the terrain of the game's map, away from units that cannot be pushed aside: the engine default
 * {@link PlacementRules}, which the {@link StandardConstructionSystem} creates for its game.
 * <p>
 * A building's footprint is the block of cells of its type's footprint ({@link UnitProperties#FOOTPRINT}) on the tile grid of the terrain of the
 * game's map ({@link Game#findMap()}), centered on the site; without a map, or for a type without footprint, it is the type's collision bounds
 * ({@link UnitProperties#COLLISION}). A site takes the building when the footprint lies on the map, every tile that overlaps the footprint
 * ({@link GridTopology#overlaps}) is buildable on the terrain (any site without a map) and no placement blocker overlaps the footprint by its
 * bounds in the spatial index. A placement blocker is an obstacle ({@link UnitLayerRules#isObstacle}) or a unit the movement state marks
 * immovable ({@link MotionState#isImmovable}).
 * <p>
 * Determinism contract: the checks read the game state, draw no random value and allocate nothing.
 */
public final class StandardPlacementRules implements PlacementRules {
    /**
     * The divisor that gives the half of a footprint.
     */
    private static final int HALF = 2;

    private final @Nullable TerrainGrid terrain;

    private final @NotNull TypeTable<UnitType> unitTypes;
    private final @NotNull UnitLayerRules layerRules;
    private final @NotNull MotionState motion;
    private final @NotNull SpatialIndex spatialIndex;

    private final @NotNull UnitFilter blockerFilter;
    private final @NotNull UnitList blockers;
    private final @NotNull CellRange tiles;

    /**
     * Creates a {@link StandardPlacementRules} instance for a game whose systems exist; it reads the terrain of the game's map, the unit types,
     * the movement state and the spatial index of the game.
     *
     * @param game the game
     * @throws IllegalStateException if the game has no movement system or no spatial index
     */
    public StandardPlacementRules(@NotNull Game game) {
        MapModel map = game.findMap();

        this.terrain = map != null ? map.getTerrain() : null;

        this.unitTypes    = game.getContent().getTable(UnitType.KIND);
        this.layerRules   = new UnitLayerRules(game.getContent());
        this.motion       = game.getSystem(MovementSystem.KEY).getMotionState();
        this.spatialIndex = game.getSystem(SpatialIndex.KEY);

        this.blockerFilter = this::isPlacementBlocker;
        this.blockers      = new UnitList(1);
        this.tiles         = new CellRange();
    }

    /**
     * @return the terrain of the game's map whose buildable tiles buildings are placed on, or {@code null} if the game has no map and buildings
     *         are placed anywhere free of blockers
     */
    public @Nullable TerrainGrid getTerrain() {
        return this.terrain;
    }

    /**
     * Returns the width of a building's footprint.
     * <p>
     * The width is the footprint's columns times the cell width of the terrain's tile grid, or the width of the type's collision bounds without a
     * map or a footprint.
     *
     * @param type the building type
     * @return the width in world units
     */
    @Override
    public int getFootprintWidth(@NotNull UnitType type) {
        return this.getFootprintExtent(type, FootprintProperty.WIDTH_OFFSET);
    }

    /**
     * Returns the height of a building's footprint.
     * <p>
     * The height is the footprint's rows times the cell height of the terrain's tile grid, or the height of the type's collision bounds without a
     * map or a footprint.
     *
     * @param type the building type
     * @return the height in world units
     */
    @Override
    public int getFootprintHeight(@NotNull UnitType type) {
        return this.getFootprintExtent(type, FootprintProperty.HEIGHT_OFFSET);
    }

    /**
     * Returns the distance between two neighbouring sites of a building type that a search for a site tries, for example the computer players'
     * search around their base.
     * <p>
     * The step is the cell width of the terrain's tile grid, or the footprint width without a map.
     *
     * @param type the building type
     * @return the distance in world units, at least {@code 1}
     */
    @Override
    public int getSiteStep(@NotNull UnitType type) {
        TerrainGrid attachedTerrain = this.terrain;

        return Math.max(1, attachedTerrain != null ? attachedTerrain.getTileGrid().getCellWidth() : this.getFootprintWidth(type));
    }

    /**
     * Checks whether a unit keeps a building from being placed over it.
     * <p>
     * An obstacle or an immovable unit blocks, since it cannot be pushed aside; a unit without type does not.
     *
     * @param unit the unit
     * @return {@code true} if the unit blocks a building's placement, {@code false} otherwise
     */
    @Override
    public boolean isPlacementBlocker(@NotNull Unit unit) {
        UnitType type = unit.getType();

        return type != null && (this.layerRules.isObstacle(type) || this.motion.isImmovable(unit));
    }

    /**
     * Checks whether a site takes a building: the terrain under its footprint and the units on it.
     * <p>
     * The terrain is checked first: a site whose footprint leaves the map or overlaps a tile that is not buildable is
     * {@link PlacementVerdict#NOT_BUILDABLE}, a site a placement blocker overlaps {@link PlacementVerdict#BLOCKED}.
     *
     * @param type the building type
     * @param x    the x coordinate of the site's center
     * @param y    the y coordinate of the site's center
     * @return the verdict of the site
     */
    @Override
    public @NotNull PlacementVerdict checkSite(@NotNull UnitType type, int x, int y) {
        int left = x - this.getFootprintWidth(type) / HALF;
        int top = y - this.getFootprintHeight(type) / HALF;
        int right = left + this.getFootprintWidth(type) - 1;
        int bottom = top + this.getFootprintHeight(type) - 1;
        TerrainGrid attachedTerrain = this.terrain;

        if (attachedTerrain != null && !this.isBuildable(attachedTerrain, left, top, right, bottom)) {
            return PlacementVerdict.NOT_BUILDABLE;
        }

        this.spatialIndex.findInRectangle(left, top, right, bottom, this.blockerFilter, this.blockers);

        return this.blockers.isEmpty() ? PlacementVerdict.PLACEABLE : PlacementVerdict.BLOCKED;
    }

    private boolean isBuildable(@NotNull TerrainGrid terrain, int left, int top, int right, int bottom) {
        GridTopology grid = terrain.getTileGrid();

        if (!grid.contains(grid.findColumn(left, top), grid.findRow(left, top)) ||
            !grid.contains(grid.findColumn(right, bottom), grid.findRow(right, bottom))) {
            return false;
        }

        CellRange range = this.tiles;

        range.set(grid, left, top, right, bottom);

        for (int row = range.getFirstRow(); row <= range.getLastRow(); row++) {
            for (int column = range.getFirstColumn(); column <= range.getLastColumn(); column++) {
                if (grid.overlaps(column, row, left, top, right, bottom) && !terrain.isBuildable(column, row)) {
                    return false;
                }
            }
        }

        return true;
    }

    private int getFootprintExtent(@NotNull UnitType type, int offset) {
        int typeIndex = this.unitTypes.indexOf(type);
        int cells = this.unitTypes.getColumn(UnitProperties.FOOTPRINT).get(typeIndex * FootprintProperty.VALUE_COUNT + offset);
        TerrainGrid attachedTerrain = this.terrain;
        boolean horizontal = offset == FootprintProperty.WIDTH_OFFSET;

        if (cells > 0 && attachedTerrain != null) {
            GridTopology tiles = attachedTerrain.getTileGrid();

            return cells * (horizontal ? tiles.getCellWidth() : tiles.getCellHeight());
        }

        IntColumn shapes = this.unitTypes.getColumn(UnitProperties.COLLISION);
        int shape = typeIndex * CollisionShapeProperty.VALUE_COUNT;

        return horizontal
               ? shapes.get(shape + CollisionShapeProperty.LEFT_OFFSET) + shapes.get(shape + CollisionShapeProperty.RIGHT_OFFSET) + 1
               : shapes.get(shape + CollisionShapeProperty.UP_OFFSET) + shapes.get(shape + CollisionShapeProperty.DOWN_OFFSET) + 1;
    }
}
