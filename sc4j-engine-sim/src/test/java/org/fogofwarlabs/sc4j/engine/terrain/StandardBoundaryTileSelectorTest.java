package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests that {@link StandardBoundaryTileSelector} gives each cell the tile of the highest ground of its corners over the highest ground of its
 * other corners for the case of the corners that have the highest ground, on square and diamond grids.
 */
final class StandardBoundaryTileSelectorTest {
    private static final char LOWLAND = '.';
    private static final char WATER = '~';
    private static final char ROCK = '#';

    private static final int LOWLAND_GROUND = 0;
    private static final int WATER_GROUND = 1;
    private static final int ROCK_GROUND = 2;

    private static final int BOUNDARY_CASE_COUNT = 14;
    private static final int FULL_CASE = 15;

    private static final int LOWLAND_FIRST_TILE = 0;
    private static final int WATER_FIRST_TILE = 50;
    private static final int ROCK_FIRST_TILE = 100;
    private static final int ROCK_VARIANTS = 2;

    private static final int MAP_SIZE = 5;
    private static final int CENTER = 2;

    private static final int SQUARE_CELL_SIZE = 32;
    private static final int DIAMOND_WIDTH = 64;
    private static final int DIAMOND_HEIGHT = 32;

    /**
     * Returns the number of tiles of a variant of a ground: the ground alone and {@value #BOUNDARY_CASE_COUNT} boundary tiles per lower ground.
     */
    private static int countVariantTiles(int ground) {
        return 1 + ground * BOUNDARY_CASE_COUNT;
    }

    /**
     * Creates the tile indices of a ground: its variants one after another.
     */
    private static int @NotNull [] createTiles(int firstTile, int ground, int variantCount) {
        int[] tiles = new int[variantCount * countVariantTiles(ground)];

        for (int index = 0; index < tiles.length; index++) {
            tiles[index] = firstTile + index;
        }

        return tiles;
    }

    /**
     * Creates a ground layer of lowland everywhere.
     */
    private static @NotNull TerrainLayer createGrounds(@NotNull GridTopology grid) {
        TerrainLayer grounds = new TerrainLayer(grid, TerrainLayerKey.TILE.getMaximumValue());

        for (int row = 0; row < grid.getRowCount(); row++) {
            for (int column = 0; column < grid.getColumnCount(); column++) {
                grounds.set(column, row, LOWLAND);
            }
        }

        return grounds;
    }

    /**
     * Returns the rock tile of a cell for a case of its corners over a lower ground.
     */
    private static int selectRock(int column, int row, int lower, int corners) {
        int variant = TilesetLegend.selectVariant(column, row, ROCK_VARIANTS);
        int tile = corners == FULL_CASE ? 0 : 1 + lower * BOUNDARY_CASE_COUNT + corners - 1;

        return ROCK_FIRST_TILE + variant * countVariantTiles(ROCK_GROUND) + tile;
    }


    private final @NotNull StandardBoundaryTileSelector selector;

    StandardBoundaryTileSelectorTest() {
        Map<Character, int[]> tiles = new LinkedHashMap<>();

        tiles.put(LOWLAND, createTiles(LOWLAND_FIRST_TILE, LOWLAND_GROUND, 1));
        tiles.put(WATER, createTiles(WATER_FIRST_TILE, WATER_GROUND, 1));
        tiles.put(ROCK, createTiles(ROCK_FIRST_TILE, ROCK_GROUND, ROCK_VARIANTS));

        this.selector = new StandardBoundaryTileSelector(new TilesetLegend(tiles));
    }

    @Test
    void select_tile_should_draw_the_edge_of_a_higher_ground_into_the_cells_that_share_its_corners() {
        TerrainLayer grounds = createGrounds(new SquareGridTopology(SQUARE_CELL_SIZE, MAP_SIZE, MAP_SIZE));

        grounds.set(CENTER, CENTER, ROCK);

        Assertions.assertEquals(selectRock(CENTER, CENTER, LOWLAND_GROUND, FULL_CASE), this.selector.selectTile(grounds, CENTER, CENTER));
        Assertions.assertEquals(selectRock(CENTER, CENTER - 1, LOWLAND_GROUND, 0b1100), this.selector.selectTile(grounds, CENTER, CENTER - 1));
        Assertions.assertEquals(selectRock(CENTER + 1, CENTER, LOWLAND_GROUND, 0b1001), this.selector.selectTile(grounds, CENTER + 1, CENTER));
        Assertions.assertEquals(selectRock(CENTER - 1, CENTER - 1, LOWLAND_GROUND, 0b0100), this.selector.selectTile(grounds, CENTER - 1, CENTER - 1));
        Assertions.assertEquals(selectRock(CENTER + 1, CENTER + 1, LOWLAND_GROUND, 0b0001), this.selector.selectTile(grounds, CENTER + 1, CENTER + 1));
        Assertions.assertEquals(LOWLAND_FIRST_TILE, this.selector.selectTile(grounds, 0, 0));
        Assertions.assertEquals(LOWLAND_FIRST_TILE, this.selector.selectTile(grounds, MAP_SIZE - 1, CENTER));
    }

