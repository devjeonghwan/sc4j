package org.fogofwarlabs.sc4j.demo.rules;

import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.effect.MovementEffects;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects;
import org.fogofwarlabs.sc4j.engine.animation.effect.StandardMovementEffects;
import org.fogofwarlabs.sc4j.engine.animation.effect.StandardSoundEffects;
import org.fogofwarlabs.sc4j.engine.animation.effect.StandardWeaponEffects;
import org.fogofwarlabs.sc4j.engine.animation.effect.WeaponEffects;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.ProjectileVisualBinding;
import org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.computer.ComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.computer.ComputerSettings;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerController;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardHarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.map.format.json.StandardMapData;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MotionModel;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StandardPathfindingSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.production.StandardConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardRallyPoints;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.projectile.StandardProjectileSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirementSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerSystem;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerSystem;
import org.fogofwarlabs.sc4j.engine.visibility.StandardVisibilitySystem;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;

/**
 * Defines the rules of the demo's games on the engine defaults only: every system is the engine default, the requirements are the declarative
 * requirements of the pack content, the victory is the map's (annihilation on the built-in maps) and the computer players are the engine
 * default controller. One definition serves every game of the demo: a game is played on the demo map its setup names ({@link DemoMaps}), its
 * systems read the map's topology and terrain, and the engine default populator puts the map into the game after the start state: every unit
 * type of the content is available to every player and each player has {@value #START_GOLD} gold.
 * <p>
 * Production: a queue of {@value #QUEUE_CAPACITY} entries per producer, the cost spent at the enqueue and the supply held from the start of an
 * entry; a made unit moves to its producer's rally point; a cancelled entry or construction refunds its whole cost; a building starts its
 * construction with {@value #CONSTRUCTION_START_PERCENT} percent of its hit points. The computer players decide every
 * {@value #DECISION_INTERVAL} ticks.
 * <p>
 * Motion: {@value #DIRECTION_COUNT} directions per turn; a unit slower than {@value #INSTANT_STOP_SPEED} (fixed-point) stops at once at its
 * destination; a unit within {@value #BRAKING_CHECK_DISTANCE} world units of its waypoint brakes for a turn that takes longer than
 * {@value #BRAKING_MARGIN_PERCENT} percent of the way left.
 * <p>
 * Combat: the weapon mounts of the unit types and the splash rings of the weapons are content; a hit deals at least
 * half a point. Harvesting: the gather amounts and times are the content of the resource kinds; a worker gathers and delivers within
 * {@value #HARVEST_REACH} world units.
 * <p>
 * The demo's games run {@value #TICK_MILLISECONDS} milliseconds per tick at normal speed ({@link #TICK_RATE}).
 * <p>
 * Animations: the engine animation system plays the animations of the unit and projectile visuals by what the units do, with the engine
 * default effects.
 * <p>
 * Tick phases in order: computer players, orders, construction, production, movement, collision, projectiles, visibility, triggers, animations.
 */
public final class DemoRules {
    /**
     * The nominal duration of one tick of the demo's games, in milliseconds.
     */
    public static final int TICK_MILLISECONDS = 42;
    /**
     * The tick rate of the demo's games.
     */
    public static final @NotNull TickRate TICK_RATE = TickRate.ofMilliseconds(TICK_MILLISECONDS);
    /**
     * The number of entries a producer's queue holds.
     */
    public static final int QUEUE_CAPACITY = 5;
    /**
     * The share in percent of its hit points a building starts its construction with.
     */
    public static final int CONSTRUCTION_START_PERCENT = 10;
    /**
     * The number of directions of a full turn of the units and projectiles.
     */
    public static final int DIRECTION_COUNT = 256;
    /**
     * The speed, fixed-point, below which a unit stops at once at its destination.
     */
    public static final int INSTANT_STOP_SPEED = 192;
    /**
     * The distance in world units to its waypoint within which a unit brakes for a turn.
     */
    public static final int BRAKING_CHECK_DISTANCE = 32;
    /**
     * The share in percent of the distance covered while turning that the braking before a turn compares with the way left.
     */
    public static final int BRAKING_MARGIN_PERCENT = 150;
    /**
     * The share in percent of its cost a cancelled queue entry or construction refunds.
     */
    public static final int REFUND_PERCENT = 100;
    /**
     * The gold every player starts with.
     */
    public static final int START_GOLD = 50;
    /**
     * The number of ticks from one decision of a computer player to the next.
     */
    public static final int DECISION_INTERVAL = 8;

    /**
     * The size of the unit pool.
     */
    private static final int UNIT_LIMIT = 400;
    /**
     * The size of the order pool.
     */
    private static final int ORDER_LIMIT = 800;
    /**
     * The size of the projectile pool.
     */
    private static final int PROJECTILE_LIMIT = 200;
    /**
     * The ticks a projectile flies at most.
     */
    private static final int MAXIMUM_FLIGHT_TIME = 120;
    /**
     * The distance in world units a free position for a new or blocked unit is searched at.
     */
    private static final int FREE_POSITION_DISTANCE = 128;
    /**
     * The gap in world units within which a worker gathers and delivers.
     */
    private static final int HARVEST_REACH = 6;
    /**
     * The smallest damage of a hit, half a point.
     */
    private static final int MINIMUM_DAMAGE = FixedPointUtils.ONE / 2;

