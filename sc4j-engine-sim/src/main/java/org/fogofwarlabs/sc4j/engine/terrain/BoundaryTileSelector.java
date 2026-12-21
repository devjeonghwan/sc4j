package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Selects the tile of a map cell from the grounds of the cell and of the cells around it, such as the boundary tiles where two grounds meet. A
 * map stores the selected tile of every cell; the selection runs where grounds change, such as in a map editor, a map generator or a game that
 * changes its terrain, and the caller writes the selected tiles ({@link TerrainLayer#set} while a map is built, {@link GameTerrain#set} in a
 * game). Drawing only shows the stored tiles.
 * <p>
 * A ground and a tile are values of terrain layers over the tile grid. A selection depends only on the ground layer and the cell, so every
 * machine selects the same tiles; it changes nothing.
 * <p>
 * {@link StandardBoundaryTileSelector} is the engine default, a rule over the corners of the cells; a game replaces it with its own.
 */
public interface BoundaryTileSelector {
    /**
     * Selects the tile of a cell.
     *
     * @param grounds the grounds of the map's cells
     * @param column  the column of the cell
     * @param row     the row of the cell
     * @return the tile of the cell, {@code 0} or more
     * @throws IndexOutOfBoundsException if the cell is outside the grid of the grounds
     * @throws IllegalArgumentException  if a ground around the cell has no tiles
     */
    int selectTile(@NotNull TerrainLayer grounds, int column, int row);

    /**
     * Selects the tile of every cell of a map and writes it to the cell of a tile layer.
     *
     * @param grounds the grounds of the map's cells
     * @param tiles   receives the tiles, another layer over the same grid that is not sealed
     * @throws IllegalArgumentException if the layers are the same layer or have different grids, or a ground has no tiles
     * @throws IllegalStateException    if the tile layer is sealed
     */
    default void selectTiles(@NotNull TerrainLayer grounds, @NotNull TerrainLayer tiles) {
        if (grounds == tiles) {
            throw Exceptions.newIllegalArgumentException("The grounds and the tiles are the same layer.");
        }

        if (grounds.getGrid() != tiles.getGrid()) {
            throw Exceptions.newIllegalArgumentException("The grounds and the tiles lie on different grids.");
        }

        for (int row = 0; row < grounds.getGrid().getRowCount(); row++) {
            for (int column = 0; column < grounds.getGrid().getColumnCount(); column++) {
                tiles.set(column, row, this.selectTile(grounds, column, row));
            }
        }
    }
}
