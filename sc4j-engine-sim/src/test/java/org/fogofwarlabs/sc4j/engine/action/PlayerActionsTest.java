package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.engine.command.SurrenderCommandType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests the player actions of an engine-only skirmish game: an action with another player's unit is refused, the offers list what a unit's type
 * makes, training and cancelling go through the production rules, construction checks the type and the site, a surrender decides a defeat once, a
 * preview only checks, a group order resolves and judges each unit on its own, and the trusted path refuses a command.
 */
final class PlayerActionsTest {
    private static final int GOLD = 1000;
    private static final int SITE_DISTANCE = 160;
    private static final int COMMAND_ID = 0;

    private final @NotNull SkirmishScenario scenario;

    PlayerActionsTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void actions_with_another_players_unit_are_refused_and_change_nothing() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player raiders = game.getPlayer(1);
        ActionRequest request = actions.getRequest(raiders);
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());
        Unit keeper = this.findUnit(game, game.getPlayer(0), this.scenario.getKeeper());
        OrderTarget target = OrderTarget.ofPoint(0, 0);

        game.getSystem(EconomySystem.KEY).setAmount(raiders, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.train(request, keep, this.scenario.getKeeper()));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.build(request, keeper, this.scenario.getLodge(), 0, 0));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.issueOrder(request, keeper, this.scenario.getMove(), target, false));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.assignOrder(request, keeper, this.scenario.getMove(), target));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.cancel(request, keep, 0));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.setRallyPoint(request, keep, 0, 0));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.checkTraining(request, keep, this.scenario.getKeeper()));
        Assertions.assertEquals(0, game.getSystem(ProductionSystem.KEY).getQueueLength(keep));
        Assertions.assertNotSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).getOrderType(keeper));
        Assertions.assertEquals(GOLD, game.getSystem(EconomySystem.KEY).getAmount(raiders, this.scenario.getGold()));
    }

    @Test
    void offers_list_what_the_type_of_a_unit_makes() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());
        Unit keeper = this.findUnit(game, game.getPlayer(0), this.scenario.getKeeper());

        Assertions.assertEquals(List.of(this.scenario.getKeeper()), actions.getTrainingOffers(keep));
        Assertions.assertEquals(List.of(), actions.getConstructionOffers(keep));
        Assertions.assertEquals(List.of(this.scenario.getKeep(), this.scenario.getGranary(), this.scenario.getBarracks()),
                                actions.getConstructionOffers(keeper));
        Assertions.assertEquals(List.of(), actions.getTrainingOffers(keeper));
        Assertions.assertEquals(List.of(), actions.getResearchOffers(keeper));
        Assertions.assertEquals(List.of(), actions.getUpgradeOffers(keep));
    }

    @Test
    void training_and_cancelling_go_through_the_production_rules() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest request = actions.getRequest(wardens);
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), 0);

        Assertions.assertSame(this.scenario.getGold(), actions.checkTraining(request, keep, this.scenario.getKeeper()).getResourceKind());
        Assertions.assertSame(this.scenario.getGold(), actions.train(request, keep, this.scenario.getKeeper()).getResourceKind());

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.train(request, keep, this.scenario.getKeeper()));
        Assertions.assertEquals(1, game.getSystem(ProductionSystem.KEY).getQueueLength(keep));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancel(request, keep, 0));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancel(request, keep, 0));
        Assertions.assertEquals(GOLD, game.getSystem(EconomySystem.KEY).getAmount(wardens, this.scenario.getGold()));
    }

    @Test
    void construction_checks_the_type_and_the_site() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest request = actions.getRequest(wardens);
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());
        Unit keeper = this.findUnit(game, wardens, this.scenario.getKeeper());
        UnitType hall = this.scenario.getKeep();
        Integer free = null;

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.build(request, keeper, this.scenario.getKeeper(), 0, 0), "no structure");
        Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT, actions.checkConstruction(request, keep, hall).getReason(), "no builder");
        Assertions.assertSame(PlacementVerdict.BLOCKED,
                              actions.checkConstruction(request, keeper, hall, keep.getPositionX(), keep.getPositionY()).getPlacement());

        for (int offset : List.of(SITE_DISTANCE, -SITE_DISTANCE)) {
            if (free == null && actions.checkConstruction(request, keeper, hall, keep.getPositionX() + offset, keep.getPositionY()).isAllowed()) {
                free = offset;
            }
        }

        Assertions.assertNotNull(free);
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.build(request, keeper, hall, keep.getPositionX() + free, keep.getPositionY()));
        Assertions.assertSame(hall, game.getSystem(ConstructionSystem.KEY).getConstructionType(keeper));
    }

    @Test
    void a_surrender_decides_a_defeat_once() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player raiders = game.getPlayer(1);
        ActionRequest request = actions.getRequest(raiders);

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.surrender(request.getPreview()));
        Assertions.assertSame(PlayerOutcome.PLAYING, game.getOutcome().getOutcome(raiders));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.surrender(request));
        Assertions.assertSame(PlayerOutcome.DEFEAT, game.getOutcome().getOutcome(raiders));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.surrender(request));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.surrender(request.getPreview()));
    }

    @Test
    void a_preview_is_checked_and_changes_nothing() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest preview = actions.getRequest(wardens).getPreview();
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());
        Unit keeper = this.findUnit(game, wardens, this.scenario.getKeeper());
        OrderTarget target = OrderTarget.ofPoint(0, 0);

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.train(preview, keep, this.scenario.getKeeper()));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.issueOrder(preview, keeper, this.scenario.getMove(), target, false));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.assignOrder(preview, keeper, this.scenario.getMove(), target));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.setRallyPoint(preview, keep, 0, 0));
        Assertions.assertEquals(0, game.getSystem(ProductionSystem.KEY).getQueueLength(keep));
        Assertions.assertNotSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).getOrderType(keeper));
        Assertions.assertEquals(GOLD, game.getSystem(EconomySystem.KEY).getAmount(wardens, this.scenario.getGold()));
    }

    @Test
    void a_group_order_resolves_and_judges_each_unit_on_its_own() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = actions.getRequest(game.getPlayer(0));
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());
        Unit keeper = this.findUnit(game, game.getPlayer(0), this.scenario.getKeeper());
        Unit lodge = this.findUnit(game, game.getPlayer(1), this.scenario.getLodge());
        OrderTarget target = OrderTarget.ofPoint(0, 0);
        GroupVerdicts verdicts = new GroupVerdicts();

        ActionVerdict verdict = actions.issueGroupOrder(request, List.of(keep, keeper, lodge), this.scenario.getMove(), target, false,
                                                        (unit, orderType, aim) -> unit == keep ? null : orderType, verdicts);

        Assertions.assertSame(ActionVerdict.ALLOWED, verdict);
        Assertions.assertEquals(3, verdicts.getCount());
        Assertions.assertEquals(1, verdicts.getAllowedCount());
        Assertions.assertSame(keep, verdicts.getUnit(0));
        Assertions.assertNull(verdicts.findOrderType(0));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, verdicts.getVerdict(0));
        Assertions.assertSame(this.scenario.getMove(), verdicts.findOrderType(1));
        Assertions.assertSame(ActionVerdict.ALLOWED, verdicts.getVerdict(1));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, verdicts.getVerdict(2));
        Assertions.assertSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).getOrderType(keeper));

        OrderType move = this.scenario.getMove();

        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.issueGroupOrder(request, List.of(lodge), move, target, false, verdicts));
        Assertions.assertEquals(1, verdicts.getCount());
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.issueGroupOrder(request, List.of(), move, target, false, verdicts));
        Assertions.assertEquals(0, verdicts.getCount());
    }

    @Test
    void the_trusted_path_gives_an_order_without_command_only() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        Unit keeper = this.findUnit(game, wardens, this.scenario.getKeeper());
        ActionRequest command = ActionRequest.ofCommand(wardens, new SurrenderCommandType(COMMAND_ID));
        OrderTarget target = OrderTarget.ofPoint(0, 0);

        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.assignOrder(command, keeper, this.scenario.getMove(), target));
        Assertions.assertNotSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).getOrderType(keeper));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.assignOrder(actions.getRequest(wardens), keeper, this.scenario.getMove(), target));
        Assertions.assertSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).getOrderType(keeper));
    }

    @Test
    void the_request_of_a_player_is_kept_per_player_of_the_game() throws IOException {
        Game game = this.createGame();
        Game other = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = actions.getRequest(game.getPlayer(1));

        Assertions.assertSame(request, actions.getRequest(game.getPlayer(1)));
        Assertions.assertSame(game.getPlayer(1), request.getPlayer());
        Assertions.assertNull(request.findCommand());
        Assertions.assertFalse(request.isPreview());
        Assertions.assertThrows(IllegalArgumentException.class, () -> actions.getRequest(other.getPlayer(1)));
    }

    private @NotNull Game createGame() throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapModel map = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .build();

        return Game.create(this.scenario.createDefinition(map).build(), setup);
    }

    private @NotNull Unit findUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == owner && unit.getType() == type) {
                return unit;
            }
        }

        return Assertions.fail("No " + type + " of " + owner);
    }
}
