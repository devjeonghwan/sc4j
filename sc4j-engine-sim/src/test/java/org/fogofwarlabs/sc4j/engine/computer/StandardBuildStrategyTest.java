package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.production.SiteCheckingEvent;
import org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests how {@link StandardBuildStrategy} picks its builders and sites, without requirements: any own unit on the map that constructs the type,
 * the next site after a refused one and the next builder after one without a free site.
 */
final class StandardBuildStrategyTest {
    private static final int MAP_TILES = 40;
    private static final int BASE_POSITION = 300;
    private static final int GOLD = 1000;

    private static final int ENGINEER_EXTENT = 5;
    private static final int ENGINEER_HIT_POINTS = 30;

    /**
     * The refusal of the sites a test refuses.
     */
    private static final @NotNull PlacementVerdict REFUSED = PlacementVerdict.ofRefusal("test:refused");

    private final @NotNull SkirmishScenario scenario;
    private final @NotNull UnitType engineer;

    private @Nullable Unit refusedBuilder;
    private boolean siteRefused;

    private int refusedX;
    private int refusedY;

    StandardBuildStrategyTest() {
        this.scenario = new SkirmishScenario();
        this.engineer = new UnitType(ContentId.of("test", "engineer"));

        this.refusedBuilder = null;
        this.siteRefused    = false;

        this.refusedX = 0;
        this.refusedY = 0;
    }

    @Test
    void a_unit_that_is_no_worker_builds_at_the_next_site_after_the_other_builder_found_none() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        Unit base = this.spawn(game, player, this.scenario.getKeep());
        Unit keeper = this.spawn(game, player, this.scenario.getKeeper());
        Unit engineer = this.spawn(game, player, this.engineer);
        UnitType barracks = this.scenario.getBarracks();
        ComputerContext context = this.createContext(game);
        StandardBuildStrategy strategy = new StandardBuildStrategy();
        MutablePoint firstSite = new MutablePoint();

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getGold(), GOLD);

        Assertions.assertTrue(strategy.findBuildSite(context, barracks, base, engineer, firstSite));

        this.refusedBuilder = keeper;
        this.siteRefused    = true;
        this.refusedX       = firstSite.getX();
        this.refusedY       = firstSite.getY();

        context.refresh();
        strategy.decide(context);

        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);

        Assertions.assertNull(construction.findConstructionType(keeper), "the keeper finds no free site");
        Assertions.assertSame(barracks, construction.findConstructionType(engineer), "any unit that constructs the type builds");
        Assertions.assertFalse(orders.getOrderTargetX(engineer) == firstSite.getX() && orders.getOrderTargetY(engineer) == firstSite.getY(),
                               "the refused site is passed over");
    }

    @Test
    void the_computer_counts_and_orders_no_unit_off_the_map() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        Unit keeper = this.spawn(game, player, this.scenario.getKeeper());
        ComputerContext context = this.createContext(game);

        this.spawn(game, player, this.scenario.getKeep());
        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getGold(), GOLD);
        game.getUnitLifecycle().enterContainer(keeper, null);
        context.refresh();
        new StandardBuildStrategy().decide(context);

        Assertions.assertEquals(0, context.getCount(this.scenario.getKeeper()));
        Assertions.assertNull(game.getSystem(ConstructionSystem.KEY).findConstructionType(keeper));
    }

    private @NotNull Unit spawn(@NotNull Game game, @NotNull Player player, @NotNull UnitType type) {
        Unit unit = SkirmishScenario.spawnUnit(game, player, type, BASE_POSITION, BASE_POSITION);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull ComputerContext createContext(@NotNull Game game) {
        StandardRulesetSettings settings = this.scenario.createSettings().build();

        return new ComputerContext(game, game.getPlayer(0), settings.getComputerSettings());
    }

    private @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));
        TypeDefinition<UnitType> engineerDefinition = new TypeDefinition.Builder<>(UnitType.KIND)
                .set(UnitProperties.COLLISION, CollisionShape.box(ENGINEER_EXTENT))
                .set(UnitProperties.FACTION, this.scenario.getWardens())
                .set(UnitProperties.HIT_POINTS, ENGINEER_HIT_POINTS)
                .set(UnitProperties.BUILDS, List.of(this.scenario.getBarracks()))
                .build();

        builder.getContent().register(this.engineer, engineerDefinition);
        builder.useSystem(RequirementSystem.KEY, context -> new DeclarativeRequirementSystem(new DeclarativeRequirements.Builder().build()));
        builder.addEventListeners((context, events) -> events.addListener(SiteCheckingEvent.TYPE, this::checkSite));

        return Game.create(builder.build(), setup);
    }

    private void checkSite(@NotNull SiteCheckingEvent event) {
        if (event.getBuilder() != null && event.getBuilder() == this.refusedBuilder ||
            this.siteRefused && event.getX() == this.refusedX && event.getY() == this.refusedY) {
            event.setRefusal(REFUSED);
        }
    }
}
