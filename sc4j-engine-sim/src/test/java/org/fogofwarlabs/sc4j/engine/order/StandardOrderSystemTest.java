package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine default order system in an engine-only game: issued orders become current with their target, queued orders follow in
 * order from a bounded pool, a finished order with an empty queue becomes the idle order of the unit type for every owner, and the update runs
 * the behavior of the current order type.
 */
final class StandardOrderSystemTest {
    private static final int UNIT_LIMIT = 4;
    private static final int ORDER_LIMIT = 2;
    private static final int INSTRUCTION_LIMIT = 7;

    private static final int HUMAN_PLAYER = 0;
    private static final int COMPUTER_PLAYER = 1;

    private final @NotNull OrderType move;
    private final @NotNull OrderType stop;
    private final @NotNull OrderType guard;
    private final @NotNull UnitType soldier;

    private int moveUpdates;
    private int lastInstructionLimit;

    StandardOrderSystemTest() {
        this.move    = new OrderType(ContentId.of("test", "move"));
        this.stop    = new OrderType(ContentId.of("test", "stop"));
        this.guard   = new OrderType(ContentId.of("test", "guard"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));

        this.moveUpdates          = 0;
        this.lastInstructionLimit = 0;
    }

    @Test
    void issued_orders_replace_the_queue_and_become_current() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, HUMAN_PLAYER);
        Unit target = this.createUnit(game, COMPUTER_PLAYER);

        Assertions.assertTrue(orders.queue(unit, this.stop, 1, 2, null));

        orders.issue(unit, this.move, 30, 40, target, INSTRUCTION_LIMIT);

        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertEquals(30, orders.getOrderTargetX(unit));
        Assertions.assertEquals(40, orders.getOrderTargetY(unit));
        Assertions.assertSame(target, orders.getOrderTargetUnit(unit));
        Assertions.assertEquals(0, orders.getQueuedOrderCount(unit));
        Assertions.assertEquals(ORDER_LIMIT, ((StandardOrderSystem) orders).getFreeOrderCount());
    }

    @Test
    void queued_orders_follow_in_order_until_the_pool_is_empty() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        orders.issue(unit, this.move, 0, 0, null, INSTRUCTION_LIMIT);

        Assertions.assertTrue(orders.queue(unit, this.stop, 5, 6, null));
        Assertions.assertTrue(orders.queue(unit, this.move, 7, 8, null));
        Assertions.assertFalse(orders.queue(unit, this.stop, 9, 10, null));

        orders.finishOrder(unit, INSTRUCTION_LIMIT);

        Assertions.assertSame(this.stop, orders.getOrderType(unit));
        Assertions.assertEquals(5, orders.getOrderTargetX(unit));
        Assertions.assertEquals(6, orders.getOrderTargetY(unit));
        Assertions.assertTrue(orders.queue(unit, this.stop, 9, 10, null));

        orders.finishOrder(unit, INSTRUCTION_LIMIT);

        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertEquals(7, orders.getOrderTargetX(unit));

        orders.finishOrder(unit, INSTRUCTION_LIMIT);

        Assertions.assertSame(this.stop, orders.getOrderType(unit));
        Assertions.assertEquals(9, orders.getOrderTargetX(unit));
        Assertions.assertEquals(0, orders.getQueuedOrderCount(unit));
        Assertions.assertEquals(ORDER_LIMIT, ((StandardOrderSystem) orders).getFreeOrderCount());
    }

    @Test
    void finished_orders_return_to_the_idle_order_of_the_unit_type_for_every_owner() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit human = this.createUnit(game, HUMAN_PLAYER);
        Unit computer = this.createUnit(game, COMPUTER_PLAYER);

        human.setPosition(11, 12);
        orders.issue(human, this.move, 50, 50, computer, INSTRUCTION_LIMIT);
        orders.finishOrder(human, INSTRUCTION_LIMIT);
        orders.finishOrder(computer, INSTRUCTION_LIMIT);

        Assertions.assertSame(this.guard, orders.getOrderType(human));
        Assertions.assertEquals(11, orders.getOrderTargetX(human));
        Assertions.assertEquals(12, orders.getOrderTargetY(human));
        Assertions.assertNull(orders.getOrderTargetUnit(human));
        Assertions.assertSame(this.guard, orders.getOrderType(computer));
    }

    @Test
    void the_update_runs_the_behavior_of_the_current_order_type() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        orders.update(unit, INSTRUCTION_LIMIT);
        orders.issue(unit, this.stop, 0, 0, null, INSTRUCTION_LIMIT);
        orders.update(unit, INSTRUCTION_LIMIT);

        Assertions.assertEquals(0, this.moveUpdates);

        orders.issue(unit, this.move, 0, 0, null, INSTRUCTION_LIMIT);
        orders.update(unit, INSTRUCTION_LIMIT);
        orders.update(unit, INSTRUCTION_LIMIT);

        Assertions.assertEquals(2, this.moveUpdates);
        Assertions.assertEquals(INSTRUCTION_LIMIT, this.lastInstructionLimit);
        Assertions.assertSame(this.stop, orders.getOrderType(unit));
    }

    private @NotNull Unit createUnit(@NotNull Game game, int playerIndex) {
        Unit unit = game.getPool(Unit.KIND).allocate();

        Assertions.assertNotNull(unit);

        game.getUnitLifecycle().setOwner(unit, game.getPlayer(playerIndex));
        game.getUnitLifecycle().setType(unit, this.soldier);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors));

        builder.getContent().register(this.move);
        builder.getContent().register(this.stop);
        builder.getContent().register(this.guard);
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.IDLE_ORDER, this.guard).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(HUMAN_PLAYER, ControllerKind.HUMAN, 0, 0, null))
                .addPlayer(new PlayerSlot(COMPUTER_PLAYER, ControllerKind.COMPUTER, 1, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.move, (context, unit) -> {
            this.moveUpdates++;
            this.lastInstructionLimit = context.getInstructionLimit();

            if (this.moveUpdates == 2) {
                context.getGame().getSystem(OrderSystem.KEY).issue(unit, this.stop, 0, 0, null, context.getInstructionLimit());
            }
        });
    }
}