    @Test
    void select_tile_should_give_the_same_corner_cases_on_a_diamond_grid() {
        GridTopology grid = new IsometricGridTopology(DIAMOND_WIDTH, DIAMOND_HEIGHT, MAP_SIZE, MAP_SIZE);
        TerrainLayer grounds = createGrounds(grid);
        List<Integer> neighbourCornerCounts = new ArrayList<>();

        grounds.set(CENTER, CENTER, ROCK);

        Assertions.assertEquals(selectRock(CENTER, CENTER, LOWLAND_GROUND, FULL_CASE), this.selector.selectTile(grounds, CENTER, CENTER));

        for (int neighbour = 0; neighbour < grid.getNeighbourCount(); neighbour++) {
            int column = grid.getNeighbourColumn(CENTER, CENTER, neighbour);
            int row = grid.getNeighbourRow(CENTER, CENTER, neighbour);
            int tile = this.selector.selectTile(grounds, column, row);
            int corners = (tile - ROCK_FIRST_TILE) % countVariantTiles(ROCK_GROUND);

            Assertions.assertEquals(selectRock(column, row, LOWLAND_GROUND, corners), tile);

            neighbourCornerCounts.add(Integer.bitCount(corners));
        }

        Assertions.assertEquals(4, neighbourCornerCounts.stream().filter(count -> count == 2).count(), neighbourCornerCounts.toString());
        Assertions.assertEquals(4, neighbourCornerCounts.stream().filter(count -> count == 1).count(), neighbourCornerCounts.toString());
        Assertions.assertEquals(LOWLAND_FIRST_TILE, this.selector.selectTile(grounds, 0, MAP_SIZE - 1));
    }

    @Test
    void select_tile_should_show_the_highest_ground_over_the_next_lower_ground_of_the_corners() {
        TerrainLayer grounds = createGrounds(new SquareGridTopology(SQUARE_CELL_SIZE, MAP_SIZE, MAP_SIZE));

        grounds.set(CENTER, CENTER, ROCK);
        grounds.set(CENTER - 1, CENTER, WATER);

        int rockOverWater = this.selector.selectTile(grounds, CENTER - 1, CENTER);
        int waterOverLowland = WATER_FIRST_TILE + 1 + LOWLAND_GROUND * BOUNDARY_CASE_COUNT + 0b0110 - 1;

        Assertions.assertEquals(selectRock(CENTER - 1, CENTER, WATER_GROUND, 0b0110), rockOverWater);
        Assertions.assertNotEquals(selectRock(CENTER - 1, CENTER, LOWLAND_GROUND, 0b0110), rockOverWater);
        Assertions.assertEquals(selectRock(CENTER - 1, CENTER - 1, WATER_GROUND, 0b0100), this.selector.selectTile(grounds, CENTER - 1, CENTER - 1));
        Assertions.assertEquals(selectRock(CENTER, CENTER - 1, LOWLAND_GROUND, 0b1100), this.selector.selectTile(grounds, CENTER, CENTER - 1));
        Assertions.assertEquals(waterOverLowland, this.selector.selectTile(grounds, CENTER - 2, CENTER));
    }

    @Test
    void select_tiles_should_fill_a_tile_layer_with_the_tile_of_every_cell() {
        GridTopology grid = new SquareGridTopology(SQUARE_CELL_SIZE, MAP_SIZE, MAP_SIZE);
        TerrainLayer grounds = createGrounds(grid);
        TerrainLayer tiles = new TerrainLayer(grid, TerrainLayerKey.TILE.getMaximumValue());

        grounds.set(0, MAP_SIZE - 1, ROCK);

        this.selector.selectTiles(grounds, tiles);

        for (int row = 0; row < MAP_SIZE; row++) {
            for (int column = 0; column < MAP_SIZE; column++) {
                Assertions.assertEquals(this.selector.selectTile(grounds, column, row), tiles.get(column, row));
            }
        }

        Assertions.assertEquals(selectRock(0, MAP_SIZE - 1, LOWLAND_GROUND, FULL_CASE), tiles.get(0, MAP_SIZE - 1));
        Assertions.assertEquals(selectRock(1, MAP_SIZE - 1, LOWLAND_GROUND, 0b1001), tiles.get(1, MAP_SIZE - 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.selector.selectTiles(grounds, grounds));
        Assertions.assertEquals(ROCK, grounds.get(0, MAP_SIZE - 1));
    }

    @Test
    void select_tile_should_reject_grounds_without_tiles() {
        TerrainLayer grounds = createGrounds(new SquareGridTopology(SQUARE_CELL_SIZE, MAP_SIZE, MAP_SIZE));
        TerrainLayer uneven = createGrounds(grounds.getGrid());
        Map<Character, int[]> unevenTiles = new LinkedHashMap<>();

        unevenTiles.put(LOWLAND, new int[]{0});
        unevenTiles.put(ROCK, new int[]{1, 2});

        StandardBoundaryTileSelector unevenSelector = new StandardBoundaryTileSelector(new TilesetLegend(unevenTiles));

        grounds.set(1, 1, 'x');
        uneven.set(1, 1, ROCK);

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.selector.selectTile(grounds, 0, 0));
        Assertions.assertEquals(LOWLAND_FIRST_TILE, this.selector.selectTile(grounds, MAP_SIZE - 1, MAP_SIZE - 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> unevenSelector.selectTile(uneven, 0, 0));
        Assertions.assertEquals(0, unevenSelector.selectTile(uneven, MAP_SIZE - 1, MAP_SIZE - 1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> this.selector.selectTile(grounds, MAP_SIZE, 0));
    }
}
