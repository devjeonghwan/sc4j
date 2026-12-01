package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.terrain.ArrayTerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the engine default computer player on the skirmish content in an engine-only game: from a town hall and four workers it gathers,
 * trains workers, builds a supply and a production building away from its gold, trains fighting units of the requirement graph and sends them
 * off as an attack wave at the enemy's town hall; the larger next wave is part of the state hash.
 */
final class StandardComputerControllerTest {
    private static final int MAP_TILES = 40;
    private static final int FRAME_LIMIT = 9000;

    private final @NotNull SkirmishScenario scenario;

    StandardComputerControllerTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void computer_players_build_an_economy_and_send_an_attack_wave() {
        ArrayTerrainGrid terrain = new ArrayTerrainGrid(SkirmishScenario.TILE_SIZE, SkirmishScenario.WALK_CELL_SIZE, MAP_TILES, MAP_TILES);

        for (int tileY = 0; tileY < MAP_TILES; tileY++) {
            for (int tileX = 0; tileX < MAP_TILES; tileX++) {
                terrain.setBuildable(tileX, tileY, true);
            }
        }

        for (int walkY = 0; walkY < terrain.getWalkHeight(); walkY++) {
            for (int walkX = 0; walkX < terrain.getWalkWidth(); walkX++) {
                terrain.setWalkable(walkX, walkY, true);
            }
        }

        GameSetup setup = new GameSetup.Builder(new MapReference("open field", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.NEUTRAL, 1, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.HUMAN, 2, 2, this.scenario.getRaiders()))
                .build();
        Game game = Game.create(this.scenario.createDefinition(terrain, List.of()).build(), setup);
        Simulation simulation = new Simulation(game);
        StandardProductionSystem production = (StandardProductionSystem) game.getSystem(ProductionSystem.KEY);
        Player player = game.getPlayer(0);

        this.scenario.prepare(game);

        Unit hall = SkirmishScenario.spawnUnit(game, player, this.scenario.getKeep(), 300, 300);
        Unit mine = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.scenario.getGoldMine(), 300, 140);

        Assertions.assertNotNull(hall);
        Assertions.assertNotNull(mine);

        game.getSystem(HarvestSystem.KEY).setResources(mine, this.scenario.getGold(), 5000);
        Assertions.assertNotNull(SkirmishScenario.spawnUnit(game, game.getPlayer(2), this.scenario.getLodge(), 1000, 1000));

        for (int count = 0; count < 4; count++) {
            Assertions.assertNotNull(SkirmishScenario.spawnUnit(game, player, this.scenario.getKeeper(), 300, 300));
        }

        StandardComputerController controller = (StandardComputerController) game.getSystem(ComputerPlayerSystem.KEY).getController(player);

        Assertions.assertNotNull(controller);

        MutablePoint site = new MutablePoint();

        Assertions.assertTrue(controller.findBuildSite(this.scenario.getKeep(), hall, site));
        Assertions.assertTrue(site.getY() > hall.getPositionY());

        int firstWave = controller.getWaveSize();
        StateHash firstWaveHash = new StateHash();

        controller.contributeStateHash(firstWaveHash);

        for (int tick = 0; tick < FRAME_LIMIT && controller.getWaveSize() == firstWave; tick++) {
            simulation.tick();
        }

        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);
        StateHash nextWaveHash = new StateHash();

        controller.contributeStateHash(nextWaveHash);

        Assertions.assertTrue(controller.getWaveSize() > firstWave);
        Assertions.assertNotEquals(firstWaveHash.getValue(), nextWaveHash.getValue());
        Assertions.assertTrue(game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.scenario.getKeeper()) > 4);
        Assertions.assertTrue(this.countWithTag(game, player, table, UnitTag.STRUCTURE) >= 3);
    }

    private int countWithTag(@NotNull Game game, @NotNull Player player, @NotNull TypeTable<UnitType> table, @NotNull UnitTag tag) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        int count = 0;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            UnitType type = unit.getType();

            if (unit.getOwner() == player && type != null && table.has(UnitProperties.TAGS, type, tag)) {
                count++;
            }
        }

        return count;
    }
}
