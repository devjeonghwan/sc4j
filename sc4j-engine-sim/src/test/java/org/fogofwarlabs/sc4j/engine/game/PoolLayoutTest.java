package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a pool layout gives every game its own unit factory and slot policy, that a raw write of the policy's free list steers which slot
 * the unit lifecycle takes, that the lifecycle listeners hear the units of such a pool, also those the game allocates itself, and that a growing
 * zero-based pool takes the capacity of a restored snapshot.
 */
final class PoolLayoutTest {
    private static final @NotNull SystemKey<NativeUnits> NATIVE_UNITS = SystemKey.of("native-units", NativeUnits.class);
    private static final int UNIT_CAPACITY = 4;
    private static final int GROWN_CAPACITY = 2 * UNIT_CAPACITY;
    private static final int STEERED_SLOT = 3;
    private static final int DYING_TICKS = 5;

    /**
     * Keeps the per-game state of the native unit layout and hears the unit lifecycle.
     */
    private static final class NativeUnits implements GameSystem, UnitLifecycleListener {
        private final @NotNull List<@NotNull Integer> spawnedSlots;

        private @Nullable FreeListPolicy policy;
        private @Nullable EntityAllocator<Unit> allocator;

        private NativeUnits() {
            this.spawnedSlots = new ArrayList<>();

            this.policy    = null;
            this.allocator = null;
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void onSpawned(@NotNull Unit unit) {
            this.spawnedSlots.add(unit.getIndex());
        }
    }

    /**
     * Links the free slots in ascending order and keeps the free list of its pool.
     */
    private static final class FreeListPolicy implements SlotPolicy {
        private @Nullable SlotList freeSlots;

        private FreeListPolicy() {
            this.freeSlots = null;
        }

        @Override
        public void initialize(@NotNull SlotList freeSlots, int capacity) {
            this.freeSlots = freeSlots;

            for (int index = 1; index <= capacity; index++) {
                freeSlots.addLast(index);
            }
        }

        @Override
        public void release(@NotNull SlotList freeSlots, int index) {
            freeSlots.addFirst(index);
        }
    }

    /**
     * A unit that knows the native unit state of its game.
     */
    private static final class NativeUnit extends Unit {
        private final @NotNull NativeUnits owner;

        private NativeUnit(@NotNull NativeUnits owner, int index) {
            super(index);

            this.owner = owner;
        }
    }

    /**
     * Creates the native unit factory and policy of every game and hands them and the allocator to the game's native unit system.
     */
    private static final class NativeLayout implements PoolLayout<Unit> {
        private final int indexBase;
        private final @NotNull PoolGrowth growth;

        private NativeLayout(int indexBase, @NotNull PoolGrowth growth) {
            this.indexBase = indexBase;
            this.growth    = growth;
        }

        @Override
        public int getIndexBase() {
            return this.indexBase;
        }

        @Override
        public @NotNull PoolGrowth getGrowth() {
            return this.growth;
        }


        @Override
        public @NotNull EntityFactory<? extends Unit> createFactory(@NotNull SystemContext context) {
            NativeUnits units = context.require(NATIVE_UNITS);

            return index -> new NativeUnit(units, index);
        }

        @Override
        public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
            FreeListPolicy policy = new FreeListPolicy();

            context.require(NATIVE_UNITS).policy = policy;

            return policy;
        }


