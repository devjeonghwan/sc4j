package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitOwnerChangedEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardRuleset;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Trains units in a queue of each producer: the engine default {@link ProductionSystem}. A mod registers it under {@link ProductionSystem#KEY} and
 * lists it as a tick phase; the system declares its unit columns ({@link #declareColumns}) and spawns units through the game's unit lifecycle
 * ({@link UnitLifecycle}).
 * {@snippet :
 * builder.useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(5).build())
 *        .addTickPhase(ProductionSystem.KEY);
 *}
 * <p>
 * A producer queues up to the queue capacity ({@link Builder#Builder(int)}) unit types, one entry column each. An entry is accepted
 * ({@link #checkTraining}) when the producer has an owner and is complete, the queue has room, the requirement system allows
 * {@link RequirementAction#BUILD_UNIT}, and the owner can pay the unit type's {@link UnitProperties#COST}, which is spent at once. The checks and
 * the payment use the game's {@link ProductionRules}.
 * <p>
 * The capacity of the unit type ({@link UnitProperties#CAPACITY_USED}) is held from the start of the front entry, which waits until the owner has
 * it ({@link #isWaitingForCapacity}); with {@link Builder#setCapacityHeldWhenQueued} it is held from the enqueue, which then requires it. An added
 * entry is announced ({@link QueueEntryAddedEvent}).
 * <p>
 * Each tick the queue of a producer with entries asks before it advances ({@link ProductionAdvancingEvent}, one tick without an answer); a held
 * queue neither starts nor advances its front entry. The front entry takes the unit type's build time, at least one tick. Then the unit is spawned
 * at the free position the collision system finds around the producer ({@link CollisionSystem#findFreePosition(Unit, int, int, Unit, MutablePoint)})
 * and completed ({@link UnitLifecycle#spawn}, {@link UnitLifecycle#complete}), the held capacity passes to the unit, the slot is announced
 * ({@link QueueEntryClearedEvent} with {@link ClearCause#PRODUCED}), the next entry moves up and the made unit is announced
 * ({@link UnitProducedEvent}), on which {@link StandardRallyPoints} sends it to the rally point. A unit without a free position is tried again the
 * next tick. Cancelling an entry ({@link #cancelTraining}) refunds the refund share of its cost ({@link Builder#setQueueRefundPercent}, the whole
 * cost by default) and its held capacity, announces the slot ({@link QueueEntryClearedEvent} with {@link ClearCause#CANCELLED}) and moves each
 * later entry up one slot ({@link QueueEntryMovedEvent}).
 * <p>
 * A producer that leaves the game ({@link UnitRemovedEvent}) loses its queue and the spent cost and gives back the held capacity. A producer
 * that changes owner keeps its queue; the held capacity moves to the new owner.
 * <p>
 * Determinism contract: the phase visits the producers that are on the map ({@link Unit#isInWorld()}) and not under construction in pool order;
 * the system draws no random value and allocates nothing after it is attached. Its state is in its unit columns, which the unit pool mixes into
 * the state hash.
 */
public class StandardProductionSystem implements ProductionSystem, TickPhase {
    /**
     * The number of entries of a producer's queue in the {@link StandardRuleset}.
     */
    public static final int DEFAULT_QUEUE_CAPACITY = 5;
    /**
     * The largest number of entries a producer's queue can hold.
     */
    public static final int MAXIMUM_QUEUE_CAPACITY = 16;

    /**
     * The unit column holding the number of entries of a producer's queue.
     */
    private static final @NotNull ColumnKey<IntColumn> QUEUE_LENGTH = ColumnKey.ofInt("production.queue-length", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding whether the front entry of a producer's queue has started.
     */
    private static final @NotNull ColumnKey<BooleanColumn> QUEUE_STARTED = ColumnKey.ofBoolean("production.queue-started", false,
                                                                                               ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the ticks the front entry of a producer's queue still needs.
     */
    private static final @NotNull ColumnKey<IntColumn> QUEUE_REMAINING_TIME = ColumnKey.ofInt("production.queue-remaining-time", 0,
                                                                                              ColumnReset.ON_ALLOCATE);
    /**
     * The unit columns holding the unit type index of each queue entry plus one, {@code 0} for an empty slot, one per slot up to
     * {@link #MAXIMUM_QUEUE_CAPACITY}; the system declares those of its queue capacity.
     */
    private static final @NotNull List<@NotNull ColumnKey<IntColumn>> QUEUE_ENTRIES;
    /**
     * The unit column holding whether the front entry of a producer's queue waits; the start of a wait is recorded once.
     */
    private static final @NotNull ColumnKey<BooleanColumn> QUEUE_WAITING = ColumnKey.ofBoolean("production.queue-waiting", false,
                                                                                               ColumnReset.ON_ALLOCATE);

    /**
     * The smallest number of ticks a production entry takes.
     */
    private static final int MINIMUM_TIME = 1;
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;
    /**
     * The column value of an empty queue slot.
     */
    private static final int NONE = 0;
    /**
     * The name of a queue entry column before its slot.
     */
    private static final @NotNull String QUEUE_ENTRY_NAME = "production.queue-entry-";

    /**
     * Builds {@link StandardProductionSystem} instances.
     */
    public static final class Builder {
        private final int queueCapacity;
        private int queueRefundPercent;
        private boolean capacityHeldWhenQueued;

        /**
         * Creates a {@link Builder} instance for a queue capacity, with the whole cost refunded for a cancelled entry and the capacity held from the
         * start of an entry.
         *
         * @param queueCapacity the number of entries a producer's queue holds, {@code 1} up to {@link StandardProductionSystem#MAXIMUM_QUEUE_CAPACITY}
         * @throws IllegalArgumentException if the number is outside {@code 1} to {@link StandardProductionSystem#MAXIMUM_QUEUE_CAPACITY}
         */
        public Builder(int queueCapacity) {
            this.queueCapacity          = requireQueueCapacity(queueCapacity);
            this.queueRefundPercent     = PERCENT;
            this.capacityHeldWhenQueued = false;
        }

        /**
         * Sets the share of its cost a cancelled queue entry refunds.
         *
         * @param queueRefundPercent the share in percent, {@code 0} up to {@code 100}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
         */
        public @NotNull Builder setQueueRefundPercent(int queueRefundPercent) {
            this.queueRefundPercent = requirePercent(queueRefundPercent);

            return this;
        }

        /**
         * Sets when a queue entry holds the capacity of its unit type: from the enqueue, which requires the owner's free capacity, or from the
         * start of the front entry, which waits until the owner has the capacity.
         *
         * @param capacityHeldWhenQueued {@code true} to hold the capacity from the enqueue, {@code false} from the start
         * @return this instance for chaining
         */
        public @NotNull Builder setCapacityHeldWhenQueued(boolean capacityHeldWhenQueued) {
            this.capacityHeldWhenQueued = capacityHeldWhenQueued;

            return this;
        }

        /**
         * Builds a {@link StandardProductionSystem} instance with these settings.
         *
         * @return the built {@link StandardProductionSystem} instance
         */
        public @NotNull StandardProductionSystem build() {
            return new StandardProductionSystem(this);
        }
    }

    /**
     * Finds the free position of a made unit around the outline of its producer, through the collision system.
     */
    private static final class ProducerPlacement implements UnitPlacement {
        private @Nullable CollisionSystem collision;
        private @Nullable Unit producer;

        private ProducerPlacement() {
            this.collision = null;
            this.producer  = null;
        }

        @Override
        public boolean findFreePosition(@NotNull Unit unit, int x, int y, @NotNull MutablePoint position) {
            return requireAttached(this.collision).findFreePosition(unit, x, y, this.producer, position);
        }
    }

    static {
        List<ColumnKey<IntColumn>> entries = new ArrayList<>(MAXIMUM_QUEUE_CAPACITY);

        for (int slot = 0; slot < MAXIMUM_QUEUE_CAPACITY; slot++) {
            entries.add(ColumnKey.ofInt(QUEUE_ENTRY_NAME + slot, 0, ColumnReset.ON_ALLOCATE));
        }

        QUEUE_ENTRIES = List.copyOf(entries);
    }

    /**
     * Checks a share in percent, {@code 0} up to {@code 100}.
     *
     * @param percent the share
     * @return the share
     * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
     */
    static int requirePercent(int percent) {
        if (percent < 0 || percent > PERCENT) {
            throw Exceptions.newIllegalArgumentException("Invalid share in percent: {0}", percent);
        }

        return percent;
    }

    private static int requireQueueCapacity(int queueCapacity) {
        if (queueCapacity < 1 || queueCapacity > MAXIMUM_QUEUE_CAPACITY) {
            throw Exceptions.newIllegalArgumentException("Invalid queue capacity: {0}", queueCapacity);
        }

        return queueCapacity;
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard production system is not attached.");
        }

        return value;
    }

    private final int queueCapacity;
    private final int queueRefundPercent;
    private final boolean capacityHeldWhenQueued;

    private final @NotNull ProductionWaits waitStarts;

    private @Nullable UnitLifecycle lifecycle;
    private @Nullable ProductionRules rules;

    private @Nullable TypeTable<UnitType> unitTypes;
    private @Nullable TypeRegistry<UnitType> unitRegistry;

    private @Nullable EntityPool<Unit> units;

    private @Nullable EventChannel<ProductionAdvancingEvent> advancing;
    private @Nullable EventChannel<QueueEntryAddedEvent> entryAdded;
    private @Nullable EventChannel<QueueEntryClearedEvent> entryCleared;
    private @Nullable EventChannel<QueueEntryMovedEvent> entryMoved;
    private @Nullable EventChannel<UnitProducedEvent> produced;

    private @Nullable IntColumn lengths;
    private @Nullable BooleanColumn started;
    private @Nullable BooleanColumn waiting;
    private @Nullable IntColumn remainingTimes;
    private final @NotNull IntColumn @NotNull [] entries;

    private @Nullable GameClock clock;
    private final @NotNull ProducerPlacement placement;

    /**
     * Creates a {@link StandardProductionSystem} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    protected StandardProductionSystem(@NotNull Builder builder) {
        this.queueCapacity          = builder.queueCapacity;
        this.queueRefundPercent     = builder.queueRefundPercent;
        this.capacityHeldWhenQueued = builder.capacityHeldWhenQueued;

        this.waitStarts = new ProductionWaits();

        this.lifecycle = null;
        this.rules     = null;

        this.unitTypes    = null;
        this.unitRegistry = null;

        this.units = null;

        this.advancing    = null;
        this.entryAdded   = null;
        this.entryCleared = null;
        this.entryMoved   = null;
        this.produced     = null;

        this.lengths        = null;
        this.started        = null;
        this.waiting        = null;
        this.remainingTimes = null;
        this.entries        = new IntColumn[builder.queueCapacity];

        this.clock     = null;
        this.placement = new ProducerPlacement();
    }

    /**
     * @return {@code true} if an entry holds its capacity from the enqueue, {@code false} if from the start of the front entry
     */
    public boolean isCapacityHeldWhenQueued() {
        return this.capacityHeldWhenQueued;
    }

    /**
     * Returns how many entries a producer's queue holds at most.
     *
     * @param producer the producing unit
     * @return the queue capacity of the settings, the same for every producer
     */
    @Override
    public int getQueueCapacity(@NotNull Unit producer) {
        return this.queueCapacity;
    }

    /**
     * Returns the length of a producer's queue.
     *
     * @param producer the producing unit
     * @return the number of entries in the producer's queue
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getQueueLength(@NotNull Unit producer) {
        return requireAttached(this.lengths).get(producer.getIndex());
    }

    /**
     * Returns the unit type of one queue entry.
     *
     * @param producer the producing unit
     * @param slot     the queue slot, below the queue length
     * @return the unit type
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     * @throws IllegalStateException     if the system is not attached
     */
    @Override
    public @NotNull UnitType getQueuedType(@NotNull Unit producer, int slot) {
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            throw Exceptions.newIndexOutOfBoundsException("No queue entry {0}; the queue holds {1}.", slot, length);
        }

        return requireAttached(this.unitRegistry).get(this.entries[slot].get(producer.getIndex()) - 1);
    }

    /**
     * Checks whether the front entry of a producer's queue has started.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry has started, {@code false} otherwise or for an empty queue
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isQueueStarted(@NotNull Unit producer) {
        return requireAttached(this.started).get(producer.getIndex());
    }

    /**
     * Returns the ticks the front entry of a producer's queue still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} if the front entry has not started or the queue is empty
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getQueueRemainingTime(@NotNull Unit producer) {
        return requireAttached(this.remainingTimes).get(producer.getIndex());
    }

    /**
     * Sets the ticks the started front entry of a producer's queue still needs; the unit is made in the next run of the phase once they reach
     * {@code 0}. Changes nothing for a producer whose front entry has not started.
     *
     * @param producer the producing unit
     * @param time     the remaining ticks, {@code 0} or more
     * @throws IllegalArgumentException if the ticks are negative
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setQueueRemainingTime(@NotNull Unit producer, int time) {
        if (time < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid remaining time of a production queue: {0}", time);
        }

        int index = producer.getIndex();

        if (requireAttached(this.started).get(index)) {
            requireAttached(this.remainingTimes).set(index, time);
        }
    }

    /**
     * Returns the total ticks of the front entry of a producer's queue.
     * <p>
     * The time is the build time of the front entry's unit type, at least one tick.
     *
     * @param producer the producing unit
     * @return the ticks of the front entry, {@code 0} for an empty queue
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getQueueTotalTime(@NotNull Unit producer) {
        return this.getQueueLength(producer) > 0 ? this.getBuildTime(this.getQueuedType(producer, 0)) : 0;
    }

    /**
     * Checks whether the front entry of a producer's queue waits for its owner's capacity before it starts.
     * <p>
     * The front entry waits when it has not started, the capacity is held from the start ({@link Builder#setCapacityHeldWhenQueued} not set),
     * the producer is complete and the owner lacks the capacity of its unit type.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry waits for capacity, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isWaitingForCapacity(@NotNull Unit producer) {
        Player owner = producer.getOwner();
        int index = producer.getIndex();

        if (owner == null || this.capacityHeldWhenQueued || requireAttached(this.lengths).get(index) == 0 ||
            requireAttached(this.started).get(index) || !producer.isComplete()) {
            return false;
        }

        return !requireAttached(this.rules).checkCapacity(owner, this.getQueuedType(producer, 0)).isAllowed();
    }

    /**
     * Returns the producers whose front entry started to wait in the latest tick, for the presentation ({@link ProductionWaitListener}).
     * <p>
     * A front entry starts to wait in the tick its phase first finds the owner lacking the capacity of its unit type; it waits until it starts.
     *
     * @return the waits that started in the latest tick, dropped by the caller once taken
     */
    @Override
    public @NotNull ProductionWaits getWaitStarts() {
        return this.waitStarts;
    }

    /**
     * Returns what training a unit type costs.
     *
     * @param type the unit type
     * @return the cost of the type in the content
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return requireAttached(this.rules).getCost(type);
    }

    /**
     * Returns the capacity of each kind a trained unit of a type uses.
     *
     * @param type the unit type
     * @return the capacity amounts, of the kinds the type uses any of
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
        return requireAttached(this.rules).getCapacityCost(type);
    }


    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: the queue length, start and wait flags, remaining time and one entry column per queue slot of the
     * queue capacity.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, QUEUE_LENGTH);
        registrar.addColumn(Unit.KIND, QUEUE_STARTED);
        registrar.addColumn(Unit.KIND, QUEUE_WAITING);
        registrar.addColumn(Unit.KIND, QUEUE_REMAINING_TIME);

        for (int slot = 0; slot < this.queueCapacity; slot++) {
            registrar.addColumn(Unit.KIND, QUEUE_ENTRIES.get(slot));
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit lifecycle, the production rules of the game ({@link ProductionRules}), the channels of the production events, the unit pool
     * with this system's columns ({@link #declareColumns}) and the collision system.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system or an entry column of its queue capacity
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.lifecycle = game.getUnitLifecycle();
        this.rules     = new ProductionRules(game);

        this.unitTypes    = game.getContent().getTable(UnitType.KIND);
        this.unitRegistry = game.getContent().getDefinition().getTypes(UnitType.KIND);

        this.units = pool;

        this.advancing    = game.getEvents().getChannel(ProductionAdvancingEvent.TYPE);
        this.entryAdded   = game.getEvents().getChannel(QueueEntryAddedEvent.TYPE);
        this.entryCleared = game.getEvents().getChannel(QueueEntryClearedEvent.TYPE);
        this.entryMoved   = game.getEvents().getChannel(QueueEntryMovedEvent.TYPE);
        this.produced     = game.getEvents().getChannel(UnitProducedEvent.TYPE);

        this.lengths        = pool.getColumn(QUEUE_LENGTH);
        this.started        = pool.getColumn(QUEUE_STARTED);
        this.waiting        = pool.getColumn(QUEUE_WAITING);
        this.remainingTimes = pool.getColumn(QUEUE_REMAINING_TIME);

        this.clock = game.getClock();

        this.placement.collision = game.getSystem(CollisionSystem.KEY);

        for (int slot = 0; slot < this.queueCapacity; slot++) {
            this.entries[slot] = pool.getColumn(QUEUE_ENTRIES.get(slot));
        }

        EventBus events = game.getEvents();

        events.addListener(UnitOwnerChangedEvent.TYPE, this::onUnitOwnerChanged);
        events.addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
    }

    /**
     * Checks whether a producer may queue a unit type for its owner, by the rules {@link #enqueueUnit} applies.
     * <p>
     * In this order: the producer has an owner and is complete, the queue has room, the requirement, the cost, and the capacity when it is held
     * from the enqueue.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type) {
        ProductionRules attachedRules = requireAttached(this.rules);
        Player owner = producer.getOwner();

        if (owner == null) {
            return ActionVerdict.NOT_OWNED;
        }

        if (!producer.isComplete()) {
            return ActionVerdict.NOT_COMPLETE;
        }

        if (this.getQueueLength(producer) >= this.queueCapacity) {
            return ActionVerdict.QUEUE_FULL;
        }

        ActionVerdict verdict = attachedRules.checkRequirement(RequirementAction.BUILD_UNIT, type, owner, producer);

        if (verdict.isAllowed()) {
            verdict = attachedRules.checkCost(owner, attachedRules.getCost(type));
        }

        if (verdict.isAllowed() && this.capacityHeldWhenQueued) {
            verdict = attachedRules.checkCapacity(owner, type);
        }

        return verdict;
    }

    /**
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front.
     * <p>
     * An entry that holds its capacity from the start waits when the owner lacks the capacity now; one that holds it from the enqueue never waits.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would not wait, else the verdict of the capacity it would wait for
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type) {
        Player owner = producer.getOwner();

        if (owner == null || this.capacityHeldWhenQueued) {
            return ActionVerdict.ALLOWED;
        }

        return requireAttached(this.rules).checkCapacity(owner, type);
    }

    /**
     * Adds a unit type to make at the end of a producer's queue after checking it ({@link #checkTraining}); its cost is spent at once.
     * <p>
     * With {@link Builder#setCapacityHeldWhenQueued}, the entry holds its capacity at once. The added entry is announced
     * ({@link QueueEntryAddedEvent}).
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was added at the end of the queue, else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict enqueueUnit(@NotNull Unit producer, @NotNull UnitType type) {
        ActionVerdict verdict = this.checkTraining(producer, type);
        Player owner = producer.getOwner();

        if (!verdict.isAllowed() || owner == null) {
            return verdict;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        IntColumn queueLengths = requireAttached(this.lengths);
        int index = producer.getIndex();
        int length = queueLengths.get(index);

        attachedRules.spend(owner, attachedRules.getCost(type));

        if (this.capacityHeldWhenQueued) {
            attachedRules.addCapacityUsed(owner, type, 1);
        }

        this.entries[length].set(index, requireAttached(this.unitTypes).indexOf(type) + 1);
        queueLengths.set(index, length + 1);

        EventChannel<QueueEntryAddedEvent> channel = requireAttached(this.entryAdded);

        if (channel.isListened()) {
            QueueEntryAddedEvent event = channel.prepare();

            event.set(producer, length);
            channel.publish(event);
        }

        return verdict;
    }

    /**
     * Cancels one entry of a producer's queue; the slot is announced ({@link QueueEntryClearedEvent} with {@link ClearCause#CANCELLED}) and the
     * later entries move up, each announced ({@link QueueEntryMovedEvent}).
     * <p>
     * Refunds the queue refund share of the entry's cost and the capacity the entry holds.
     *
     * @param producer the producing unit
     * @param slot     the queue slot
     * @return {@code true} if an entry was cancelled, {@code false} if the slot is empty
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean cancelTraining(@NotNull Unit producer, int slot) {
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            return false;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        UnitType type = this.getQueuedType(producer, slot);
        Player owner = producer.getOwner();
        int index = producer.getIndex();

        if (owner != null) {
            attachedRules.refund(owner, attachedRules.getCost(type), this.queueRefundPercent);

            if (this.holdsCapacity(producer, slot)) {
                attachedRules.addCapacityUsed(owner, type, -1);
            }
        }

        if (slot == 0) {
            requireAttached(this.started).set(index, false);
            requireAttached(this.remainingTimes).set(index, 0);
        }

        this.publishCleared(producer, slot, ClearCause.CANCELLED);
        this.removeEntry(producer, slot);

        return true;
    }

    /**
     * Ends the queue of the unit without announcing the emptied slots; the capacity its entries hold is given back and their spent cost is lost.
     *
     * @param event the event of the removed unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitRemoved(@NotNull UnitRemovedEvent event) {
        Unit unit = event.getUnit();
        IntColumn queueLengths = requireAttached(this.lengths);
        Player owner = unit.getOwner();
        int index = unit.getIndex();
        int length = queueLengths.get(index);

        if (owner != null) {
            this.addHeldCapacity(unit, owner, -1);
        }

        for (int slot = 0; slot < length; slot++) {
            this.entries[slot].set(index, NONE);
        }

        queueLengths.set(index, 0);
        requireAttached(this.started).set(index, false);
        requireAttached(this.remainingTimes).set(index, 0);
    }

    /**
     * Moves the capacity the unit's queue entries hold from the previous owner to the new one; the queue goes on. A unit without owner holds none.
     *
     * @param event the event of the unit with its new owner
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitOwnerChanged(@NotNull UnitOwnerChangedEvent event) {
        Unit unit = event.getUnit();
        Player previousOwner = event.getPreviousOwner();
        Player owner = unit.getOwner();

        if (previousOwner != null) {
            this.addHeldCapacity(unit, previousOwner, -1);
        }

        if (owner != null) {
            this.addHeldCapacity(unit, owner, 1);
        }
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Advances the queue of every unit on the map that is not under construction, in pool order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);
        Unit producer = pool.getFirstUsed();

        while (producer != null) {
            Unit next = pool.getNextUsed(producer);

            if (producer.isInWorld() && producer.getLifecycleState() != UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.updateQueue(producer);
            }

            producer = next;
        }
    }

    /**
     * Marks the front entry of a producer waiting and records the start of the wait, once per wait.
     */
    private void startWaiting(@NotNull Unit producer, @NotNull ActionVerdict verdict) {
        BooleanColumn waitingEntries = requireAttached(this.waiting);

        if (waitingEntries.get(producer.getIndex())) {
            return;
        }

        waitingEntries.set(producer.getIndex(), true);
        this.waitStarts.record(requireAttached(this.clock).getTick(), producer, verdict);
    }

    private void updateQueue(@NotNull Unit producer) {
        int index = producer.getIndex();
        Player owner = producer.getOwner();
        BooleanColumn waitingEntries = requireAttached(this.waiting);

        if (owner == null || requireAttached(this.lengths).get(index) == 0) {
            waitingEntries.set(index, false);

            return;
        }

        int amount = this.askAdvance(producer);

        if (amount < 0) {
            return;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        BooleanColumn startedEntries = requireAttached(this.started);
        IntColumn remaining = requireAttached(this.remainingTimes);
        UnitType type = this.getQueuedType(producer, 0);

        if (!startedEntries.get(index)) {
            if (!this.capacityHeldWhenQueued) {
                ActionVerdict capacity = attachedRules.checkCapacity(owner, type);

                if (!capacity.isAllowed()) {
                    this.startWaiting(producer, capacity);

                    return;
                }

                attachedRules.addCapacityUsed(owner, type, 1);
            }

            startedEntries.set(index, true);
            waitingEntries.set(index, false);
            remaining.set(index, this.getBuildTime(type));
        }

        remaining.set(index, Math.max(0, remaining.get(index) - amount));

        if (remaining.get(index) != 0) {
            return;
        }

        Unit unit = this.spawnQueuedUnit(producer, owner, type);

        if (unit == null) {
            return;
        }

        EventChannel<UnitProducedEvent> channel = requireAttached(this.produced);

        startedEntries.set(index, false);

        this.publishCleared(producer, 0, ClearCause.PRODUCED);
        this.removeEntry(producer, 0);

        if (channel.isListened()) {
            UnitProducedEvent event = channel.prepare();

            event.set(producer, unit);
            channel.publish(event);
        }
    }

    /**
     * Asks the listeners how many ticks the queue of a producer advances by; one tick without an enabled listener.
     *
     * @return the ticks, or {@code -1} if a listener holds the queue
     */
    private int askAdvance(@NotNull Unit producer) {
        EventChannel<ProductionAdvancingEvent> channel = requireAttached(this.advancing);

        if (!channel.isListened()) {
            return 1;
        }

        ProductionAdvancingEvent event = channel.prepare();

        event.reset(producer, 1);
        channel.publish(event);

        return event.isCancelled() ? -1 : event.getAmount();
    }

    /**
     * Spawns and completes the unit of a queue's front entry at the free position the collision system finds around the producer; the capacity
     * the entry held passes to the unit.
     */
    private @Nullable Unit spawnQueuedUnit(@NotNull Unit producer, @NotNull Player owner, @NotNull UnitType type) {
        UnitLifecycle attachedLifecycle = requireAttached(this.lifecycle);

        this.placement.producer = producer;

        Unit unit = attachedLifecycle.spawn(owner, type, producer.getPositionX(), producer.getPositionY(), this.placement);

        this.placement.producer = null;

        if (unit == null) {
            return null;
        }

        requireAttached(this.rules).addCapacityUsed(owner, type, -1);
        attachedLifecycle.complete(unit);

        return unit;
    }

    private void publishCleared(@NotNull Unit producer, int slot, @NotNull ClearCause cause) {
        EventChannel<QueueEntryClearedEvent> channel = requireAttached(this.entryCleared);

        if (channel.isListened()) {
            QueueEntryClearedEvent event = channel.prepare();

            event.set(producer, slot, cause);
            channel.publish(event);
        }
    }

    private void removeEntry(@NotNull Unit producer, int slot) {
        IntColumn queueLengths = requireAttached(this.lengths);
        EventChannel<QueueEntryMovedEvent> channel = requireAttached(this.entryMoved);
        int index = producer.getIndex();
        int length = queueLengths.get(index);

        for (int moved = slot + 1; moved < length; moved++) {
            this.entries[moved - 1].set(index, this.entries[moved].get(index));

            if (channel.isListened()) {
                QueueEntryMovedEvent event = channel.prepare();

                event.set(producer, moved - 1, moved);
                channel.publish(event);
            }
        }

        this.entries[length - 1].set(index, NONE);
        queueLengths.set(index, length - 1);
    }

    /**
     * Checks whether a queue entry holds the capacity of its unit type: every entry when the capacity is held when queued, else a started front
     * entry.
     */
    private boolean holdsCapacity(@NotNull Unit producer, int slot) {
        return this.capacityHeldWhenQueued || slot == 0 && requireAttached(this.started).get(producer.getIndex());
    }

    /**
     * Adds the capacity of every queue entry of a producer that holds its capacity to a player, or takes it away with a negative count.
     */
    private void addHeldCapacity(@NotNull Unit producer, @NotNull Player player, int count) {
        int length = requireAttached(this.lengths).get(producer.getIndex());

        for (int slot = 0; slot < length; slot++) {
            if (this.holdsCapacity(producer, slot)) {
                requireAttached(this.rules).addCapacityUsed(player, this.getQueuedType(producer, slot), count);
            }
        }
    }

    /**
     * Returns the ticks an entry of a unit type takes: the type's build time, at least one tick.
     */
    private int getBuildTime(@NotNull UnitType type) {
        return Math.max(MINIMUM_TIME, requireAttached(this.unitTypes).get(UnitProperties.BUILD_TIME, type));
    }
}
