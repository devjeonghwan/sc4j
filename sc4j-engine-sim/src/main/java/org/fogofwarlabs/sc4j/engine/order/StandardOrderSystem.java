package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.entity.pool.StandardSlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Keeps the orders of units in unit columns it declares and runs their {@link OrderBehavior}s: the engine default {@link OrderSystem}. A mod
 * registers it under {@link OrderSystem#KEY} with the behaviors of its order types, and either calls {@link #update} for each unit from its own
 * unit phase or lists the system as the order phase ({@link #run}).
 * {@snippet :
 * builder.useSystem(OrderSystem.KEY, context -> new StandardOrderSystem((game, behaviors) -> behaviors.register(move, moveBehavior)))
 *        .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 400)
 *        .addTickPhase(OrderSystem.KEY, orders -> (StandardOrderSystem) orders);
 *}
 * <p>
 * The current order of a unit (type, target point, target unit) and the ends of its queue are unit columns. Issuing an order empties the unit's
 * queue and makes the order current. Queuing appends an order taken from the system's pool of queued orders, whose size is the pool capacity
 * {@link #QUEUED_ORDERS} of the game. Finishing the current order makes the first queued order current, or, with an empty queue, the idle order of
 * the unit's type ({@link UnitProperties#IDLE_ORDER}), targeted at the unit's position, whoever owns the unit; a controller that idles its units
 * otherwise issues its own orders. Whenever issuing or finishing made an order current, the system starts it ({@link OrderBehavior#start}). The
 * update runs the behavior of the current order type; a unit without order type, or whose type has no behavior, does nothing. The standard order
 * system runs no animation program itself; the instruction limit reaches the behaviors through their context.
 * <p>
 * As a phase, the system updates every allocated unit of the pool in ascending slot order, with the phase instruction limit of the constructor; a
 * unit freed during the phase before its turn is skipped, a unit allocated during the phase in a later slot is updated in it.
 * <p>
 * Determinism contract: the operations change only the named unit's order columns and the pool of queued orders, in call order; they draw no
 * random value and allocate nothing. A freed queued order is reused first. The phase visits the slots in ascending order. The order columns are
 * part of the unit pool's hash and snapshot; the system hashes and snapshots its pool of queued orders.
 */
public final class StandardOrderSystem implements OrderSystem, TickPhase, StateHashContributor, SnapshotContributor {
    /**
     * The pool capacity of the queued orders of a game.
     */
    public static final @NotNull PoolCapacityKey QUEUED_ORDERS = new PoolCapacityKey("queued-orders");

    /**
     * The unit column of the index of the current order type, {@link TypeRegistry#NO_INDEX} for none.
     */
    private static final @NotNull ColumnKey<IntColumn> ORDER_TYPE = ColumnKey.ofInt("order.type", TypeRegistry.NO_INDEX, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> ORDER_TARGET_X = ColumnKey.ofInt("order.target-x", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> ORDER_TARGET_Y = ColumnKey.ofInt("order.target-y", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> ORDER_TARGET_UNIT = EntityRefColumn.key("order.target-unit", Unit.KIND,
                                                                                                          ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the slot of the first queued order, {@link QueuedOrder#NONE} for an empty queue.
     */
    private static final @NotNull ColumnKey<IntColumn> FIRST_ORDER = ColumnKey.ofInt("order.first-queued", QueuedOrder.NONE, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the slot of the last queued order, {@link QueuedOrder#NONE} for an empty queue.
     */
    private static final @NotNull ColumnKey<IntColumn> LAST_ORDER = ColumnKey.ofInt("order.last-queued", QueuedOrder.NONE, ColumnReset.ON_ALLOCATE);
    /**
     * The column of the pool of queued orders that holds the target unit of each queued order.
     */
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> QUEUED_TARGET_UNIT = EntityRefColumn.key("order.queued-target-unit", Unit.KIND,
                                                                                                           ColumnReset.ON_ALLOCATE);

    /**
     * Carries the game, the order system and the instruction limit of one update to a behavior.
     */
    private static final class Context implements OrderContext {
        private final @NotNull Game game;
        private final @NotNull OrderSystem orders;

        private int instructionLimit;

        private Context(@NotNull Game game, @NotNull OrderSystem orders) {
            this.game   = game;
            this.orders = orders;

            this.instructionLimit = 0;
        }

        /**
         * @return the game whose order system runs the behavior
         */
        @Override
        public @NotNull Game getGame() {
            return this.game;
        }

        /**
         * @return the order system that runs the behavior, which keeps the order state of its units
         */
        @Override
        public @NotNull OrderSystem getOrders() {
            return this.orders;
        }

        /**
         * @return the instruction limit of each animation program run the behavior starts, which it also passes to the order system when it changes an order
         */
        @Override
        public int getInstructionLimit() {
            return this.instructionLimit;
        }
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard order system is not attached.");
        }

        return value;
    }

    private final @NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>> registration;
    private final int phaseInstructionLimit;

    private @Nullable EntityPool<Unit> units;
    private @Nullable TypeRegistry<OrderType> orderTypes;
    private @Nullable TypeTable<UnitType> unitTypes;
    private @Nullable OrderRegistry<OrderBehavior<OrderContext>> behaviors;
    private @Nullable Context context;

    private @Nullable IntColumn currentTypes;
    private @Nullable IntColumn targetsX;
    private @Nullable IntColumn targetsY;
    private @Nullable EntityRefColumn<Unit> targetUnits;
    private @Nullable IntColumn firstOrders;
    private @Nullable IntColumn lastOrders;

    private @Nullable EntityPool<QueuedOrder> queuedOrders;
    private @Nullable EntityRefColumn<Unit> queuedTargetUnits;

    /**
     * Creates a {@link StandardOrderSystem} instance whose phase runs the orders with the instruction limit {@code 0}; it holds no behavior and
     * no queued order until it is attached.
     *
     * @param registration registers the behavior of each order type that has one when the system is attached ({@link #attach})
     */
    public StandardOrderSystem(@NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>> registration) {
        this(registration, 0);
    }

    /**
     * Creates a {@link StandardOrderSystem} instance; it holds no behavior and no queued order until it is attached.
     *
     * @param registration          registers the behavior of each order type that has one when the system is attached ({@link #attach})
     * @param phaseInstructionLimit the instruction limit of each animation program run an order of the phase starts
     */
    public StandardOrderSystem(@NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>> registration,
                               int phaseInstructionLimit) {
        this.registration          = registration;
        this.phaseInstructionLimit = phaseInstructionLimit;

        this.units      = null;
        this.orderTypes = null;
        this.unitTypes  = null;
        this.behaviors  = null;
        this.context    = null;

        this.currentTypes = null;
        this.targetsX     = null;
        this.targetsY     = null;
        this.targetUnits  = null;
        this.firstOrders  = null;
        this.lastOrders   = null;

        this.queuedOrders      = null;
        this.queuedTargetUnits = null;
    }

    /**
     * @return the frozen registry of the behaviors, over the order types of the game content
     * @throws IllegalStateException if the system is not attached
     */
    public @NotNull OrderRegistry<OrderBehavior<OrderContext>> getBehaviors() {
        return requireAttached(this.behaviors);
    }

    /**
     * @return the number of queued orders the pool can still hand out, {@code 0} before the system is attached
     */
    public int getFreeOrderCount() {
        EntityPool<QueuedOrder> pool = this.queuedOrders;

        return pool != null ? pool.getCapacity() - pool.getAllocatedCount() : 0;
    }

    /**
     * Returns the order a unit idles with: the idle order of its type.
     *
     * @param unit the unit
     * @return the idle order type, or {@code null} if the unit has no type or its type has no idle order
     * @throws IllegalStateException if the system is not attached
     */
    public @Nullable OrderType getIdleOrder(@NotNull Unit unit) {
        TypeTable<UnitType> attachedUnitTypes = requireAttached(this.unitTypes);
        UnitType type = unit.getType();

        return type != null ? attachedUnitTypes.get(UnitProperties.IDLE_ORDER, type) : null;
    }

    /**
     * Returns the current order type of a unit.
     *
     * @param unit the unit
     * @return the order type, or {@code null} if the unit has no order
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable OrderType getOrderType(@NotNull Unit unit) {
        return requireAttached(this.orderTypes).resolve(requireAttached(this.currentTypes).get(unit.getIndex()));
    }

    /**
     * Returns the horizontal map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the x coordinate of the target point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getOrderTargetX(@NotNull Unit unit) {
        return requireAttached(this.targetsX).get(unit.getIndex());
    }

    /**
     * Returns the vertical map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the y coordinate of the target point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getOrderTargetY(@NotNull Unit unit) {
        return requireAttached(this.targetsY).get(unit.getIndex());
    }

    /**
     * Returns the target unit of a unit's current order.
     *
     * @param unit the unit
     * @return the target unit, or {@code null} for a point target or a target that no longer exists
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit getOrderTargetUnit(@NotNull Unit unit) {
        return requireAttached(this.targetUnits).get(unit.getIndex());
    }

    /**
     * Moves the target point of a unit's current order, for a behavior that retargets its order.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the new target point
     * @param targetY the y coordinate of the new target point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setOrderTarget(@NotNull Unit unit, int targetX, int targetY) {
        requireAttached(this.targetsX).set(unit.getIndex(), targetX);
        requireAttached(this.targetsY).set(unit.getIndex(), targetY);
    }

    /**
     * Sets the target unit of a unit's current order, for a behavior that retargets its order.
     *
     * @param unit       the unit
     * @param targetUnit the new target unit, or {@code null} for the target point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setOrderTargetUnit(@NotNull Unit unit, @Nullable Unit targetUnit) {
        requireAttached(this.targetUnits).set(unit.getIndex(), targetUnit);
    }

    /**
     * Returns the number of orders queued after a unit's current order.
     *
     * @param unit the unit
     * @return the number of queued orders
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getQueuedOrderCount(@NotNull Unit unit) {
        EntityPool<QueuedOrder> pool = requireAttached(this.queuedOrders);
        int count = 0;

        for (int slot = requireAttached(this.firstOrders).get(unit.getIndex()); slot != QueuedOrder.NONE; slot = pool.get(slot).getNext()) {
            count++;
        }

        return count;
    }


    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the order columns of the units: the current order type, target point and target unit, and the ends of the queue.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        for (ColumnKey<?> key : List.of(ORDER_TYPE, ORDER_TARGET_X, ORDER_TARGET_Y, ORDER_TARGET_UNIT, FIRST_ORDER, LAST_ORDER)) {
            registrar.addColumn(Unit.KIND, key);
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Creates the behavior registry over the order types of the content, calls the registration once with the game (whose hooks and systems a
     * behavior may keep) and freezes the registry; binds the unit type table and the order columns of the units, and creates the pool of
     * queued orders with the game's pool capacity {@link #QUEUED_ORDERS}.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        TypeRegistry<OrderType> attachedOrderTypes = game.getContent().getDefinition().getTypes(OrderType.KIND);
        OrderRegistry<OrderBehavior<OrderContext>> registry = new OrderRegistry<>(attachedOrderTypes);

        this.registration.accept(game, registry);
        registry.freeze();

        EntityPool<Unit> unitPool = game.getPool(Unit.KIND);
        EntityPool<QueuedOrder> queuedPool = new EntityPool<>(game.getPoolCapacities().get(QUEUED_ORDERS), QueuedOrder::new,
                                                              StandardSlotPolicy.REUSE_RECENT, List.of(QUEUED_TARGET_UNIT));

        this.units      = unitPool;
        this.orderTypes = attachedOrderTypes;
        this.unitTypes  = game.getContent().getTable(UnitType.KIND);
        this.behaviors  = registry;
        this.context    = new Context(game, this);

        this.currentTypes = unitPool.getColumn(ORDER_TYPE);
        this.targetsX     = unitPool.getColumn(ORDER_TARGET_X);
        this.targetsY     = unitPool.getColumn(ORDER_TARGET_Y);
        this.targetUnits  = unitPool.getColumn(ORDER_TARGET_UNIT);
        this.firstOrders  = unitPool.getColumn(FIRST_ORDER);
        this.lastOrders   = unitPool.getColumn(LAST_ORDER);

        this.queuedOrders      = queuedPool;
        this.queuedTargetUnits = queuedPool.getColumn(QUEUED_TARGET_UNIT);

        this.queuedTargetUnits.bind(unitPool);
    }

    /**
     * Replaces a unit's orders with one order, which becomes the current order.
     * <p>
     * The queued orders return to the pool, the current order takes the order type and its targets, and the system starts it.
     *
     * @param unit             the unit
     * @param orderType        the order type
     * @param targetX          the x coordinate of the target point
     * @param targetY          the y coordinate of the target point
     * @param targetUnit       the target unit, or {@code null}
     * @param instructionLimit the instruction limit of each animation program run the change of the current order starts
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void issue(@NotNull Unit unit, @NotNull OrderType orderType, int targetX, int targetY, @Nullable Unit targetUnit, int instructionLimit) {
        requireAttached(this.behaviors);

        this.clearQueue(unit);
        this.setCurrentOrder(unit, orderType, targetX, targetY, targetUnit);
        this.startOrder(unit, instructionLimit);
    }

    /**
     * Appends an order after a unit's queued orders.
     * <p>
     * The order takes a queued order from the pool; with none left the order is not queued.
     *
     * @param unit       the unit
     * @param orderType  the order type
     * @param targetX    the x coordinate of the target point
     * @param targetY    the y coordinate of the target point
     * @param targetUnit the target unit, or {@code null}
     * @return {@code true} if the order was queued, {@code false} if the pool holds no free queued order
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean queue(@NotNull Unit unit, @NotNull OrderType orderType, int targetX, int targetY, @Nullable Unit targetUnit) {
        requireAttached(this.behaviors);

        return this.appendOrder(unit, orderType, targetX, targetY, targetUnit);
    }

    /**
     * Ends a unit's current order; the next queued order, or the idle order of the unit's type, becomes current.
     * <p>
     * The first queued order returns to the pool once it is current; the idle order targets the unit's position. The system starts the new
     * current order.
     *
     * @param unit             the unit
     * @param instructionLimit the instruction limit of each animation program run the change of the current order starts
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void finishOrder(@NotNull Unit unit, int instructionLimit) {
        requireAttached(this.behaviors);

        EntityPool<QueuedOrder> pool = requireAttached(this.queuedOrders);
        IntColumn first = requireAttached(this.firstOrders);
        int index = unit.getIndex();
        int firstSlot = first.get(index);

        if (firstSlot == QueuedOrder.NONE) {
            this.setCurrentOrder(unit, this.getIdleOrder(unit), unit.getPositionX(), unit.getPositionY(), null);
            this.startOrder(unit, instructionLimit);

            return;
        }

        QueuedOrder order = pool.get(firstSlot);
        int next = order.getNext();

        first.set(index, next);

        if (next == QueuedOrder.NONE) {
            requireAttached(this.lastOrders).set(index, QueuedOrder.NONE);
        } else {
            pool.get(next).setPrevious(QueuedOrder.NONE);
        }

        this.setCurrentOrder(unit, order.getType(), order.getTargetX(), order.getTargetY(), requireAttached(this.queuedTargetUnits).get(firstSlot));
        this.freeOrder(order);
        this.startOrder(unit, instructionLimit);
    }

    /**
     * Runs the current order of one unit for one tick.
     * <p>
     * Runs the behavior of the unit's current order type, if it has one.
     *
     * @param unit             the unit
     * @param instructionLimit the instruction limit of each animation program run the order starts
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void update(@NotNull Unit unit, int instructionLimit) {
        OrderRegistry<OrderBehavior<OrderContext>> registry = requireAttached(this.behaviors);
        Context dispatch = requireAttached(this.context);
        OrderType orderType = this.getOrderType(unit);

        if (orderType == null) {
            return;
        }

        OrderBehavior<OrderContext> behavior = registry.find(orderType);

        if (behavior == null) {
            return;
        }

        dispatch.instructionLimit = instructionLimit;

        behavior.update(dispatch, unit);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Updates every allocated unit of the pool in ascending slot order with the phase instruction limit.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index)) {
                this.update(pool.get(index), this.phaseInstructionLimit);
            }
        }
    }

    /**
     * Removes the queued orders of a unit that leaves the game and returns them to the order pool.
     * <p>
     * The standard order system also clears the unit's current order: no order type, target point {@code (0, 0)} and no target unit.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void removeOrders(@NotNull Unit unit) {
        requireAttached(this.behaviors);

        this.clearQueue(unit);
        this.setCurrentOrder(unit, null, 0, 0, null);
    }

    /**
     * Mixes this part of the simulation state into the hash: the pool of queued orders.
     *
     * @param hash the hash being computed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        requireAttached(this.queuedOrders).contributeStateHash(hash);
    }

    /**
     * Writes this part of the simulation state: the pool of queued orders.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        requireAttached(this.queuedOrders).writeSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or does not fit the pool of queued orders
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        requireAttached(this.queuedOrders).readSnapshot(reader);
    }

    private void setCurrentOrder(@NotNull Unit unit, @Nullable OrderType orderType, int targetX, int targetY, @Nullable Unit targetUnit) {
        int index = unit.getIndex();

        requireAttached(this.currentTypes).set(index, requireAttached(this.orderTypes).requireIndex(orderType));
        requireAttached(this.targetsX).set(index, targetX);
        requireAttached(this.targetsY).set(index, targetY);
        requireAttached(this.targetUnits).set(index, targetUnit);
    }

    private boolean appendOrder(@NotNull Unit unit, @Nullable OrderType orderType, int targetX, int targetY, @Nullable Unit targetUnit) {
        EntityPool<QueuedOrder> pool = requireAttached(this.queuedOrders);
        QueuedOrder order = pool.allocate();

        if (order == null) {
            return false;
        }

        IntColumn last = requireAttached(this.lastOrders);
        int index = unit.getIndex();
        int lastSlot = last.get(index);

        order.set(orderType, targetX, targetY);
        order.setPrevious(lastSlot);
        requireAttached(this.queuedTargetUnits).set(order.getIndex(), targetUnit);

        if (lastSlot == QueuedOrder.NONE) {
            requireAttached(this.firstOrders).set(index, order.getIndex());
        } else {
            pool.get(lastSlot).setNext(order.getIndex());
        }

        last.set(index, order.getIndex());

        return true;
    }

    private void startOrder(@NotNull Unit unit, int instructionLimit) {
        OrderRegistry<OrderBehavior<OrderContext>> registry = requireAttached(this.behaviors);
        Context dispatch = requireAttached(this.context);
        OrderType orderType = this.getOrderType(unit);
        OrderBehavior<OrderContext> behavior = orderType != null ? registry.find(orderType) : null;

        if (behavior == null) {
            return;
        }

        dispatch.instructionLimit = instructionLimit;

        behavior.start(dispatch, unit);
    }

    private void clearQueue(@NotNull Unit unit) {
        EntityPool<QueuedOrder> pool = requireAttached(this.queuedOrders);
        IntColumn first = requireAttached(this.firstOrders);
        int index = unit.getIndex();
        int slot = first.get(index);

        while (slot != QueuedOrder.NONE) {
            QueuedOrder order = pool.get(slot);

            slot = order.getNext();

            this.freeOrder(order);
        }

        first.set(index, QueuedOrder.NONE);
        requireAttached(this.lastOrders).set(index, QueuedOrder.NONE);
    }

    private void freeOrder(@NotNull QueuedOrder order) {
        order.set(null, 0, 0);
        requireAttached(this.queuedTargetUnits).set(order.getIndex(), null);
        requireAttached(this.queuedOrders).free(order);
    }
}
