package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend;
import org.jetbrains.annotations.NotNull;

/**
 * Engine default {@link BoundaryTileSelector}: a corner rule over the grounds of a {@link TilesetLegend}, for every grid topology whose cells share
 * corners with their neighbours ({@link GridTopology#getCornerX}, {@link GridTopology#getCornerY}), such as square and diamond cells.
 * <p>
 * A ground is a tile code of the legend; the legend order is the ground order, the lowest ground first. Each corner of a cell takes the highest
 * ground of the cells of the grid that share the corner. The cell shows the highest ground of its corners over the highest ground of its other
 * corners, the lower ground: its case is the corners that have the highest ground, one bit per corner, bit {@code k} for the corner {@code k} of
 * the topology's clockwise order. A cell whose corners all have one ground shows the ground alone. Where three or more grounds meet at the corners
 * of a cell, the corners of the grounds below the lower ground show the lower ground.
 * <p>
 * So the edge of a higher ground lies in the cells of lower grounds that share a corner with it: the drawn higher ground reaches half a cell
 * beyond its cells, and a change of the ground of a cell changes the tiles of the cell and of every cell that shares a corner with it.
 * <p>
 * The tiles of a ground in the legend are its variants one after another. A variant holds the tile of the ground alone, then for each lower
 * ground in ground order one boundary tile per case from {@code 1} up to the case with every bit but one set: the boundary tile of a case over a
 * lower ground is the variant's tile {@code 1 + lower * boundaryCaseCount + case - 1}, {@code lower} being the position of the lower ground in
 * the ground order and {@code boundaryCaseCount} {@code 2^cornerCount - 2} (14 for four corners). So the lowest ground has one tile per variant,
 * the next ground {@code 1 + boundaryCaseCount} and the ground at position {@code p} {@code 1 + p * boundaryCaseCount}. The variant of a cell is
 * {@link TilesetLegend#selectVariant} of its column and row.
 */
public class StandardBoundaryTileSelector implements BoundaryTileSelector {
    private final @NotNull TilesetLegend legend;

    /**
     * Creates a {@link StandardBoundaryTileSelector} instance.
     *
     * @param legend the grounds in ground order, the lowest first, and their tiles
     */
    public StandardBoundaryTileSelector(@NotNull TilesetLegend legend) {
        this.legend = legend;
    }

    /**
     * @return the grounds in ground order, the lowest first, and their tiles
     */
    public @NotNull TilesetLegend getLegend() {
        return this.legend;
    }


    /**
     * Selects the tile of a cell: the tile of the highest ground of the cell's corners over the highest ground of its other corners for the case
     * of the corners that have the highest ground.
     *
     * @param grounds the grounds of the map's cells
     * @param column  the column of the cell
     * @param row     the row of the cell
     * @return the tile of the cell, {@code 0} or more
     * @throws IndexOutOfBoundsException if the cell is outside the grid of the grounds
     * @throws IllegalArgumentException  if a ground around the cell is not in the legend or its tile count is not a multiple of its variant size
     */
    @Override
    public int selectTile(@NotNull TerrainLayer grounds, int column, int row) {
        GridTopology grid = grounds.getGrid();

        if (!grid.contains(column, row)) {
            throw Exceptions.newIndexOutOfBoundsException("The cell {0}, {1} lies outside the grid of the grounds.", column, row);
        }

        int cornerCount = grid.getCornerCount();
        int boundaryCaseCount = (1 << cornerCount) - 2;
        int[] cornerGrounds = new int[cornerCount];
        int highest = 0;
        int lower = -1;
        int corners = 0;

        for (int corner = 0; corner < cornerCount; corner++) {
            cornerGrounds[corner] = this.findCornerGround(grounds, column, row, corner);
            highest               = Math.max(highest, cornerGrounds[corner]);
        }

        for (int corner = 0; corner < cornerCount; corner++) {
            if (cornerGrounds[corner] == highest) {
                corners |= 1 << corner;
            } else {
                lower = Math.max(lower, cornerGrounds[corner]);
            }
        }

        char code = this.legend.getCodes().charAt(highest);
        int tileCount = this.legend.getVariantCount(code);
        int variantSize = 1 + highest * boundaryCaseCount;

        if (tileCount % variantSize != 0) {
            throw Exceptions.newIllegalArgumentException("The ground {0} has {1} tiles, not variants of {2} tiles.", code, tileCount, variantSize);
        }

        int variant = TilesetLegend.selectVariant(column, row, tileCount / variantSize);
        int tile = lower < 0 ? 0 : 1 + lower * boundaryCaseCount + corners - 1;

        return this.legend.getTile(code, variant * variantSize + tile);
    }

    /**
     * Finds the ground of a corner of a cell: the highest ground of the cells of the grid that share the corner.
     *
     * @param grounds the grounds of the map's cells
     * @param column  the column of the cell
     * @param row     the row of the cell
     * @param corner  the corner, {@code 0} up to the corner count of the topology excluded
     * @return the position of the ground in the legend order
     * @throws IllegalArgumentException if a ground of the cells is not in the legend
     */
    protected int findCornerGround(@NotNull TerrainLayer grounds, int column, int row, int corner) {
        GridTopology grid = grounds.getGrid();
        int cornerX = grid.getCornerX(column, row, corner);
        int cornerY = grid.getCornerY(column, row, corner);
        int ground = this.findGround(grounds, column, row);

        for (int neighbour = 0; neighbour < grid.getNeighbourCount(); neighbour++) {
            int neighbourColumn = grid.getNeighbourColumn(column, row, neighbour);
            int neighbourRow = grid.getNeighbourRow(column, row, neighbour);

            if (!grid.contains(neighbourColumn, neighbourRow)) {
                continue;
            }

            for (int neighbourCorner = 0; neighbourCorner < grid.getCornerCount(); neighbourCorner++) {
                if (grid.getCornerX(neighbourColumn, neighbourRow, neighbourCorner) == cornerX &&
                    grid.getCornerY(neighbourColumn, neighbourRow, neighbourCorner) == cornerY) {
                    ground = Math.max(ground, this.findGround(grounds, neighbourColumn, neighbourRow));

                    break;
                }
            }
        }

        return ground;
    }

    /**
     * Finds the ground of a cell.
     *
     * @param grounds the grounds of the map's cells
     * @param column  the column of the cell
     * @param row     the row of the cell
     * @return the position of the cell's ground in the legend order
     * @throws IllegalArgumentException if the cell's ground is not in the legend
     */
    protected int findGround(@NotNull TerrainLayer grounds, int column, int row) {
        char code = (char) grounds.get(column, row);
        int ground = this.legend.getCodes().indexOf(code);

        if (ground < 0) {
            throw Exceptions.newIllegalArgumentException("The ground {0} of the cell {1}, {2} is not in the legend.", code, column, row);
        }

        return ground;
    }
}
