package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine default visibility system in an engine-only game: units reveal their sight to their owner, explored tiles stay explored, and a
 * cloaked unit is hidden from the other players.
 */
final class StandardVisibilitySystemTest {
    private static final int MAP_SIZE = 32;
    private static final int TILE_SIZE = 32;
    private static final int MAXIMUM_SIGHT_RANGE = 12;
    private static final int SCOUT_SIGHT_RANGE = 4;
    private static final int UNIT_LIMIT = 4;

    private static final @NotNull UnitType SCOUT = new UnitType(ContentId.of("test", "scout"));

    @Test
    void units_reveal_their_sight_to_their_owner() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, 0, 160, 160);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player owner = game.getPlayer(0);
        Player other = game.getPlayer(1);

        simulation.tick();

        Assertions.assertEquals(SCOUT_SIGHT_RANGE * TILE_SIZE, visibility.getSightRange(unit));
        Assertions.assertTrue(visibility.isVisible(owner, 160, 160));
        Assertions.assertTrue(visibility.isVisible(owner, 160 + (SCOUT_SIGHT_RANGE - 1) * TILE_SIZE, 160));
        Assertions.assertFalse(visibility.isVisible(owner, 160 + (SCOUT_SIGHT_RANGE + 1) * TILE_SIZE, 160));
        Assertions.assertFalse(visibility.isVisible(other, 160, 160));
        Assertions.assertTrue(visibility.isUnitVisible(owner, unit));

        unit.setPosition(800, 800);
        simulation.tick();

        Assertions.assertFalse(visibility.isVisible(owner, 160, 160));
        Assertions.assertTrue(visibility.isExplored(owner, 160, 160));
        Assertions.assertFalse(visibility.isExplored(other, 160, 160));
        Assertions.assertTrue(visibility.isVisible(owner, 800, 800));
    }

    @Test
    void cloaked_units_are_detected_by_their_owner_only() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, 0, 160, 160);
        Unit observer = createUnit(game, 1, 192, 160);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);

        simulation.tick();

        Assertions.assertTrue(visibility.isUnitVisible(game.getPlayer(1), unit));

        visibility.setCloaked(unit, true);

        Assertions.assertFalse(visibility.isUnitVisible(game.getPlayer(1), unit));
        Assertions.assertTrue(visibility.isUnitVisible(game.getPlayer(0), unit));
        Assertions.assertTrue(visibility.isUnitVisible(game.getPlayer(0), observer));
    }

    private static @NotNull Unit createUnit(@NotNull Game game, int playerIndex, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(playerIndex), SCOUT, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    private static @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem(MAP_SIZE, MAP_SIZE, TILE_SIZE, MAXIMUM_SIGHT_RANGE))
                .addTickPhase(VisibilitySystem.KEY, visibility -> (StandardVisibilitySystem) visibility);

        builder.getContent().register(SCOUT, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.SIGHT_RANGE, SCOUT_SIGHT_RANGE).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }
}
