package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the terrain of a running game: the map's terrain is sealed, a game changes its own copy (engine and game layers, single cells and bulk),
 * which the state hash covers, a state snapshot restores and the listeners hear, another game of the same map keeps the map's terrain, and heavy
 * changes under rollback give the hashes of a straight run.
 */
final class GameTerrainTest {
    private static final @NotNull MovementLayer NAVAL = new MovementLayer(ContentId.of("test", "naval"));
    private static final @NotNull TerrainLayerKey CREEP = new TerrainLayerKey("test.creep", TerrainLayerKey.Grid.TILES, 1);
    private static final int CREEP_TILE = 41;
    private static final int STEP_COUNT = 60;
    private static final int SNAPSHOT_INTERVAL = 7;
    private static final int MISPREDICTED_STEPS = 4;

    private final @NotNull SkirmishScenario scenario;

    GameTerrainTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void a_built_map_seals_its_terrain() throws IOException {
        Game game = this.createGames(1)[0];
        TerrainGrid mapTerrain = game.getMap().getTerrain();

        Assertions.assertTrue(mapTerrain.isSealed());
        Assertions.assertThrows(IllegalStateException.class, () -> mapTerrain.setBuildable(0, 0, true));
        Assertions.assertThrows(IllegalStateException.class, () -> mapTerrain.getBuildability().set(0, 0, 1));
        Assertions.assertThrows(IllegalStateException.class, () -> game.getTerrain().getBuildability().set(0, 0, 1));
    }

    @Test
    void a_game_changes_its_own_terrain_only() throws IOException {
        Game[] games = this.createGames(2);
        GameTerrain terrain = games[0].getTerrain();
        boolean buildable = terrain.isBuildable(1, 1);
        boolean passable = terrain.isPassable(MovementLayer.GROUND, 2, 2);
        long hash = games[0].computeStateHash();
        int changeCount = terrain.getChangeCount();

        terrain.setBuildable(1, 1, !buildable);
        terrain.setPassable(MovementLayer.GROUND, 2, 2, !passable);

        Assertions.assertEquals(!buildable, terrain.isBuildable(1, 1));
        Assertions.assertEquals(!passable, terrain.isPassable(MovementLayer.GROUND, 2, 2));
        Assertions.assertEquals(buildable, games[0].getMap().getTerrain().isBuildable(1, 1), "the map keeps its terrain");
        Assertions.assertEquals(buildable, games[1].getTerrain().isBuildable(1, 1), "another game of the map keeps the map's terrain");
        Assertions.assertNotEquals(hash, games[0].computeStateHash());
        Assertions.assertEquals(changeCount + 2, terrain.getChangeCount());
        Assertions.assertThrows(IllegalArgumentException.class, () -> terrain.setPassable(NAVAL, 0, 0, true));
    }

