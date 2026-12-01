package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.combat.AttackBehavior;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the engine default projectile system in an engine-only game: an attack with a projectile weapon launches a projectile that flies by the
 * motion algorithm and hits on arrival, a projectile whose target died vanishes without a hit, and a projectile vanishes after its flight time.
 */
final class StandardProjectileSystemTest {
    private static final int UNIT_LIMIT = 4;
    private static final int ORDER_LIMIT = 4;
    private static final int PROJECTILE_LIMIT = 4;
    private static final int INSTRUCTION_LIMIT = 0;
    private static final int FRAME_LIMIT = 400;
    private static final int POINT = 1 << StandardCombatSystem.FRACTION_BITS;
    private static final int MOUNT_COUNT = 1;
    private static final @NotNull TargetFilter GROUND_TARGETS = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();

    private static final int ARCHER_HIT_POINTS = 30;
    private static final int ARROW_DAMAGE = 10;
    private static final int ARROW_COOLDOWN = 60;
    private static final int ARROW_RANGE = 160;
    private static final int ARROW_SPEED = 1024;

    private final @NotNull OrderType attack;
    private final @NotNull OrderType guard;
    private final @NotNull MotionProfile arrowFlight;
    private final @NotNull WeaponType bow;
    private final @NotNull UnitType archer;

    StandardProjectileSystemTest() {
        this.attack      = new OrderType(ContentId.of("test", "attack"));
        this.guard       = new OrderType(ContentId.of("test", "guard"));
        this.arrowFlight = new MotionProfile(ContentId.of("test", "arrow"));
        this.bow         = new WeaponType(ContentId.of("test", "bow"));
        this.archer      = new UnitType(ContentId.of("test", "archer"));
    }

    @Test
    void projectiles_fly_to_their_target_and_hit_on_arrival() {
        Game game = this.createGame(FRAME_LIMIT);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);
        int fullHitPoints = combat.getHitPoints(target);

        game.getSystem(OrderSystem.KEY).issue(attacker, this.attack, 0, 0, target, INSTRUCTION_LIMIT);
        simulation.tick();

        Assertions.assertEquals(1, projectiles.getActiveCount());
        Assertions.assertEquals(fullHitPoints, combat.getHitPoints(target));

        Projectile projectile = this.findProjectile(game);
        int ticks = 1;

        while (projectiles.getActiveCount() != 0 && ticks < FRAME_LIMIT) {
            int previousX = projectile.getPositionX();

            simulation.tick();
            ticks++;

            Assertions.assertTrue(projectiles.getActiveCount() == 0 || projectile.getPositionX() > previousX);
        }

        Assertions.assertTrue(ticks > 2);
        Assertions.assertEquals(target.getPositionX(), projectile.getPositionX());
        Assertions.assertEquals(fullHitPoints - ARROW_DAMAGE * POINT, combat.getHitPoints(target));

        for (int tick = 0; tick < FRAME_LIMIT && game.getPool(Unit.KIND).isAllocated(target.getIndex()); tick++) {
            simulation.tick();
        }

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(target.getIndex()));
    }

    @Test
    void projectiles_of_a_dead_target_vanish_without_a_hit() {
        Game game = this.createGame(FRAME_LIMIT);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);

        Assertions.assertTrue(projectiles.launch(this.bow, attacker, target, INSTRUCTION_LIMIT));

        combat.dealDamage(target, combat.getHitPoints(target), null, INSTRUCTION_LIMIT);

        Unit bystander = this.createUnit(game, 1, 300, 40);

        for (int tick = 0; tick < FRAME_LIMIT && projectiles.getActiveCount() != 0; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(ARCHER_HIT_POINTS * POINT, combat.getHitPoints(bystander));
        Assertions.assertSame(this.guard, orders.getOrderType(attacker));
    }

    @Test
    void projectiles_vanish_after_their_flight_time() {
        int flightTime = 3;
        Game game = this.createGame(flightTime);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);

        Assertions.assertTrue(projectiles.launch(this.bow, attacker, target, INSTRUCTION_LIMIT));

        for (int tick = 0; tick < flightTime; tick++) {
            Assertions.assertEquals(1, projectiles.getActiveCount());

            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(ARCHER_HIT_POINTS * POINT, combat.getHitPoints(target));
    }

    private @NotNull Projectile findProjectile(@NotNull Game game) {
        EntityPool<Projectile> pool = game.getPool(Projectile.KIND);

        return pool.getFirstUsed();
    }

    private @NotNull Unit createUnit(@NotNull Game game, int ownerIndex, int x, int y) {
        MotionState motion = game.getSystem(MovementSystem.KEY).getMotionState();
        Unit unit = game.getPool(Unit.KIND).allocate();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);

        Assertions.assertNotNull(unit);

        game.getUnitLifecycle().setOwner(unit, game.getPlayer(ownerIndex));
        game.getUnitLifecycle().setType(unit, this.archer);
        unit.setPosition(x, y);
        motion.setMovementDestinationX(unit, x);
        motion.setMovementDestinationY(unit, y);
        motion.setMovementWaypointX(unit, x);
        motion.setMovementWaypointY(unit, y);
        motion.setDirectionTargetX(unit, x);
        motion.setDirectionTargetY(unit, y);
        combat.setHitPoints(unit, ARCHER_HIT_POINTS * POINT);
        game.getSystem(OrderSystem.KEY).finishOrder(unit, INSTRUCTION_LIMIT);

        return unit;
    }

    private @NotNull Game createGame(int maximumFlightTime) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .setPoolCapacity(Projectile.KIND, PROJECTILE_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(maximumFlightTime, SkirmishScenario.MOTION_MODEL))
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addTickPhase(StandardProjectileSystemTest::updateOrders)
                .addTickPhase(ProjectileSystem.KEY, projectiles -> (StandardProjectileSystem) projectiles)
                .addTickPhase(MovementSystem.KEY, movement -> (StandardMovementSystem) movement);

        builder.getContent().register(this.attack);
        builder.getContent().register(this.guard);
        builder.getContent().register(this.arrowFlight, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, ARROW_SPEED)
                                                                                                        .set(MotionProperties.ACCELERATION, ARROW_SPEED)
                                                                                                        .set(MotionProperties.TURN_RATE, 127)
                                                                                                        .build());
        builder.getContent().register(this.bow, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, ARROW_DAMAGE)
                                                                                             .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                             .set(WeaponProperties.COOLDOWN, ARROW_COOLDOWN)
                                                                                             .set(WeaponProperties.MAXIMUM_RANGE, ARROW_RANGE)
                                                                                             .set(WeaponProperties.PROJECTILE, this.arrowFlight)
                                                                                             .set(WeaponProperties.TARGETS, GROUND_TARGETS)
                                                                                             .build());
        builder.getContent().register(this.archer, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, ARCHER_HIT_POINTS)
                                                                                              .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.bow)))
                                                                                              .set(UnitProperties.IDLE_ORDER, this.guard)
                                                                                              .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.attack, new AttackBehavior((StandardCombatSystem) game.getSystem(CombatSystem.KEY)));
    }

    private static void updateOrders(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit, INSTRUCTION_LIMIT);
        }
    }
}
