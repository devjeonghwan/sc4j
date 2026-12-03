package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine order command: its payload reads back into an equal command, executing it issues or queues the order of the issuing
 * player's unit, and commands for another player's unit, a freed unit or an unknown order type do nothing.
 */
final class IssueOrderCommandTypeTest {
    private static final int COMMAND_ID = 3;
    private static final int FLAGS_OFFSET = 10;
    private static final int UNKNOWN_FLAG = 4;

    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType move;
    private final @NotNull UnitType soldier;
    private final @NotNull IssueOrderCommandType commands;

    IssueOrderCommandTypeTest() {
        this.walker   = new MotionProfile(ContentId.of("test", "walker"));
        this.move     = new OrderType(ContentId.of("test", "move"));
        this.soldier  = new UnitType(ContentId.of("test", "soldier"));
        this.commands = new IssueOrderCommandType(COMMAND_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.createGame();
        Unit unit = this.createUnit(game, 0);
        Unit target = this.createUnit(game, 1);
        IssueOrderCommand command = this.commands.create(game, unit, this.move, OrderTarget.of(-5, 700, target), true);
        CommandOutput output = new CommandOutput();

        this.commands.write(command, output);

        byte[] payload = output.toByteArray();
        IssueOrderCommand read = this.commands.read(new CommandInput(payload));

        Assertions.assertEquals(IssueOrderCommandType.PAYLOAD_LENGTH, payload.length);
        Assertions.assertEquals(COMMAND_ID, this.commands.getId());
        Assertions.assertEquals(command.getUnit(), read.getUnit());
        Assertions.assertEquals(game.getContent().getTable(OrderType.KIND).indexOf(this.move), read.getOrderTypeIndex());
        Assertions.assertTrue(read.hasTargetPoint());
        Assertions.assertEquals(-5, read.getTargetX());
        Assertions.assertEquals(700, read.getTargetY());
        Assertions.assertEquals(game.getPool(Unit.KIND).createRef(target), read.getTargetUnit());
        Assertions.assertTrue(read.isQueued());

        payload[FLAGS_OFFSET] = UNKNOWN_FLAG;

        Assertions.assertThrows(IOException.class, () -> this.commands.read(new CommandInput(payload)));
    }

    @Test
    void execute_should_order_only_units_of_the_issuing_player() {
        Game game = this.createGame();
        MotionState motion = game.getSystem(MovementSystem.KEY).getMotionState();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, 0);
        Unit other = this.createUnit(game, 1);

        this.commands.execute(game, game.getPlayer(1), this.commands.create(game, unit, this.move, OrderTarget.ofPoint(90, 90), false));

        Assertions.assertNull(orders.getOrderType(unit));

        this.commands.execute(game, game.getPlayer(0), this.commands.create(game, unit, this.move, OrderTarget.of(90, 90, other), false));

        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertSame(other, orders.getOrderTargetUnit(unit));
        Assertions.assertEquals(90, motion.getMovementDestinationX(unit));

        this.commands.execute(game, game.getPlayer(0), this.commands.create(game, unit, this.move, OrderTarget.ofPoint(40, 40), true));

        Assertions.assertEquals(1, orders.getQueuedOrderCount(unit));

        IssueOrderCommand stale = this.commands.create(game, other, this.move, OrderTarget.ofPoint(10, 10), false);

        game.getUnitLifecycle().remove(other, RemovalCause.REMOVED);
        this.createUnit(game, 1);
        this.commands.execute(game, game.getPlayer(1), stale);
        this.commands.execute(game, game.getPlayer(0), new IssueOrderCommand(game.getPool(Unit.KIND).createRef(unit), 99, true, 0, 0, null, false));

        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertEquals(90, orders.getOrderTargetX(unit));
    }

    private @NotNull Unit createUnit(@NotNull Game game, int player) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(player), this.soldier, 20, 20);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, 4)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 4)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem((game, behaviors) -> behaviors.register(this.move, new MoveBehavior(0))));

        builder.getContent().register(this.move);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512).build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, 10)
                                                                                               .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }
}