    private final @NotNull DemoContent content;
    private final @NotNull DemoMaps maps;
    private final @NotNull ComputerSettings computerSettings;
    private final @NotNull MotionModel motionModel;

    /**
     * Creates a {@link DemoRules} instance over the demo's content and maps.
     *
     * @param content the demo's content
     * @param maps    the demo's maps, which the game setups name
     */
    public DemoRules(@NotNull DemoContent content, @NotNull DemoMaps maps) {
        DemoOrders orders = content.getOrders();

        this.content          = content;
        this.maps             = maps;
        this.computerSettings = new ComputerSettings.Builder(orders.getGather(), orders.getAttackMove()).build();
        this.motionModel      = new MotionModel.Builder(DIRECTION_COUNT).setInstantStopSpeed(INSTANT_STOP_SPEED)
                                                                        .setBrakingCheckDistance(BRAKING_CHECK_DISTANCE)
                                                                        .setBrakingMarginPercent(BRAKING_MARGIN_PERCENT)
                                                                        .build();
    }

    /**
     * Defines the demo's games on an open game definition: the tick rate, the capacities, the maps, every system, the harvest blocking rule, the
     * tick phases, the start state and the content.
     *
     * @param builder the open game definition builder of the demo's games
     */
    public void define(GameDefinition.@NotNull Builder builder) {
        DemoOrders orders = this.content.getOrders();

        builder.setTickRate(TICK_RATE)
               .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
               .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
               .setPoolCapacity(Projectile.KIND, PROJECTILE_LIMIT)
               .setMaps(this.maps)
               .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
               .useSystem(PathfindingSystem.KEY, context -> new StandardPathfindingSystem())
               .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(this.motionModel))
               .useSystem(CollisionSystem.KEY, context -> new StandardCollisionSystem(FREE_POSITION_DISTANCE))
               .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
               .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
               .useSystem(RequirementSystem.KEY, context -> new DeclarativeRequirementSystem(this.content.getRequirements()))
               .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(MINIMUM_DAMAGE).build())
               .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(MAXIMUM_FLIGHT_TIME, this.motionModel))
               .useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(orders.getMove()))
               .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(QUEUE_CAPACITY)
                       .setQueueRefundPercent(REFUND_PERCENT)
                       .build())
               .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder()
                       .setBuildOrder(orders.getBuild())
                       .setConstructionRefundPercent(REFUND_PERCENT)
                       .setConstructionStartPercent(CONSTRUCTION_START_PERCENT)
                       .build())
               .useSystem(HarvestSystem.KEY, context -> new StandardHarvestSystem(HARVEST_REACH))
               .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(orders::registerBehaviors))
               .useSystem(TriggerSystem.KEY, this::createTriggers)
               .useSystem(ComputerPlayerSystem.KEY, this::createComputerPlayers)
               .useSystem(AnimationSystem.KEY, context -> this.createAnimations())
               .addHook(CollisionSystem.BLOCKING, HarvestSystem.KEY)
               .addTickPhase(ComputerPlayerSystem.KEY)
               .addTickPhase(OrderSystem.KEY)
               .addTickPhase(ConstructionSystem.KEY)
               .addTickPhase(ProductionSystem.KEY)
               .addTickPhase(MovementSystem.KEY)
               .addTickPhase(CollisionSystem.KEY)
               .addTickPhase(ProjectileSystem.KEY)
               .addTickPhase(VisibilitySystem.KEY)
               .addTickPhase(TriggerSystem.KEY)
               .addTickPhase(AnimationSystem.KEY)
               .addInitializer(this::prepare);

        this.content.register(builder.getContent());
    }

    private @NotNull StandardComputerPlayerSystem createComputerPlayers(@NotNull SystemContext context) {
        return new StandardComputerPlayerSystem(StandardComputerController.createFactory(this.computerSettings), DECISION_INTERVAL);
    }

    private @NotNull StandardAnimationSystem createAnimations() {
        AnimationServices services = new AnimationServices.Builder().add(SoundEffects.class, new StandardSoundEffects())
                                                                    .add(MovementEffects.class, new StandardMovementEffects(this.motionModel))
                                                                    .add(WeaponEffects.class, new StandardWeaponEffects())
                                                                    .build();

        return new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding())
                                                    .addBinding(new ProjectileVisualBinding())
                                                    .setServices(services)
                                                    .build();
    }

    /**
     * Sets the start state of a created game, before its map is put into it: every unit type of the content is available to every player and
     * each player has {@value #START_GOLD} gold.
     */
    private void prepare(@NotNull Game game) {
        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player player = game.getPlayer(index);

            for (UnitType type : this.content.getUnitTypes()) {
                game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, player, type, true);
            }

            game.getSystem(EconomySystem.KEY).setAmount(player, this.content.getGold(), START_GOLD);
        }
    }

    private @NotNull StandardTriggerSystem createTriggers(@NotNull SystemContext context) {
        StandardMapData data = this.maps.require(context.getSetup()).get(StandardMapData.KEY);

        return new StandardTriggerSystem.Builder().addTriggers(data.getTriggers()).build();
    }
}
