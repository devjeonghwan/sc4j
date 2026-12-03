package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Issues or queues one order of a player's unit: the engine default command that carries a player's orders into the simulation. A mod
 * registers it in its {@link org.fogofwarlabs.sc4j.engine.command.CommandRegistry} under the id of its command stream.
 * {@snippet :
 * IssueOrderCommandType orders = new IssueOrderCommandType(0);
 * sink.submit(player, orders, orders.create(game, unit, move, OrderTarget.ofPoint(x, y), false));
 *}
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the unit (eight bytes, {@link EntityRef#encode()}), the order type
 * index (two bytes), the flags (one byte: {@value #QUEUED_FLAG} for a queued order, {@value #POINT_FLAG} for a target with a point), the target
 * point (four bytes each, {@code 0} without one) and a reference to the target unit (eight bytes, {@link EntityRef#NONE} for none). Executing a
 * command resolves the references against the game's unit pool: a unit whose slot was freed or reused since or an order type index outside the
 * content does nothing; a stale target unit reference becomes no target unit. The game's player actions validate and give the order
 * ({@link PlayerActions#issueOrder}): a unit the issuing player does not own or an order the order system's validator refuses is refused; a
 * queued order is appended, any other replaces the unit's orders.
 * <p>
 * Determinism contract: executing a command changes only the ordered unit's orders, through the game's player actions.
 */
public final class IssueOrderCommandType implements CommandType<IssueOrderCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 27;
    /**
     * The flag bit of a queued order.
     */
    public static final int QUEUED_FLAG = 1;
    /**
     * The flag bit of a target with a point.
     */
    public static final int POINT_FLAG = 2;

    /**
     * The flag bits a command may set.
     */
    private static final int FLAG_MASK = QUEUED_FLAG | POINT_FLAG;

    private final int id;

    /**
     * Creates an {@link IssueOrderCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public IssueOrderCommandType(int id) {
        if (id < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid command id: {0}", id);
        }

        this.id = id;
    }

    /**
     * @return the id of the type in the mod's command stream, {@code 0} or more
     */
    @Override
    public int getId() {
        return this.id;
    }


    /**
     * Creates an {@link IssueOrderCommand} instance that orders a unit, encoding the unit, the order type and the target for the game.
     *
     * @param game      the game the unit belongs to
     * @param unit      the ordered unit
     * @param orderType the order type
     * @param target    what the order is aimed at
     * @param queued    whether the order is queued after the unit's orders
     * @return the created {@link IssueOrderCommand} instance
     */
    public @NotNull IssueOrderCommand create(@NotNull Game game, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                             boolean queued) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        Unit targetUnit = target.getUnit();
        EntityRef<Unit> targetRef = targetUnit != null ? units.createRef(targetUnit) : null;
        boolean point = target.hasPoint();

        return new IssueOrderCommand(units.createRef(unit), game.getContent().getTable(OrderType.KIND).indexOf(orderType),
                                     point, point ? target.getX() : 0, point ? target.getY() : 0, targetRef,
                                     queued);
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a command of this type
     */
    @Override
    public @NotNull IssueOrderCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> unit = EntityRef.decode(input.readLong());
        int orderTypeIndex = input.readUnsignedShort();
        int flags = input.readUnsignedByte();
        int targetX = input.readInt();
        int targetY = input.readInt();
        EntityRef<Unit> targetUnit = EntityRef.decode(input.readLong());

        if ((flags & ~FLAG_MASK) != 0) {
            throw Exceptions.newIOException("Invalid flags of an order command: {0}", flags);
        }

        if (unit == null) {
            throw Exceptions.newIOException("The command names no unit.");
        }

        return new IssueOrderCommand(unit, orderTypeIndex, (flags & POINT_FLAG) != 0, targetX, targetY, targetUnit, (flags & QUEUED_FLAG) != 0);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull IssueOrderCommand command, @NotNull CommandOutput output) {
        int flags = (command.isQueued() ? QUEUED_FLAG : 0) | (command.hasTargetPoint() ? POINT_FLAG : 0);

        output.writeLong(command.getUnit().encode())
              .writeShort(command.getOrderTypeIndex())
              .writeByte(flags)
              .writeInt(command.getTargetX())
              .writeInt(command.getTargetY())
              .writeLong(EntityRef.encode(command.getTargetUnit()));
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull IssueOrderCommand command) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        TypeRegistry<OrderType> orderTypes = game.getContent().getDefinition().getTypes(OrderType.KIND);
        Unit unit = units.resolve(command.getUnit());

        if (unit == null || command.getOrderTypeIndex() >= orderTypes.getCount()) {
            return;
        }

        OrderType orderType = orderTypes.get(command.getOrderTypeIndex());
        Unit targetUnit = units.resolve(command.getTargetUnit());
        OrderTarget target;

        if (command.hasTargetPoint()) {
            target = OrderTarget.of(command.getTargetX(), command.getTargetY(), targetUnit);
        } else {
            target = targetUnit != null ? OrderTarget.ofUnit(targetUnit) : OrderTarget.NONE;
        }

        game.getPlayerActions().issueOrder(player, unit, orderType, target, command.isQueued());
    }
}