        @Override
        public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<Unit> allocator) {
            context.require(NATIVE_UNITS).allocator = allocator;
        }
    }

    private final @NotNull UnitType soldier;

    PoolLayoutTest() {
        this.soldier = new UnitType(ContentId.of("test", "soldier"));
    }

    @Test
    void every_game_gets_its_own_factory_policy_and_allocator() {
        GameDefinition definition = this.createDefinition(new NativeLayout(1, PoolGrowth.FIXED));
        Game first = Game.create(definition, createSetup());
        Game second = Game.create(definition, createSetup());
        NativeUnits firstUnits = first.getSystem(NATIVE_UNITS);
        NativeUnits secondUnits = second.getSystem(NATIVE_UNITS);

        Assertions.assertNotSame(firstUnits.policy, secondUnits.policy);
        Assertions.assertSame(firstUnits.policy, first.getPool(Unit.KIND).getPolicy());
        Assertions.assertSame(first.getPool(Unit.KIND), firstUnits.allocator != null ? firstUnits.allocator.getPool() : null);
        Assertions.assertSame(firstUnits, ((NativeUnit) first.getPool(Unit.KIND).get(1)).owner);
        Assertions.assertSame(secondUnits, ((NativeUnit) second.getPool(Unit.KIND).get(1)).owner);
    }

    @Test
    void a_raw_free_list_write_steers_the_slot_the_lifecycle_spawns() {
        Game game = Game.create(this.createDefinition(new NativeLayout(1, PoolGrowth.FIXED)), createSetup());
        NativeUnits units = game.getSystem(NATIVE_UNITS);
        FreeListPolicy policy = units.policy;

        Assertions.assertNotNull(policy);

        SlotList freeSlots = policy.freeSlots;

        Assertions.assertNotNull(freeSlots);

        freeSlots.remove(STEERED_SLOT);
        freeSlots.addFirst(STEERED_SLOT);

        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(0), this.soldier, 0, 0);

        Assertions.assertNotNull(unit);
        Assertions.assertEquals(STEERED_SLOT, unit.getIndex());
        Assertions.assertEquals(List.of(STEERED_SLOT), units.spawnedSlots);
        Assertions.assertSame(unit, game.getPool(Unit.KIND).getFirstUsed());
    }

    @Test
    void a_unit_the_game_allocates_itself_is_announced_and_stays_dying_until_released() {
        Game game = Game.create(this.createDefinition(new NativeLayout(1, PoolGrowth.FIXED)), createSetup());
        NativeUnits units = game.getSystem(NATIVE_UNITS);
        EntityAllocator<Unit> allocator = units.allocator;
        UnitLifecycle lifecycle = game.getUnitLifecycle();

        Assertions.assertNotNull(allocator);

        EntityPool<Unit> pool = allocator.getPool();
        Unit unit = pool.getFirstFree();

        Assertions.assertNotNull(unit);

        allocator.commit(unit);

        Assertions.assertFalse(unit.isInGame());

        lifecycle.announceSpawn(unit, game.getPlayer(0), this.soldier);
        lifecycle.complete(unit);

        Assertions.assertTrue(unit.isComplete());
        Assertions.assertSame(game.getPlayer(0), unit.getOwner());
        Assertions.assertEquals(List.of(unit.getIndex()), units.spawnedSlots);
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(0), this.soldier));
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.announceSpawn(unit, game.getPlayer(0), this.soldier));

        lifecycle.removeUntilReleased(unit, RemovalCause.DEATH);
        runTicks(game, DYING_TICKS);

        Assertions.assertEquals(UnitLifecycleState.DYING, unit.getLifecycleState());
        Assertions.assertTrue(pool.isRetired(unit.getIndex()));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(0), this.soldier));

        lifecycle.release(unit);

        Assertions.assertEquals(UnitLifecycleState.REMOVED, unit.getLifecycleState());
        Assertions.assertFalse(pool.isRetired(unit.getIndex()));
        Assertions.assertSame(unit, pool.getFirstFree());
    }

    @Test
    void a_growing_zero_based_pool_takes_the_capacity_of_a_restored_snapshot() throws IOException {
        Game game = Game.create(this.createDefinition(new NativeLayout(0, PoolGrowth.ofStep(UNIT_CAPACITY, GROWN_CAPACITY))), createSetup());
        NativeUnits units = game.getSystem(NATIVE_UNITS);
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.spawnUnits(game, UNIT_CAPACITY);

        StateSnapshot snapshot = StateSnapshot.capture(game);

        this.spawnUnits(game, 1);

        long grownHash = game.computeStateHash();

        Assertions.assertEquals(List.of(0, 1, 2, 3, 4), units.spawnedSlots);
        Assertions.assertEquals(GROWN_CAPACITY, pool.getCapacity());
        Assertions.assertSame(units, ((NativeUnit) pool.get(GROWN_CAPACITY - 1)).owner);

        snapshot.restore(game);

        Assertions.assertEquals(UNIT_CAPACITY, pool.getCapacity());
        Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());

        this.spawnUnits(game, 1);

        Assertions.assertEquals(GROWN_CAPACITY, pool.getCapacity());
        Assertions.assertEquals(grownHash, game.computeStateHash());
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                            .build();
    }

    private static void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private void spawnUnits(@NotNull Game game, int count) {
        for (int spawn = 0; spawn < count; spawn++) {
            Assertions.assertNotNull(game.getUnitLifecycle().spawn(game.getPlayer(0), this.soldier, 0, 0));
        }
    }

    private @NotNull GameDefinition createDefinition(@NotNull NativeLayout layout) {
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_CAPACITY)
                                                                     .useSystem(NATIVE_UNITS, context -> new NativeUnits())
                                                                     .setPoolLayout(Unit.KIND, layout);

        builder.getContent().register(this.soldier);

        return builder.build();
    }
}
