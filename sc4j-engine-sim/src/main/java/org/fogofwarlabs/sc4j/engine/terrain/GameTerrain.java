package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the terrain of one running game: its own copy of every layer of the map's sealed terrain ({@link TerrainGrid}), which the game changes
 * while it runs, such as ground that spreads under buildings or a wall that is destroyed. The systems read the terrain of their game here
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#getTerrain()}), never the map's, so a change reaches every system of the game and no other game
 * of the map.
 * <p>
 * A change sets one cell of one layer ({@link #setBuildable}, {@link #setElevation}, {@link #setPassable}); the movement layers are those of the
 * map's terrain. Every changed cell is listed per layer in the order it first changed: the state hash mixes, and the state snapshot writes, the
 * listed cells with their values, so an unchanged terrain adds nothing but the list sizes. A restore puts the listed cells back to the map's
 * values, then applies the snapshot's cells.
 * <p>
 * A system that derives data from the terrain, such as walk clearance or the elevation of sight cells, recomputes it when the change count
 * differs from the one it saw ({@link #getChangeCount()}); the count grows with every change and every restore, and is not game state.
 * <p>
 * Determinism contract: the queries change nothing and allocate nothing; a change allocates only when a layer's list of changed cells grows. A
 * cell outside the map passes nothing, takes no building and is at elevation {@code 0}.
 */
public final class GameTerrain implements StateHashContributor, SnapshotContributor {
    /**
     * The changes of one layer: the game's copy of the layer and its changed cells in the order they first changed.
     */
    private static final class LayerChanges {
        private static final int INITIAL_CAPACITY = 16;

        private final @NotNull TerrainLayer source;
        private final @NotNull TerrainLayer layer;

        private boolean @Nullable [] listed;
        private int @NotNull [] cells;
        private int count;

        /**
         * Creates a {@link LayerChanges} instance with a copy of a layer and no change.
         *
         * @param source the layer of the map's terrain
         */
        LayerChanges(@NotNull TerrainLayer source) {
            this.source = source;
            this.layer  = new TerrainLayer(source);

            this.listed = null;
            this.cells  = new int[INITIAL_CAPACITY];
            this.count  = 0;
        }

        /**
         * Sets the value of a cell and lists the cell if it is not listed yet.
         */
        void set(int cell, int value) {
            boolean[] attachedListed = this.listed;

            if (attachedListed == null) {
                attachedListed = new boolean[this.source.getGrid().getColumnCount() * this.source.getGrid().getRowCount()];

                this.listed = attachedListed;
            }

            if (!attachedListed[cell]) {
                if (this.count == this.cells.length) {
                    this.cells = Arrays.copyOf(this.cells, this.count * 2);
                }

                attachedListed[cell]   = true;
                this.cells[this.count] = cell;
                this.count++;
            }

            this.layer.writeCell(cell, value);
        }

        /**
         * Puts every listed cell back to the value of the map's layer and empties the list.
         */
        void revert() {
            boolean[] attachedListed = this.listed;

            for (int index = 0; index < this.count; index++) {
                int cell = this.cells[index];

                this.layer.writeCell(cell, this.source.readCell(cell));

                if (attachedListed != null) {
                    attachedListed[cell] = false;
                }
            }

            this.count = 0;
        }

        void contributeStateHash(@NotNull StateHash hash) {
            hash.mix(this.count);

            for (int index = 0; index < this.count; index++) {
                int cell = this.cells[index];

                hash.mix(cell);
                hash.mix(this.layer.readCell(cell));
            }
        }

        void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.count);

            for (int index = 0; index < this.count; index++) {
                int cell = this.cells[index];

                writer.writeInt(cell);
                writer.writeInt(this.layer.readCell(cell));
            }
        }

        void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.revert();

            int changeCount = reader.readInt();
            int cellCount = this.source.getGrid().getColumnCount() * this.source.getGrid().getRowCount();

            if (changeCount < 0 || changeCount > cellCount) {
                throw Exceptions.newIOException("The terrain snapshot lists {0} changed cells of {1}.", changeCount, cellCount);
            }

            for (int index = 0; index < changeCount; index++) {
                int cell = reader.readInt();
                int value = reader.readInt();

                if (cell < 0 || cell >= cellCount || value < 0 || value > TerrainLayer.MAXIMUM_VALUE) {
                    throw Exceptions.newIOException("The terrain snapshot holds the cell {0} with the value {1}.", cell, value);
                }

                this.set(cell, value);
            }
        }
    }

    private static @NotNull TerrainLayer requirePassability(@NotNull TerrainGrid terrain, @NotNull MovementLayer layer) {
        TerrainLayer passability = terrain.findPassability(layer);

        if (passability == null) {
            throw Exceptions.newIllegalStateException("The terrain has no passability of its movement layer {0}.", layer);
        }

        return passability;
    }


    private final @NotNull TerrainGrid mapTerrain;

    private final @NotNull LayerChanges buildability;
    private final @NotNull LayerChanges elevations;
    private final @NotNull List<@NotNull MovementLayer> movementLayers;
    private final @NotNull LayerChanges @NotNull [] passabilities;

    private int changeCount;

    /**
     * Creates a {@link GameTerrain} instance with copies of the layers of a map's terrain and no change. The game creates its terrain.
     *
     * @param mapTerrain the sealed terrain of the game's map
     * @throws IllegalArgumentException if the map's terrain is not sealed
     */
    @ApiStatus.Internal
    public GameTerrain(@NotNull TerrainGrid mapTerrain) {
        if (!mapTerrain.isSealed()) {
            throw Exceptions.newIllegalArgumentException("The terrain of a game copies a sealed map terrain.");
        }

        this.mapTerrain = mapTerrain;

        this.buildability   = new LayerChanges(mapTerrain.getBuildability());
        this.elevations     = new LayerChanges(mapTerrain.getElevations());
        this.movementLayers = mapTerrain.getMovementLayers();
        this.passabilities  = new LayerChanges[this.movementLayers.size()];

        for (int index = 0; index < this.passabilities.length; index++) {
            this.passabilities[index] = new LayerChanges(requirePassability(mapTerrain, this.movementLayers.get(index)));
        }

        this.changeCount = 0;
    }

    /**
     * @return the sealed terrain of the map, as it was loaded
     */
    public @NotNull TerrainGrid getMapTerrain() {
        return this.mapTerrain;
    }

    /**
     * @return the grid of the tiles over the world plane, the map's topology
     */
    public @NotNull GridTopology getTileGrid() {
        return this.mapTerrain.getTileGrid();
    }

    /**
     * @return the grid of the walk cells over the world plane
     */
    public @NotNull GridTopology getWalkGrid() {
        return this.mapTerrain.getWalkGrid();
    }

    /**
     * @return the game's layer over the tiles that is {@code 1} where a tile takes buildings, sealed: it changes through {@link #setBuildable}
     */
    public @NotNull TerrainLayer getBuildability() {
        return this.buildability.layer;
    }

    /**
     * @return the game's layer over the walk cells that holds their elevations, sealed: it changes through {@link #setElevation}
     */
    public @NotNull TerrainLayer getElevations() {
        return this.elevations.layer;
    }

    /**
     * @return the movement layers the terrain has passability for, in the order of the map's terrain
     */
    public @NotNull List<@NotNull MovementLayer> getMovementLayers() {
        return this.movementLayers;
    }

    /**
     * @return the number of changes and restores since the game was created; a system that derives data from the terrain recomputes it when
     *         the count differs from the one it saw
     */
    public int getChangeCount() {
        return this.changeCount;
    }


    /**
     * Finds the game's passability of a movement layer.
     *
     * @param layer the movement layer
     * @return the layer over the walk cells that is {@code 1} where the units of the movement layer pass, sealed: it changes through
     *         {@link #setPassable}; or {@code null} if the terrain has no passability for the movement layer and its units pass nowhere
     */
    public @Nullable TerrainLayer findPassability(@NotNull MovementLayer layer) {
        int index = this.movementLayers.indexOf(layer);

        return index >= 0 ? this.passabilities[index].layer : null;
    }

    /**
     * Checks whether the units of a movement layer pass a walk cell.
     *
     * @param layer  the movement layer
     * @param column the column of the walk cell
     * @param row    the row of the walk cell
     * @return {@code true} if the walk cell is passable for the layer, {@code false} otherwise
     */
    public boolean isPassable(@NotNull MovementLayer layer, int column, int row) {
        TerrainLayer passability = this.findPassability(layer);

        return passability != null && passability.isSet(column, row);
    }

    /**
     * Checks whether a tile takes buildings.
     *
     * @param column the column of the tile
     * @param row    the row of the tile
     * @return {@code true} if the tile is buildable, {@code false} otherwise
     */
    public boolean isBuildable(int column, int row) {
        return this.buildability.layer.isSet(column, row);
    }

    /**
     * Reads the elevation of a walk cell.
     *
     * @param column the column of the walk cell
     * @param row    the row of the walk cell
     * @return the elevation level, {@code 0} for the lowest ground
     */
    public int getElevation(int column, int row) {
        return this.elevations.layer.get(column, row);
    }

    /**
     * Sets whether the units of a movement layer pass a walk cell.
     *
     * @param layer    the movement layer, one the map's terrain has passability for
     * @param column   the column of the walk cell
     * @param row      the row of the walk cell
     * @param passable whether the walk cell is passable for the layer
     * @throws IllegalArgumentException  if the terrain has no passability for the movement layer
     * @throws IndexOutOfBoundsException if the walk cell is outside the map
     */
    public void setPassable(@NotNull MovementLayer layer, int column, int row, boolean passable) {
        int index = this.movementLayers.indexOf(layer);

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("The terrain has no passability of the movement layer {0}.", layer);
        }

        this.set(this.passabilities[index], column, row, passable ? 1 : 0);
    }

    /**
     * Sets whether a tile takes buildings.
     *
     * @param column    the column of the tile
     * @param row       the row of the tile
     * @param buildable whether the tile is buildable
     * @throws IndexOutOfBoundsException if the tile is outside the map
     */
    public void setBuildable(int column, int row, boolean buildable) {
        this.set(this.buildability, column, row, buildable ? 1 : 0);
    }

    /**
     * Sets the elevation of a walk cell.
     *
     * @param column    the column of the walk cell
     * @param row       the row of the walk cell
     * @param elevation the elevation level, {@code 0} up to {@value TerrainLayer#MAXIMUM_VALUE}
     * @throws IndexOutOfBoundsException if the walk cell is outside the map
     * @throws IllegalArgumentException  if the elevation is outside its range
     */
    public void setElevation(int column, int row, int elevation) {
        this.set(this.elevations, column, row, elevation);
    }

    /**
     * Mixes this part of the simulation state into the hash: for the buildability, the elevations and each passability in the order of the
     * movement layers, the number of changed cells, then each changed cell and its value in the order the cells first changed.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        this.buildability.contributeStateHash(hash);
        this.elevations.contributeStateHash(hash);

        for (LayerChanges passability : this.passabilities) {
            passability.contributeStateHash(hash);
        }
    }

    /**
     * Writes this part of the simulation state: the changed cells of every layer with their values, in the order of the state hash.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.buildability.writeSnapshot(writer);
        this.elevations.writeSnapshot(writer);

        for (LayerChanges passability : this.passabilities) {
            passability.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: every layer is put back to the map's values, then the
     * snapshot's changed cells are set. The change count grows by one.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds a cell outside a layer or a value outside its range
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.buildability.readSnapshot(reader);
        this.elevations.readSnapshot(reader);

        for (LayerChanges passability : this.passabilities) {
            passability.readSnapshot(reader);
        }

        this.changeCount++;
    }

    private void set(@NotNull LayerChanges changes, int column, int row, int value) {
        changes.set(changes.layer.findCell(column, row, value), value);

        this.changeCount++;
    }
}
