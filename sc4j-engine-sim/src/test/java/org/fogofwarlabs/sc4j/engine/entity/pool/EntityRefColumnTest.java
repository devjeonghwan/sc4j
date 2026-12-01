package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that a reference column of a game pool resolves a freed or reused target to {@code null} and keeps its references through a state
 * snapshot.
 */
final class EntityRefColumnTest {
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> TARGET = EntityRefColumn.key("test.target", Unit.KIND, ColumnReset.ON_ALLOCATE);
    private static final int UNIT_CAPACITY = 4;

    @Test
    void get_should_return_null_once_the_target_is_freed_or_its_slot_is_reused() {
        Game game = createGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        EntityRefColumn<Unit> targets = units.getColumn(TARGET);
        Unit unit = allocate(units);
        Unit target = allocate(units);

        targets.set(unit.getIndex(), target);

        Assertions.assertSame(target, targets.get(unit.getIndex()));
        Assertions.assertEquals(units.encodeRef(target), targets.getEncoded(unit.getIndex()));
        Assertions.assertSame(Unit.KIND, targets.getTarget());

        units.free(target);

        Assertions.assertNull(targets.get(unit.getIndex()));
        Assertions.assertSame(target, units.allocate());
        Assertions.assertNull(targets.get(unit.getIndex()), "the reused slot holds another entity");

        targets.set(unit.getIndex(), null);

        Assertions.assertEquals(EntityRef.NONE, targets.getEncoded(unit.getIndex()));
        Assertions.assertNull(targets.get(unit.getIndex()));
    }

    @Test
    void references_should_survive_a_state_snapshot_round_trip() throws IOException {
        Game game = createGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        EntityRefColumn<Unit> targets = units.getColumn(TARGET);
        Unit unit = allocate(units);
        Unit target = allocate(units);

        targets.set(unit.getIndex(), target);

        StateSnapshot snapshot = StateSnapshot.capture(game);

        units.free(target);
        targets.set(unit.getIndex(), null);
        snapshot.restore(game);

        Assertions.assertTrue(units.isAllocated(target.getIndex()));
        Assertions.assertSame(target, targets.get(unit.getIndex()));
        Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());
    }

    private static @NotNull Unit allocate(@NotNull EntityPool<Unit> units) {
        Unit unit = units.allocate();

        Assertions.assertNotNull(unit);

        return unit;
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_CAPACITY).addColumn(Unit.KIND, TARGET).build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", new byte[0])).build());
    }
}
