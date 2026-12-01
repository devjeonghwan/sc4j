package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.jetbrains.annotations.NotNull;

/**
 * Stores one small value per cell of a grid: a layer of a terrain, such as whether a cell is buildable ({@code 0} or {@code 1}) or how high it
 * lies ({@code 0} up to {@value #MAXIMUM_VALUE}). A new layer is {@code 0} everywhere; a cell outside the grid reads as {@code 0}.
 */
public final class TerrainLayer {
    /**
     * The largest value a cell holds.
     */
    public static final int MAXIMUM_VALUE = 255;

    private static final int BYTE_MASK = 0xFF;

    private final @NotNull GridTopology grid;

    private final byte @NotNull [] values;

    /**
     * Creates a {@link TerrainLayer} instance that is {@code 0} in every cell.
     *
     * @param grid the grid of the layer's cells
     */
    public TerrainLayer(@NotNull GridTopology grid) {
        this.grid = grid;

        this.values = new byte[grid.getColumnCount() * grid.getRowCount()];
    }

    /**
     * @return the grid of the layer's cells
     */
    public @NotNull GridTopology getGrid() {
        return this.grid;
    }


    /**
     * Reads the value of a cell.
     *
     * @param column the column
     * @param row    the row
     * @return the value, {@code 0} for a cell outside the grid
     */
    public int get(int column, int row) {
        return this.grid.contains(column, row) ? this.values[row * this.grid.getColumnCount() + column] & BYTE_MASK : 0;
    }

    /**
     * Checks whether a cell holds a value other than {@code 0}.
     *
     * @param column the column
     * @param row    the row
     * @return {@code true} if the cell's value is not {@code 0}, {@code false} otherwise or for a cell outside the grid
     */
    public boolean isSet(int column, int row) {
        return this.get(column, row) != 0;
    }

    /**
     * Sets the value of a cell.
     *
     * @param column the column
     * @param row    the row
     * @param value  the value, {@code 0} up to {@value #MAXIMUM_VALUE}
     * @throws IndexOutOfBoundsException if the cell is outside the grid
     * @throws IllegalArgumentException  if the value is outside its range
     */
    public void set(int column, int row, int value) {
        if (!this.grid.contains(column, row)) {
            throw Exceptions.newIndexOutOfBoundsException("The cell is outside the terrain layer: {0}, {1}", column, row);
        }

        if (value < 0 || value > MAXIMUM_VALUE) {
            throw Exceptions.newIllegalArgumentException("A terrain layer value is outside its range: {0}", value);
        }

        this.values[row * this.grid.getColumnCount() + column] = (byte) value;
    }
}
