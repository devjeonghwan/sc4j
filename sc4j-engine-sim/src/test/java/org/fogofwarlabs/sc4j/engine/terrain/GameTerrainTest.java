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

/**
 * Tests the terrain of a running game: the map's terrain is sealed, a game changes its own copy, which the state hash covers and a state snapshot
 * restores, and another game of the same map keeps the map's terrain.
 */
final class GameTerrainTest {
    private static final @NotNull MovementLayer NAVAL = new MovementLayer(ContentId.of("test", "naval"));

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

    private @NotNull Game @NotNull [] createGames(int count) throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapModel map = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameDefinition definition = this.scenario.createDefinition(map).build();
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
