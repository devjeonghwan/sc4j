package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Tests the engine default game view on the skirmish map: players with their factions and colours, units by object with their read-only state,
 * unit search by point and rectangle, visibility and resources of the local player, the units of a game with only the default systems, which
 * show none of the facets of the missing systems, the facets a game adds or replaces, and dying units apart from the units and the unit search.
 */
final class StandardGameViewTest {
    private static final int SCOUT_X = 400;
    private static final int SCOUT_Y = 144;
    private static final int MAP_SIZE = 48 * 32;
    private static final int TICKS = 8;
    private static final int MAP_TILES = 16;
    private static final int RALLY_X = 7;
    private static final int RALLY_Y = 9;
    private static final int DYING_TIME = 4;

    /**
     * Reads the mark a test game gives each unit.
     */
    private interface MarkView extends UnitFacet {
        /**
         * @return the unit's mark
         */
        int getMark();
    }

    /**
     * Gives a unit its pool index as its mark.
     */
    private static final class IndexMark implements MarkView {
        private final @NotNull Unit unit;

        private IndexMark(@NotNull Unit unit) {
            this.unit = unit;
        }

        @Override
        public boolean isPresent() {
            return true;
        }

        @Override
        public int getMark() {
            return this.unit.getIndex();
        }
    }

    /**
     * Holds one rally point for every unit.
     */
    private static final class FixedRallyPoint implements RallyPointView {
        @Override
        public boolean isPresent() {
            return true;
        }

        @Override
        public int getX() {
            return RALLY_X;
        }

        @Override
        public int getY() {
            return RALLY_Y;
        }
    }