    @Test
    void a_snapshot_restores_the_changed_cells() throws IOException {
        Game game = this.createGames(1)[0];
        GameTerrain terrain = game.getTerrain();
        boolean buildable = terrain.isBuildable(1, 1);

        terrain.setElevation(3, 3, 2);

        StateSnapshot snapshot = StateSnapshot.capture(game);
        int changeCount = terrain.getChangeCount();

        terrain.setElevation(3, 3, 0);
        terrain.setBuildable(1, 1, !buildable);
        snapshot.restore(game);

        Assertions.assertEquals(2, terrain.getElevation(3, 3));
        Assertions.assertEquals(buildable, terrain.isBuildable(1, 1));
        Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());
        Assertions.assertTrue(terrain.getChangeCount() > changeCount, "a restore counts as a change for the caches");
    }

    @Test
    void a_game_layer_and_the_tiles_change_in_bulk_and_are_heard() throws IOException {
        Game game = this.createGames(1)[0];
        GameTerrain terrain = game.getTerrain();
        List<String> changes = new ArrayList<>();
        long hash = game.computeStateHash();

        terrain.addListener((key, firstColumn, firstRow, lastColumn, lastRow) -> changes.add(key + " " + firstColumn + "," + firstRow + "-" +
                                                                                             lastColumn + "," + lastRow));

        StateSnapshot snapshot = StateSnapshot.capture(game);

        terrain.fill(CREEP, 1, 2, 3, 2, 1);
        terrain.setCells(TerrainLayerKey.TILE, new int[]{4, 0}, new int[]{1, 3}, 2, CREEP_TILE);

        Assertions.assertEquals(1, terrain.get(CREEP, 3, 3));
        Assertions.assertEquals(0, terrain.get(CREEP, 4, 3));
        Assertions.assertEquals(CREEP_TILE, terrain.get(TerrainLayerKey.TILE, 0, 3));
        Assertions.assertEquals(List.of("test.creep 1,2-3,3", "sc4j.tile 0,1-4,3"), changes);
        Assertions.assertNotEquals(hash, game.computeStateHash());
        Assertions.assertThrows(IllegalArgumentException.class, () -> terrain.fill(CREEP, 0, 0, 1, 1, 2));

        snapshot.restore(game);

        Assertions.assertEquals(0, terrain.get(CREEP, 3, 3));
        Assertions.assertEquals(0, terrain.get(TerrainLayerKey.TILE, 0, 3));
        Assertions.assertEquals(hash, game.computeStateHash());
        Assertions.assertEquals(4, changes.size(), "a restore is heard once per layer it changed");
    }

    @Test
    void heavy_terrain_changes_under_rollback_hash_like_a_straight_run() throws IOException {
        Game[] games = this.createGames(2);
        long[] straightHashes = new long[STEP_COUNT];

        for (int step = 0; step < STEP_COUNT; step++) {
            changeTerrain(games[0].getTerrain(), step, 0);

            straightHashes[step] = games[0].computeStateHash();
        }

        Game game = games[1];
        StateSnapshot snapshot = StateSnapshot.capture(game);
        int snapshotStep = 0;

        for (int step = 0; step < STEP_COUNT; step++) {
            if (step % SNAPSHOT_INTERVAL == 0 && step > 0) {
                for (int mispredicted = 0; mispredicted < MISPREDICTED_STEPS; mispredicted++) {
                    changeTerrain(game.getTerrain(), step + mispredicted, 1);
                    game.computeStateHash();
                }

                snapshot.restore(game);

                for (int replayed = snapshotStep; replayed < step; replayed++) {
                    changeTerrain(game.getTerrain(), replayed, 0);

                    Assertions.assertEquals(straightHashes[replayed], game.computeStateHash(), "replayed step " + replayed);
                }

                snapshot     = StateSnapshot.capture(game);
                snapshotStep = step;
            }

            changeTerrain(game.getTerrain(), step, 0);

            Assertions.assertEquals(straightHashes[step], game.computeStateHash(), "step " + step);
        }
    }

    /**
     * Changes much of the terrain in one step: a band of the tiles, a creep rectangle, single elevations and every buildable tile of a column,
     * shifted by the step and the variant.
     */
    private static void changeTerrain(@NotNull GameTerrain terrain, int step, int variant) {
        int columnCount = terrain.getTileGrid().getColumnCount();
        int rowCount = terrain.getTileGrid().getRowCount();
        int row = (step * 3 + variant) % rowCount;

        terrain.fill(TerrainLayerKey.TILE, 0, row, columnCount, 1, (step * 31 + variant) % TerrainLayerKey.LARGEST_MAXIMUM_VALUE);
        terrain.fill(CREEP, step % columnCount, 0, 1, rowCount, (step + variant) % 2);
        terrain.setElevation(step % terrain.getWalkGrid().getColumnCount(), (step * 7) % terrain.getWalkGrid().getRowCount(), (step + variant) % 3);

        if (step % 5 == 0) {
            terrain.fillLayer(TerrainLayerKey.TILE, variant);
        }
    }

    private @NotNull Game @NotNull [] createGames(int count) throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapModel map = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameDefinition definition = this.scenario.createDefinition(map).addTerrainLayer(CREEP).build();
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .build();
        Game[] games = new Game[count];

        for (int index = 0; index < count; index++) {
            games[index] = Game.create(definition, setup);
        }

        return games;
    }
}
