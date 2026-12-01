package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponTarget;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the projectiles that do not home of the engine default projectile system: such a projectile lands where its target stood at the launch,
 * hits a target still standing there, misses a target that moved away and splashes the units around the landing point.
 */
final class ProjectileLandingTest {
    private static final int HIT_POINTS = 50;
    private static final int DAMAGE = 10;
    private static final int FRAME_LIMIT = 200;
    private static final int POINT = 1 << StandardCombatSystem.FRACTION_BITS;

    private final @NotNull MotionProfile stone;
    private final @NotNull WeaponType sling;
    private final @NotNull WeaponType mortar;
    private final @NotNull UnitType slinger;
    private final @NotNull UnitType target;

    ProjectileLandingTest() {
        this.stone   = new MotionProfile(ContentId.of("test", "stone"));
        this.sling   = new WeaponType(ContentId.of("test", "sling"));
        this.mortar  = new WeaponType(ContentId.of("test", "mortar"));
        this.slinger = new UnitType(ContentId.of("test", "slinger"));
        this.target  = new UnitType(ContentId.of("test", "target"));
    }

    @Test
    void projectiles_that_do_not_home_land_where_the_target_stood() {
        Game game = this.createGame();
        ProjectileSystem projectiles = game.getModSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit standing = this.createUnit(game, 1, 130, 40);
        Unit leaving = this.createUnit(game, 1, 130, 140);
        Unit neighbor = this.createUnit(game, 1, 140, 150);

        Assertions.assertTrue(projectiles.launch(this.sling, attacker, standing, 0));
        Assertions.assertTrue(projectiles.launch(this.sling, attacker, leaving, 0));
        Assertions.assertTrue(projectiles.launch(this.mortar, attacker, neighbor, 0));

        leaving.setPosition(130, 240);
        neighbor.setPosition(130, 140);
        this.runUntilLanded(game, projectiles);

        Assertions.assertEquals((HIT_POINTS - DAMAGE) * POINT, standing.getHitPoints());
        Assertions.assertEquals(HIT_POINTS * POINT, leaving.getHitPoints());
        Assertions.assertEquals((HIT_POINTS - DAMAGE) * POINT, neighbor.getHitPoints());
    }

    private void runUntilLanded(@NotNull Game game, @NotNull ProjectileSystem projectiles) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < FRAME_LIMIT && projectiles.getActiveCount() != 0; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
    }

    private @NotNull Unit createUnit(@NotNull Game game, int player, int x, int y) {
        UnitType type = player == 0 ? this.slinger : this.target;
        Unit unit = ((StandardProductionSystem) game.getProduction()).createUnit(game.getPlayer(player), type, x, y, 0);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setLimits(new EngineLimits.Builder().setUnits(8).setProjectiles(8).build())
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(FRAME_LIMIT, SkirmishScenario.MOTION_MODEL))
                .addTickPhase(ProjectileSystem.KEY, projectiles -> (StandardProjectileSystem) projectiles);

        StandardCombatSystem.addColumns(builder);
        StandardProductionSystem.addColumns(builder, SkirmishScenario.QUEUE_CAPACITY);
        builder.getContent().register(this.stone, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 1024)
                                                                                                  .set(MotionProperties.ACCELERATION, 1024)
                                                                                                  .set(MotionProperties.TURN_RATE, 127)
                                                                                                  .build());
        builder.getContent().register(this.sling, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, DAMAGE)
                                                                                               .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                               .set(WeaponProperties.MAXIMUM_RANGE, 400)
                                                                                               .set(WeaponProperties.PROJECTILE, this.stone)
                                                                                               .set(WeaponProperties.HOMING, false)
                                                                                               .add(WeaponProperties.TARGETS, WeaponTarget.GROUND)
                                                                                               .build());
        builder.getContent().register(this.mortar, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, DAMAGE)
                                                                                                .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                                .set(WeaponProperties.MAXIMUM_RANGE, 400)
                                                                                                .set(WeaponProperties.PROJECTILE, this.stone)
                                                                                                .set(WeaponProperties.HOMING, false)
                                                                                                .set(WeaponProperties.SPLASH_INNER_RADIUS, 20)
                                                                                                .set(WeaponProperties.SPLASH_MIDDLE_RADIUS, 20)
                                                                                                .set(WeaponProperties.SPLASH_OUTER_RADIUS, 20)
                                                                                                .add(WeaponProperties.TARGETS, WeaponTarget.GROUND)
                                                                                                .build());
        builder.getContent().register(this.slinger, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, HIT_POINTS).build());
        builder.getContent().register(this.target, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, HIT_POINTS)
                                                                                              .set(UnitProperties.COLLISION_LEFT, 4)
                                                                                              .set(UnitProperties.COLLISION_UP, 4)
                                                                                              .set(UnitProperties.COLLISION_RIGHT, 4)
                                                                                              .set(UnitProperties.COLLISION_DOWN, 4)
                                                                                              .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }
}