    private static @NotNull Game createDefaultGame(@NotNull UnitType post) {
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, 1)
                                                                     .setMaps(reference -> SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));

        builder.getContent().register(post, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 10).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }

    @Test
    void view_shows_players_units_visibility_and_resources_of_the_game() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        SkirmishScenario scenario = skirmish.getScenario();

        skirmish.runTicks(TICKS);

        Player local = view.getLocalPlayer();

        Assertions.assertNotNull(local);
        Assertions.assertEquals(SkirmishSessionScenario.LOCAL_SLOT, local.getIndex());
        Assertions.assertEquals(TICKS, view.getGameTime());
        Assertions.assertEquals(MAP_SIZE, view.getMapWidth());
        Assertions.assertEquals(MAP_SIZE, view.getMapHeight());
        Assertions.assertSame(scenario.getWardens(), view.getPlayerView(local).getFaction());
        Assertions.assertNull(view.getPlayerView(view.getPlayers().get(2)).getFaction());
        Assertions.assertEquals(SkirmishSessionScenario.TEAM_COLORS.get(SkirmishSessionScenario.LOCAL_SLOT), view.getPlayerView(local).getColor());
        Assertions.assertEquals(SkirmishScenario.START_GOLD, view.getResourceAmount(local, scenario.getGold()));

        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(scout);

        UnitView scoutView = view.getUnitView(scout);
        CombatView scoutCombat = scoutView.find(UnitFacets.COMBAT);

        Assertions.assertSame(scoutView, view.getUnitView(scout), "one view per unit");
        Assertions.assertSame(local, scoutView.getOwner());
        Assertions.assertTrue(scoutView.isPlaced());
        Assertions.assertTrue(scoutView.getLeft() <= SCOUT_X && scoutView.getRight() >= SCOUT_X);
        Assertions.assertNotNull(scoutCombat);
        Assertions.assertTrue(scoutCombat.getHitPoints() > 0);
        Assertions.assertEquals(scoutCombat.getHitPoints(), scoutCombat.getMaximumHitPoints());
        Assertions.assertTrue(view.getUnits().contains(scout));
        Assertions.assertTrue(view.isVisible(local, SCOUT_X, SCOUT_Y));
        Assertions.assertTrue(view.isUnitVisible(local, scout));
        Assertions.assertFalse(view.isExplored(local, MAP_SIZE - 1, MAP_SIZE - 1));

        List<Unit> all = new ArrayList<>();
        List<Unit> near = new ArrayList<>();

        view.findUnits(0, 0, MAP_SIZE - 1, MAP_SIZE - 1, all);
        view.findUnits(SCOUT_X, SCOUT_Y, SCOUT_X, SCOUT_Y, near);

        Assertions.assertEquals(Set.copyOf(view.getUnits()), Set.copyOf(all), "every unit is placed on the map");
        Assertions.assertEquals(view.getUnits().size(), all.size(), "every unit is found once");
        Assertions.assertEquals(List.of(scout), near);
        Assertions.assertNull(view.findUnitAt(MAP_SIZE / 2, MAP_SIZE / 2));
    }

    @Test
    void view_shows_units_of_a_game_with_only_the_default_systems() {
        UnitType post = new UnitType(ContentId.of("test", "post"));
        Game game = createDefaultGame(post);
        Player local = game.getPlayer(0);
        Unit unit = SkirmishScenario.spawnUnit(game, local, post, SCOUT_X, SCOUT_Y);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(local).setResourceKinds(List.of()).setTeamColors(List.of(0)).build();

        Assertions.assertNotNull(unit);

        UnitView unitView = view.getUnitView(unit);

        Assertions.assertTrue(view.isUnitVisible(local, unit));
        Assertions.assertNull(unitView.find(UnitFacets.PRODUCTION), "a game without production has no queue");
        Assertions.assertNull(unitView.find(UnitFacets.COMBAT), "a game without combat has no combat state");
        Assertions.assertNull(unitView.find(UnitFacets.CONSTRUCTION), "a spawned unit is complete");
        Assertions.assertNull(unitView.find(UnitFacets.RALLY_POINT));
        Assertions.assertNull(unitView.getOrderType());
    }

    @Test
    void set_facet_should_add_a_game_facet_and_replace_an_engine_facet() {
        UnitType post = new UnitType(ContentId.of("test", "post"));
        Game game = createDefaultGame(post);
        Player local = game.getPlayer(0);
        Unit unit = SkirmishScenario.spawnUnit(game, local, post, SCOUT_X, SCOUT_Y);
        ViewFacet<MarkView> mark = ViewFacet.of("mark", MarkView.class);
        ViewFacet<MarkView> missing = ViewFacet.of("missing", MarkView.class);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(local)
                                                         .setFacet(mark, (facetGame, facetUnit) -> new IndexMark(facetUnit))
                                                         .setFacet(missing, (facetGame, facetUnit) -> null)
                                                         .setFacet(UnitFacets.RALLY_POINT, (facetGame, facetUnit) -> new FixedRallyPoint())
                                                         .build();

        Assertions.assertNotNull(unit);

        UnitView unitView = view.getUnitView(unit);
        MarkView unitMark = unitView.find(mark);
        RallyPointView rallyPoint = unitView.find(UnitFacets.RALLY_POINT);

        Assertions.assertNotNull(unitMark);
        Assertions.assertEquals(unit.getIndex(), unitMark.getMark());
        Assertions.assertSame(unitMark, unitView.find(mark), "a facet is created once per unit");
        Assertions.assertNull(unitView.find(missing), "a factory without facet gives none");
        Assertions.assertNotNull(rallyPoint, "the game's factory replaces the engine's");
        Assertions.assertEquals(RALLY_X, rallyPoint.getX());
        Assertions.assertEquals(RALLY_Y, rallyPoint.getY());
    }

    @Test
    void get_dying_units_should_list_a_dying_unit_that_the_units_and_the_unit_search_leave_out() {
        UnitType post = new UnitType(ContentId.of("test", "post"));
        Game game = createDefaultGame(post);
        Player local = game.getPlayer(0);
        Unit unit = SkirmishScenario.spawnUnit(game, local, post, SCOUT_X, SCOUT_Y);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(local).build();
        List<Unit> found = new ArrayList<>();

        Assertions.assertNotNull(unit);
        Assertions.assertEquals(List.of(unit), view.getUnits());
        Assertions.assertEquals(List.of(), view.getDyingUnits());

        game.getUnitLifecycle().remove(unit, RemovalCause.DEATH, DYING_TIME);
        view.findUnits(SCOUT_X, SCOUT_Y, SCOUT_X, SCOUT_Y, found);

        UnitView unitView = view.getUnitView(unit);

        Assertions.assertEquals(List.of(), view.getUnits());
        Assertions.assertEquals(List.of(unit), view.getDyingUnits());
        Assertions.assertEquals(List.of(), found, "the unit search never finds a dying unit");
        Assertions.assertNull(view.findUnitAt(SCOUT_X, SCOUT_Y));
        Assertions.assertSame(local, unitView.getOwner(), "a dying unit keeps its owner");
        Assertions.assertSame(post, unitView.getType());
        Assertions.assertEquals(SCOUT_X, unitView.getX());
        Assertions.assertTrue(view.isUnitVisible(local, unit));

        game.getUnitLifecycle().release(unit);

        Assertions.assertEquals(List.of(), view.getDyingUnits());
    }
}
