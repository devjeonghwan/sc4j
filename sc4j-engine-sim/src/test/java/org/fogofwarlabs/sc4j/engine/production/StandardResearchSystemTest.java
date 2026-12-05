package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine default research system: research and upgrade levels finish after their time and cost, one research runs at a time, a
 * researched tech is refused by the action's own condition, a cancelled research refunds the share of its cost, and a producer that leaves the
 * game loses its research.
 */
final class StandardResearchSystemTest {
    private static final int FULL_REFUND_PERCENT = 100;
    private static final int HALF_REFUND_PERCENT = 50;
    private static final int PERCENT = 100;

    private final @NotNull ResearchScenario scenario;

    StandardResearchSystemTest() {
        this.scenario = new ResearchScenario();
    }

    @Test
    void research_and_upgrades_finish_after_their_time() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);
        TechType tech = this.scenario.getShieldWall();
        UpgradeType upgrade = this.scenario.getPlating();

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(),
                                                    ResearchScenario.TECH_COST + ResearchScenario.UPGRADE_BASE_COST +
                                                    ResearchScenario.UPGRADE_BASE_COST + ResearchScenario.UPGRADE_COST_FACTOR);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(producer, tech));
        Assertions.assertSame(ActionVerdict.BUSY, research.startUpgrade(producer, upgrade));
        Assertions.assertTrue(research.isResearching(producer));
        Assertions.assertSame(tech, research.getResearchedTech(producer));
        Assertions.assertEquals(ResearchScenario.TECH_TIME, research.getResearchTotalTime(producer));

        this.scenario.runTicks(game, ResearchScenario.TECH_TIME);

        Assertions.assertTrue(game.getContent().getPlayerTable(TechType.KIND).get(PlayerProperties.TECH_RESEARCHED, player, tech));
        Assertions.assertSame(StandardRequirementResult.ALREADY_RESEARCHED, research.startResearch(producer, tech).getRequirement());
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));
        Assertions.assertSame(upgrade, research.getResearchedUpgrade(producer));

        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.scenario.getOre()));

        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME + ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(2, game.getContent().getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertFalse(research.isResearching(producer));
        Assertions.assertEquals(0, research.getResearchTotalTime(producer));
    }

    @Test
    void a_cancelled_research_refunds_the_share_of_its_cost() {
        Game game = this.scenario.createGame(HALF_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ResearchScenario.TECH_COST);

        Assertions.assertFalse(research.cancelResearch(producer));
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(producer, this.scenario.getShieldWall()));

        this.scenario.runTicks(game, 1);

        Assertions.assertTrue(research.cancelResearch(producer));
        Assertions.assertFalse(research.isResearching(producer));
        Assertions.assertEquals(ResearchScenario.TECH_COST * HALF_REFUND_PERCENT / PERCENT,
                                game.getSystem(EconomySystem.KEY).getAmount(player, this.scenario.getOre()));

        this.scenario.runTicks(game, ResearchScenario.TECH_TIME);

        Assertions.assertFalse(game.getContent().getPlayerTable(TechType.KIND)
                                   .get(PlayerProperties.TECH_RESEARCHED, player, this.scenario.getShieldWall()));
    }

    @Test
    void a_producer_without_ore_or_leaving_the_game_researches_nothing() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);

        Assertions.assertSame(this.scenario.getOre(), research.checkResearch(producer, this.scenario.getShieldWall()).getResourceKind());

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ResearchScenario.TECH_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(producer, this.scenario.getShieldWall()));

        game.getUnitLifecycle().remove(producer, RemovalCause.DEATH);
        this.scenario.runTicks(game, ResearchScenario.TECH_TIME);

        Assertions.assertFalse(game.getContent().getPlayerTable(TechType.KIND)
                                   .get(PlayerProperties.TECH_RESEARCHED, player, this.scenario.getShieldWall()));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.scenario.getOre()), "the spent cost is lost");
    }
}
