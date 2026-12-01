package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.game.system.SystemRegistry;
import org.fogofwarlabs.sc4j.engine.hook.HookRegistry;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the unit lifecycle sets the owner and the type of a unit, calls the hooks of its points in registration order, stops at the
 * first unit remains answer and chains the terrain release results.
 */
final class UnitLifecycleTest {
    private static final int INSTRUCTION_LIMIT = 7;

    @Test
    void notify_completed_should_call_the_hooks_in_registration_order() {
        List<String> calls = new ArrayList<>();
        HookRegistry registry = new HookRegistry();
        Unit unit = new Unit(1);

        registry.add(UnitLifecycle.UNIT_COMPLETED, context -> completed -> calls.add("first " + completed.getIndex()));
        registry.add(UnitLifecycle.UNIT_COMPLETED, context -> completed -> calls.add("second " + completed.getIndex()));

        createLifecycle(registry).notifyCompleted(unit);

        Assertions.assertEquals(List.of("first 1", "second 1"), calls);
    }

    @Test
    void notify_owner_changed_should_pass_the_instruction_limit_to_every_hook() {
        List<String> calls = new ArrayList<>();
        HookRegistry registry = new HookRegistry();
        Unit unit = new Unit(2);

        registry.add(UnitLifecycle.UNIT_OWNER_CHANGED, context -> (changed, limit) -> calls.add("first " + changed.getIndex() + " " + limit));
        registry.add(UnitLifecycle.UNIT_OWNER_CHANGED, context -> (changed, limit) -> calls.add("second " + changed.getIndex() + " " + limit));

        createLifecycle(registry).notifyOwnerChanged(unit, INSTRUCTION_LIMIT);

        Assertions.assertEquals(List.of("first 2 7", "second 2 7"), calls);
    }

    @Test
    void notify_remains_should_stop_at_the_first_hook_that_keeps_the_unit() {
        List<String> calls = new ArrayList<>();
        HookRegistry registry = new HookRegistry();

        registry.add(UnitLifecycle.UNIT_REMAINS, context -> (dying, limit) -> {
            calls.add("first " + limit);

            return false;
        });
        registry.add(UnitLifecycle.UNIT_REMAINS, context -> (dying, limit) -> calls.add("second " + limit));
        registry.add(UnitLifecycle.UNIT_REMAINS, context -> (dying, limit) -> calls.add("third " + limit));

        UnitLifecycle lifecycle = createLifecycle(registry);

        Assertions.assertTrue(lifecycle.notifyRemains(new Unit(1), INSTRUCTION_LIMIT));
        Assertions.assertEquals(List.of("first 7", "second 7"), calls);
        Assertions.assertFalse(createLifecycle(new HookRegistry()).notifyRemains(new Unit(1), INSTRUCTION_LIMIT));
    }

    @Test
    void notify_terrain_release_should_chain_the_results_of_every_hook() {
        List<String> calls = new ArrayList<>();
        HookRegistry registry = new HookRegistry();

        registry.add(UnitLifecycle.TERRAIN_RELEASE, context -> (dying, released) -> {
            calls.add("first " + released);

            return false;
        });
        registry.add(UnitLifecycle.TERRAIN_RELEASE, context -> (dying, released) -> {
            calls.add("second " + released);

            return released;
        });

        UnitLifecycle lifecycle = createLifecycle(registry);

        Assertions.assertFalse(lifecycle.notifyTerrainRelease(new Unit(1)));
        Assertions.assertEquals(List.of("first true", "second false"), calls);
        Assertions.assertTrue(createLifecycle(new HookRegistry()).notifyTerrainRelease(new Unit(1)));
    }

    @Test
    void notify_completed_should_do_nothing_without_hooks() {
        UnitLifecycle lifecycle = createLifecycle(new HookRegistry());

        Assertions.assertDoesNotThrow(() -> lifecycle.notifyCompleted(new Unit(1)));
    }

    @Test
    void set_type_and_set_owner_should_set_the_type_with_its_index_and_the_owner() {
        UnitType soldier = new UnitType(ContentId.of("test", "soldier"));
        UnitType unregistered = new UnitType(ContentId.of("test", "unregistered"));
        TypeRegistry<UnitType> types = new TypeRegistry<>("unit");
        Player owner = new Player(1);
        Unit unit = new Unit(1);

        types.register(new UnitType(ContentId.of("test", "worker")));
        types.register(soldier);

        UnitLifecycle lifecycle = new UnitLifecycle(new HookRegistry().createHooks(createContext()), types);

        lifecycle.setType(unit, soldier);
        lifecycle.setOwner(unit, owner);

        Assertions.assertSame(soldier, unit.getType());
        Assertions.assertEquals(1, unit.getTypeIndex());
        Assertions.assertSame(owner, unit.getOwner());
        Assertions.assertThrows(IllegalArgumentException.class, () -> lifecycle.setType(unit, unregistered));

        lifecycle.setType(unit, null);
        lifecycle.setOwner(unit, null);

        Assertions.assertNull(unit.getType());
        Assertions.assertEquals(TypeRegistry.NO_INDEX, unit.getTypeIndex());
        Assertions.assertNull(unit.getOwner());
    }

    private static @NotNull UnitLifecycle createLifecycle(@NotNull HookRegistry registry) {
        return new UnitLifecycle(registry.createHooks(createContext()), new TypeRegistry<>("unit"));
    }

    private static @NotNull SystemContext createContext() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).build();

        return new SystemRegistry().createSystems(setup).createContext(setup);
    }
}
