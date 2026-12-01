package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TechProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UpgradeProperties;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.FootprintProperty;
import org.fogofwarlabs.sc4j.engine.content.table.*;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitAccountingUtils;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.movement.MotionModel;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.UnitLayerRules;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.RuleSet;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Trains units in a queue of each producer and researches techs and upgrades: the engine default {@link ProductionSystem}. A mod registers it
 * under {@link ProductionSystem#KEY} and as a tick phase and uses {@link #createUnit} for the units its map places; the system declares its unit
 * columns ({@link #declareColumns}).
 * {@snippet :
 * builder.useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(5).setRallyOrder(move).build())
 *        .addTickPhase(ProductionSystem.KEY, production -> (StandardProductionSystem) production);
 *}
 * <p>
 * A producer queues up to the queue capacity the mod declares ({@link Builder#Builder(int)}) unit types, one entry column each. An entry is accepted when the producer has an owner and is not under
 * construction, the queue has room, the requirement system (if the game has one) allows {@link RequirementAction#BUILD_UNIT} for the owner and the
 * producer, and the owner holds the whole cost of the unit type in every resource kind; the cost is spent at once. The capacity the unit type uses
 * ({@link UnitProperties#CAPACITY_USED}; the free capacity of each kind, if the game has an economy system, {@link EconomySystem#hasCapacityFor}) is
 * held from the start of the front entry, which waits until the owner has it; with {@link Builder#setCapacityHeldWhenQueued} it is held from the
 * enqueue instead, which the owner must have then. The front entry takes the build time of the unit type, at least one tick; then the unit is created
 * next to the producer ({@link #createUnit}), the slot is announced ({@link ProductionSystem#QUEUE_SLOT_CLEARED}) and the next entry moves up. A unit
 * that finds no free position waits a tick. A producer with a rally point ({@link #setRallyPoint}) sends each unit it makes there with the rally
 * order of the settings ({@link Builder#setRallyOrder}), if there is one. The animation programs the phase starts run with the phase instruction
 * limit of the settings ({@link Builder#setPhaseInstructionLimit}). Cancelling an entry refunds the refund share of its cost
 * ({@link Builder#setQueueRefundPercent}, the whole cost unless the mod sets a share) and the capacity it holds; each later entry moves up one slot
 * ({@link ProductionSystem#QUEUE_SLOT_MOVED}). A producer that leaves the game ({@link #clearProduction}) gives back the capacity its entries hold;
 * their cost is lost.
 * <p>
 * A research runs at most one at a time per producer, techs and upgrades alike, besides the queue: it needs the requirement system's
 * {@link RequirementAction#RESEARCH_TECH} or {@link RequirementAction#RESEARCH_UPGRADE} (without one: a tech not researched yet, an upgrade below its
 * maximum level), costs the tech's cost or the upgrade's cost of the next level ({@link UpgradeProperties#COST}), and takes the research time or the
 * upgrade's time of the next level ({@link UpgradeProperties#TIME}). A finished tech is researched for the owner, a finished upgrade one level
 * higher.
 * <p>
 * Workers construct buildings ({@link #orderConstruction}, {@link BuildBehavior}). A building's footprint is the block of cells of its type's
 * footprint ({@link UnitProperties#FOOTPRINT}) on the tile grid of the terrain of the settings ({@link Builder#setTerrain}), centered on its position
 * (its collision bounds without a terrain or when the type has no footprint); it can be placed where every tile under it is buildable on the terrain
 * and no unit that cannot be pushed aside (an obstacle, {@link UnitLayerRules#isObstacle}, or an immovable unit) overlaps it. Placing a building
 * ({@link #placeBuilding}) needs the requirement system's {@link RequirementAction#BUILD_UNIT} with the worker as actor, the capacity and the whole
 * cost, which is spent at once; the building then stands under construction for its build time with a share of its hit points
 * ({@link Builder#setConstructionStartPercent}, the full hit points unless the mod sets a share) that grows each tick to the full hit points. Under
 * construction it counts towards its owner's unit count but neither towards the completed count nor the capacity it provides, and it neither queues
 * nor researches; when the time has passed it is complete, gets its idle order and is announced as completed. Cancelling a construction
 * ({@link #cancelConstruction}) refunds a share of the cost ({@link Builder#setConstructionRefundPercent}, the whole cost unless the mod sets a
 * share) and takes the building out of the game.
 * <p>
 * Determinism contract: the phase visits the producers in unit slot order, each tick first the queue, then the research; the system draws no
 * random value and allocates nothing after it is attached. Its state is in its unit columns, which the unit pool mixes into the state hash.
 */
public final class StandardProductionSystem implements ProductionSystem, TickPhase {
    /**
     * The largest number of entries a producer's queue can hold.
     */
    public static final int MAXIMUM_QUEUE_CAPACITY = 16;
    /**
     * The unit column holding the number of entries of a producer's queue.
     */
    public static final @NotNull ColumnKey<IntColumn> QUEUE_LENGTH = ColumnKey.ofInt("production.queue-length", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding whether the front entry of a producer's queue has started.
     */
    public static final @NotNull ColumnKey<BooleanColumn> QUEUE_STARTED = ColumnKey.ofBoolean("production.queue-started", false,
                                                                                              ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the ticks the front entry of a producer's queue still needs.
     */
    public static final @NotNull ColumnKey<IntColumn> QUEUE_REMAINING_TIME = ColumnKey.ofInt("production.queue-remaining-time", 0,
                                                                                             ColumnReset.ON_ALLOCATE);
    /**
     * The unit columns holding the unit type index of each queue entry plus one, {@code 0} for an empty slot, one per slot up to
     * {@link #MAXIMUM_QUEUE_CAPACITY}; a game adds those of its queue capacity.
     */
    public static final @NotNull List<@NotNull ColumnKey<IntColumn>> QUEUE_ENTRIES;
    /**
     * The unit column holding the tech index of a producer's research plus one, {@code 0} for none.
     */
    public static final @NotNull ColumnKey<IntColumn> RESEARCH_TECH = ColumnKey.ofInt("production.research-tech", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the upgrade index of a producer's research plus one, {@code 0} for none.
     */
    public static final @NotNull ColumnKey<IntColumn> RESEARCH_UPGRADE = ColumnKey.ofInt("production.research-upgrade", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the ticks a producer's research still needs.
     */
    public static final @NotNull ColumnKey<IntColumn> RESEARCH_REMAINING_TIME = ColumnKey.ofInt("production.research-remaining-time", 0,
                                                                                                ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding whether a producer has a rally point.
     */
    public static final @NotNull ColumnKey<BooleanColumn> RALLY_POINT_SET = ColumnKey.ofBoolean("production.rally-point-set", false,
                                                                                                ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the x coordinate of a producer's rally point.
     */
    public static final @NotNull ColumnKey<IntColumn> RALLY_POINT_X = ColumnKey.ofInt("production.rally-point-x", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the y coordinate of a producer's rally point.
     */
    public static final @NotNull ColumnKey<IntColumn> RALLY_POINT_Y = ColumnKey.ofInt("production.rally-point-y", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the ticks a building under construction still needs, {@code 0} for a complete unit.
     */
    public static final @NotNull ColumnKey<IntColumn> CONSTRUCTION_REMAINING_TIME = ColumnKey.ofInt("production.construction-remaining-time", 0,
                                                                                                    ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the unit type index plus one of the building a worker is ordered to construct, {@code 0} for none.
     */
    public static final @NotNull ColumnKey<IntColumn> CONSTRUCTION_TYPE = ColumnKey.ofInt("production.construction-type", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the reference to the building a worker constructs.
     */
    public static final @NotNull ColumnKey<EntityRefColumn<Unit>> CONSTRUCTED_BUILDING = EntityRefColumn.key("production.constructed-building",
                                                                                                            Unit.KIND, ColumnReset.ON_ALLOCATE);
    /**
     * The smallest number of ticks a production entry or research takes.
     */
    private static final int MINIMUM_TIME = 1;
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;
    /**
     * The divisor that gives the half of a footprint.
     */
    private static final int HALF = 2;
    /**
     * The column value of no unit type, tech, upgrade or handle.
     */
    private static final int NONE = 0;
    /**
     * The name of a queue entry column before its slot.
     */
    private static final @NotNull String QUEUE_ENTRY_NAME = "production.queue-entry-";

    /**
     * Builds {@link StandardProductionSystem} instances: the settings of the production rules.
     */
    public static final class Builder {
        private @Nullable OrderType rallyOrder;
        private @Nullable OrderType buildOrder;
        private @Nullable TerrainGrid terrain;
        private final int queueCapacity;
        private int queueRefundPercent;
        private boolean capacityHeldWhenQueued;
        private int constructionRefundPercent;
        private int constructionStartPercent;
        private int phaseInstructionLimit;

        /**
         * Creates a {@link Builder} instance for a queue capacity, without rally order, build order and terrain, with the neutral shares (a
         * cancelled entry or construction refunds the whole cost, a building starts its construction with its full hit points), the capacity
         * held from the start of an entry and the phase instruction limit {@code 0}.
         *
         * @param queueCapacity the number of entries a producer's queue holds, {@code 1} up to {@link StandardProductionSystem#MAXIMUM_QUEUE_CAPACITY}
         * @throws IllegalArgumentException if the number is outside {@code 1} to {@link StandardProductionSystem#MAXIMUM_QUEUE_CAPACITY}
         */
        public Builder(int queueCapacity) {
            this.rallyOrder                = null;
            this.buildOrder                = null;
            this.terrain                   = null;
            this.queueCapacity             = requireQueueCapacity(queueCapacity);
            this.queueRefundPercent        = PERCENT;
            this.capacityHeldWhenQueued      = false;
            this.constructionRefundPercent = PERCENT;
            this.constructionStartPercent  = PERCENT;
            this.phaseInstructionLimit     = 0;
        }

        /**
         * Sets the order a unit gets towards its producer's rally point when it is made.
         *
         * @param rallyOrder the order type, or {@code null} to send no unit to a rally point
         * @return this instance for chaining
         */
        public @NotNull Builder setRallyOrder(@Nullable OrderType rallyOrder) {
            this.rallyOrder = rallyOrder;

            return this;
        }

        /**
         * Sets the order a worker gets to construct a building ({@link StandardProductionSystem#orderConstruction}).
         *
         * @param buildOrder the order type, or {@code null} if workers do not construct
         * @return this instance for chaining
         */
        public @NotNull Builder setBuildOrder(@Nullable OrderType buildOrder) {
            this.buildOrder = buildOrder;

            return this;
        }

        /**
         * Sets the terrain whose buildable tiles buildings are placed on.
         *
         * @param terrain the terrain, or {@code null} to place buildings anywhere free of units
         * @return this instance for chaining
         */
        public @NotNull Builder setTerrain(@Nullable TerrainGrid terrain) {
            this.terrain = terrain;

            return this;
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
         * Sets when a queue entry holds the capacity of its unit type: from the enqueue, which the owner's free capacity must allow then, or from
         * the start of the front entry, which waits until the owner has the capacity.
         *
         * @param capacityHeldWhenQueued {@code true} to hold the capacity from the enqueue, {@code false} from the start
         * @return this instance for chaining
         */
        public @NotNull Builder setCapacityHeldWhenQueued(boolean capacityHeldWhenQueued) {
            this.capacityHeldWhenQueued = capacityHeldWhenQueued;

            return this;
        }

        /**
         * Sets the share of its cost a cancelled construction refunds.
         *
         * @param constructionRefundPercent the share in percent, {@code 0} up to {@code 100}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
         */
        public @NotNull Builder setConstructionRefundPercent(int constructionRefundPercent) {
            this.constructionRefundPercent = requirePercent(constructionRefundPercent);

            return this;
        }

        /**
         * Sets the share of its hit points a building starts its construction with.
         *
         * @param constructionStartPercent the share in percent, {@code 0} up to {@code 100}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
         */
        public @NotNull Builder setConstructionStartPercent(int constructionStartPercent) {
            this.constructionStartPercent = requirePercent(constructionStartPercent);

            return this;
        }

        /**
         * Sets the instruction limit of each animation program run the phase starts: when a construction completes, when a queue makes a unit
         * and when that unit gets its rally order.
         *
         * @param phaseInstructionLimit the instruction limit
         * @return this instance for chaining
         */
        public @NotNull Builder setPhaseInstructionLimit(int phaseInstructionLimit) {
            this.phaseInstructionLimit = phaseInstructionLimit;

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

    static {
        List<ColumnKey<IntColumn>> entries = new ArrayList<>(MAXIMUM_QUEUE_CAPACITY);

        for (int slot = 0; slot < MAXIMUM_QUEUE_CAPACITY; slot++) {
            entries.add(ColumnKey.ofInt(QUEUE_ENTRY_NAME + slot, 0, ColumnReset.ON_ALLOCATE));
        }

        QUEUE_ENTRIES = List.copyOf(entries);
    }

    private static int requirePercent(int percent) {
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

    private final @Nullable OrderType rallyOrder;
    private final @Nullable OrderType buildOrder;
    private final @Nullable TerrainGrid terrain;
    private final int queueCapacity;
    private final int queueRefundPercent;
    private final boolean capacityHeldWhenQueued;
    private final int constructionRefundPercent;
    private final int constructionStartPercent;
    private final int phaseInstructionLimit;

    private final @NotNull MutablePoint freePosition;
    private final @NotNull IntColumn @NotNull [] entries;
    private final @NotNull UnitFilter placementFilter;
    private final @NotNull UnitList placementBlockers;

    private int @NotNull [] cost;

    private @Nullable Game game;
    private @Nullable GameContent content;
    private @Nullable RuleSet rules;
    private @Nullable StatQuery<UnitType> statQuery;
    private @Nullable UnitLayerRules layerRules;
    private @Nullable EntityPool<Unit> units;
    private @Nullable List<@NotNull ResourceKind> resourceKinds;
    private @Nullable HookList<QueueSlotClearedHook> slotClearedHooks;
    private @Nullable HookList<QueueSlotMovedHook> slotMovedHooks;
    private @Nullable IntColumn lengths;
    private @Nullable BooleanColumn started;
    private @Nullable IntColumn remainingTimes;
    private @Nullable IntColumn researchTechs;
    private @Nullable IntColumn researchUpgrades;
    private @Nullable IntColumn researchRemainingTimes;
    private @Nullable BooleanColumn rallyPointsSet;
    private @Nullable IntColumn rallyPointsX;
    private @Nullable IntColumn rallyPointsY;
    private @Nullable IntColumn constructionRemainingTimes;
    private @Nullable IntColumn constructionTypes;
    private @Nullable EntityRefColumn<Unit> constructedBuildings;

    private @Nullable MovementSystem movement;
    private @Nullable CombatSystem combat;

    private StandardProductionSystem(@NotNull Builder builder) {
        this.rallyOrder                = builder.rallyOrder;
        this.buildOrder                = builder.buildOrder;
        this.terrain                   = builder.terrain;
        this.queueCapacity             = builder.queueCapacity;
        this.queueRefundPercent        = builder.queueRefundPercent;
        this.capacityHeldWhenQueued      = builder.capacityHeldWhenQueued;
        this.constructionRefundPercent = builder.constructionRefundPercent;
        this.constructionStartPercent  = builder.constructionStartPercent;
        this.phaseInstructionLimit     = builder.phaseInstructionLimit;

        this.freePosition      = new MutablePoint();
        this.entries           = new IntColumn[builder.queueCapacity];
        this.placementFilter   = this::isPlacementBlocker;
        this.placementBlockers = new UnitList(1);

        this.cost = new int[0];

        this.game                       = null;
        this.content                    = null;
        this.rules                      = null;
        this.statQuery                  = null;
        this.layerRules                 = null;
        this.units                      = null;
        this.resourceKinds              = null;
        this.slotClearedHooks           = null;
        this.slotMovedHooks             = null;
        this.lengths                    = null;
        this.started                    = null;
        this.remainingTimes             = null;
        this.researchTechs              = null;
        this.researchUpgrades           = null;
        this.researchRemainingTimes     = null;
        this.rallyPointsSet             = null;
        this.rallyPointsX               = null;
        this.rallyPointsY               = null;
        this.constructionRemainingTimes = null;
        this.constructionTypes          = null;
        this.constructedBuildings       = null;

        this.movement = null;
        this.combat   = null;
    }

    /**
     * @return the terrain buildings are placed on, or {@code null} if buildings are placed anywhere free of units
     */
    public @Nullable TerrainGrid getTerrain() {
        return this.terrain;
    }

    /**
     * @return the number of entries a producer's queue holds
     */
    public int getQueueCapacity() {
        return this.queueCapacity;
    }

    /**
     * Checks whether a queue entry holds its capacity from the enqueue, which then refuses an entry without free capacity, or from the start of the
     * front entry.
     *
     * @return {@code true} if an entry holds its capacity from the enqueue, {@code false} if from the start of the front entry
     */
    public boolean isCapacityHeldWhenQueued() {
        return this.capacityHeldWhenQueued;
    }


    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the unit columns of this system: the queue length, start flag, remaining time and one entry column per queue slot of the queue
     * capacity, the research, the rally point and the construction state.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, QUEUE_LENGTH);
        registrar.addColumn(Unit.KIND, QUEUE_STARTED);
        registrar.addColumn(Unit.KIND, QUEUE_REMAINING_TIME);

        for (int slot = 0; slot < this.queueCapacity; slot++) {
            registrar.addColumn(Unit.KIND, QUEUE_ENTRIES.get(slot));
        }

        for (ColumnKey<?> key : List.of(RESEARCH_TECH, RESEARCH_UPGRADE, RESEARCH_REMAINING_TIME, RALLY_POINT_SET, RALLY_POINT_X, RALLY_POINT_Y,
                                        CONSTRUCTION_REMAINING_TIME, CONSTRUCTION_TYPE, CONSTRUCTED_BUILDING)) {
            registrar.addColumn(Unit.KIND, key);
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the content, the resource kinds, the queue hooks, the unit pool with this system's columns ({@link #declareColumns}) and the
     * movement and combat systems if the game has them.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system or an entry column of its queue capacity
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.game                       = game;
        this.content                    = game.getContent();
        this.rules                      = game.getContent().getDefinition().getRules();
        this.statQuery                  = new StatQuery<>(game.getContent());
        this.layerRules                 = new UnitLayerRules(game.getContent());
        this.units                      = pool;
        this.resourceKinds              = game.getContent().getDefinition().getTypes(ResourceKind.KIND).getTypes();
        this.cost                       = new int[this.resourceKinds.size()];
        this.slotClearedHooks           = game.getHooks(QUEUE_SLOT_CLEARED);
        this.slotMovedHooks             = game.getHooks(QUEUE_SLOT_MOVED);
        this.lengths                    = pool.getColumn(QUEUE_LENGTH);
        this.started                    = pool.getColumn(QUEUE_STARTED);
        this.remainingTimes             = pool.getColumn(QUEUE_REMAINING_TIME);
        this.researchTechs              = pool.getColumn(RESEARCH_TECH);
        this.researchUpgrades           = pool.getColumn(RESEARCH_UPGRADE);
        this.researchRemainingTimes     = pool.getColumn(RESEARCH_REMAINING_TIME);
        this.rallyPointsSet             = pool.getColumn(RALLY_POINT_SET);
        this.rallyPointsX               = pool.getColumn(RALLY_POINT_X);
        this.rallyPointsY               = pool.getColumn(RALLY_POINT_Y);
        this.constructionRemainingTimes = pool.getColumn(CONSTRUCTION_REMAINING_TIME);
        this.constructionTypes          = pool.getColumn(CONSTRUCTION_TYPE);
        this.constructedBuildings       = pool.getColumn(CONSTRUCTED_BUILDING);

        this.movement = game.findSystem(MovementSystem.KEY);
        this.combat   = game.findSystem(CombatSystem.KEY);

        for (int slot = 0; slot < this.queueCapacity; slot++) {
            this.entries[slot] = pool.getColumn(QUEUE_ENTRIES.get(slot));
        }
    }

    /**
     * Adds a unit to train, build or morph at the end of a producer's queue after testing its cost; the cost is spent now or when the entry
     * starts, as the implementation documents.
     * <p>
     * The standard queue also refuses an entry the requirement system does not allow or of a producer under construction, and spends the cost
     * now; with the capacity held when queued it also refuses an entry whose capacity the owner lacks, and holds it now.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return the queue slot of the new entry, or {@code -1} if the queue is full or the cost cannot be paid
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int enqueueUnit(@NotNull Unit producer, @NotNull UnitType type) {
        IntColumn queueLengths = requireAttached(this.lengths);
        Player owner = producer.getOwner();
        int index = producer.getIndex();
        int length = queueLengths.get(index);

        if (owner == null || length >= this.queueCapacity || this.isUnderConstruction(producer) ||
            !this.isAllowed(RequirementAction.BUILD_UNIT, type, owner, producer)) {
            return -1;
        }

        if (this.capacityHeldWhenQueued && !this.hasCapacity(owner, type)) {
            return -1;
        }

        this.fillUnitCost(type);

        if (!this.spendCost(owner)) {
            return -1;
        }

        if (this.capacityHeldWhenQueued) {
            this.addCapacityUsed(owner, type, 1);
        }

        this.entries[length].set(index, requireAttached(this.content).getTable(UnitType.KIND).indexOf(type) + 1);
        queueLengths.set(index, length + 1);

        return length;
    }

    /**
     * Starts researching a tech at a producer after testing and spending its cost.
     *
     * @param producer         the producing unit
     * @param type             the tech
     * @param instructionLimit the instruction limit of each animation program run the start starts
     * @return {@code true} if the research started, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean startResearch(@NotNull Unit producer, @NotNull TechType type, int instructionLimit) {
        GameContent attachedContent = requireAttached(this.content);
        Player owner = producer.getOwner();

        if (owner == null || this.isResearching(producer) || this.isUnderConstruction(producer) ||
            !this.isAllowed(RequirementAction.RESEARCH_TECH, type, owner, producer)) {
            return false;
        }

        boolean researched = attachedContent.getPlayerTable(TechType.KIND).get(PlayerProperties.TECH_RESEARCHED, owner, type);

        if (!requireAttached(this.game).hasSystem(RequirementSystem.KEY) && researched) {
            return false;
        }

        TypeTable<TechType> techs = attachedContent.getTable(TechType.KIND);
        List<ResourceKind> kinds = requireAttached(this.resourceKinds);

        for (int kind = 0; kind < kinds.size(); kind++) {
            this.cost[kind] = techs.get(TechProperties.COST, type, kinds.get(kind));
        }

        if (!this.spendCost(owner)) {
            return false;
        }

        requireAttached(this.researchTechs).set(producer.getIndex(), requireAttached(this.content).getTable(TechType.KIND).indexOf(type) + 1);
        requireAttached(this.researchRemainingTimes).set(producer.getIndex(), Math.max(MINIMUM_TIME, techs.get(TechProperties.RESEARCH_TIME, type)));

        return true;
    }

    /**
     * Starts the next level of an upgrade at a producer after testing and spending its cost.
     *
     * @param producer         the producing unit
     * @param type             the upgrade
     * @param instructionLimit the instruction limit of each animation program run the start starts
     * @return {@code true} if the upgrade started, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean startUpgrade(@NotNull Unit producer, @NotNull UpgradeType type, int instructionLimit) {
        GameContent attachedContent = requireAttached(this.content);
        TypeTable<UpgradeType> upgrades = attachedContent.getTable(UpgradeType.KIND);
        Player owner = producer.getOwner();

        if (owner == null || this.isResearching(producer) || this.isUnderConstruction(producer) ||
            !this.isAllowed(RequirementAction.RESEARCH_UPGRADE, type, owner, producer)) {
            return false;
        }

        int level = attachedContent.getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, owner, type);

        if (!requireAttached(this.game).hasSystem(RequirementSystem.KEY) && level >= upgrades.get(UpgradeProperties.MAXIMUM_LEVEL, type)) {
            return false;
        }

        List<ResourceKind> kinds = requireAttached(this.resourceKinds);
        LevelCost levelCost = upgrades.get(UpgradeProperties.COST, type);

        for (int kind = 0; kind < kinds.size(); kind++) {
            this.cost[kind] = levelCost.getAmount(kinds.get(kind), level + 1);
        }

        if (!this.spendCost(owner)) {
            return false;
        }

        int time = upgrades.get(UpgradeProperties.TIME, type).getValue(level + 1);

        requireAttached(this.researchUpgrades).set(producer.getIndex(), requireAttached(this.content).getTable(UpgradeType.KIND).indexOf(type) + 1);
        requireAttached(this.researchRemainingTimes).set(producer.getIndex(), Math.max(MINIMUM_TIME, time));

        return true;
    }

    /**
     * Cancels one entry of a producer's queue; the later entries move up.
     * <p>
     * The standard queue refunds the queue refund share of the entry's cost and the capacity the entry holds.
     *
     * @param producer         the producing unit
     * @param slot             the queue slot
     * @param instructionLimit the instruction limit of each animation program run the cancellation starts
     * @return {@code true} if an entry was cancelled, {@code false} if the slot is empty
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean cancel(@NotNull Unit producer, int slot, int instructionLimit) {
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            return false;
        }

        UnitType type = this.getQueuedType(producer, slot);
        Player owner = producer.getOwner();
        int index = producer.getIndex();

        if (owner != null) {
            this.fillUnitCost(type);
            this.refundCost(owner, this.queueRefundPercent);

            if (this.holdsCapacity(producer, slot)) {
                this.addCapacityUsed(owner, type, -1);
            }
        }

        if (slot == 0) {
            requireAttached(this.started).set(index, false);
            requireAttached(this.remainingTimes).set(index, 0);
        }

        this.removeEntry(producer, slot);

        return true;
    }

    /**
     * Clears the production of a producer that leaves the game, before its counts and capacity leave its owner: the queue and the research end,
     * the capacity the queue entries hold is given back, and their spent cost is lost. The default has nothing to clear.
     * <p>
     * The standard system clears the queue, its front entry's time and the research without announcing the emptied slots.
     *
     * @param producer the producing unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void clearProduction(@NotNull Unit producer) {
        IntColumn queueLengths = requireAttached(this.lengths);
        Player owner = producer.getOwner();
        int index = producer.getIndex();
        int length = queueLengths.get(index);

        for (int slot = 0; slot < length; slot++) {
            if (owner != null && this.holdsCapacity(producer, slot)) {
                this.addCapacityUsed(owner, this.getQueuedType(producer, slot), -1);
            }
        }

        for (int slot = 0; slot < length; slot++) {
            this.entries[slot].set(index, NONE);
        }

        queueLengths.set(index, 0);
        requireAttached(this.started).set(index, false);
        requireAttached(this.remainingTimes).set(index, 0);
        requireAttached(this.researchTechs).set(index, NONE);
        requireAttached(this.researchUpgrades).set(index, NONE);
        requireAttached(this.researchRemainingTimes).set(index, 0);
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

        return this.getUnitTypes().get(this.entries[slot].get(producer.getIndex()) - 1);
    }

    /**
     * Returns the ticks the front entry of a producer's queue still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, or {@code 0} if the front entry has not started or the queue is empty
     * @throws IllegalStateException if the system is not attached
     */
    public int getRemainingTime(@NotNull Unit producer) {
        return requireAttached(this.remainingTimes).get(producer.getIndex());
    }

    /**
     * @param producer the producing unit
     * @return {@code true} if the front entry of the producer's queue has started, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean isQueueStarted(@NotNull Unit producer) {
        return requireAttached(this.started).get(producer.getIndex());
    }

    /**
     * Checks whether the front entry of a producer's queue waits for its owner's capacity: it has not started, the capacity is held from the
     * start ({@link Builder#setCapacityHeldWhenQueued} not set) and the owner lacks the capacity of its unit type now. Reads the state only.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry waits for capacity, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean isWaitingForCapacity(@NotNull Unit producer) {
        Player owner = producer.getOwner();
        int index = producer.getIndex();

        if (owner == null || this.capacityHeldWhenQueued || requireAttached(this.lengths).get(index) == 0 ||
            requireAttached(this.started).get(index) || this.isUnderConstruction(producer)) {
            return false;
        }

        return !this.hasCapacity(owner, this.getQueuedType(producer, 0));
    }

    /**
     * @param producer the producing unit
     * @return {@code true} if the producer researches a tech or an upgrade, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean isResearching(@NotNull Unit producer) {
        int index = producer.getIndex();

        return requireAttached(this.researchTechs).get(index) != NONE || requireAttached(this.researchUpgrades).get(index) != NONE;
    }

    /**
     * Sets the rally point of a producer: the units it makes from now on are sent there with the rally order.
     *
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point in pixels
     * @param y        the y coordinate of the rally point in pixels
     * @throws IllegalStateException if the system is not attached
     */
    public void setRallyPoint(@NotNull Unit producer, int x, int y) {
        int index = producer.getIndex();

        requireAttached(this.rallyPointsSet).set(index, true);
        requireAttached(this.rallyPointsX).set(index, x);
        requireAttached(this.rallyPointsY).set(index, y);
    }

    /**
     * Removes the rally point of a producer: the units it makes stay where they appear.
     *
     * @param producer the producing unit
     * @throws IllegalStateException if the system is not attached
     */
    public void clearRallyPoint(@NotNull Unit producer) {
        requireAttached(this.rallyPointsSet).set(producer.getIndex(), false);
    }

    /**
     * Reads the rally point of a producer.
     *
     * @param producer the producing unit
     * @param point    receives the rally point
     * @return {@code true} if the producer has a rally point and it was written, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean getRallyPoint(@NotNull Unit producer, @NotNull MutablePoint point) {
        int index = producer.getIndex();

        if (!requireAttached(this.rallyPointsSet).get(index)) {
            return false;
        }

        point.set(requireAttached(this.rallyPointsX).get(index), requireAttached(this.rallyPointsY).get(index));

        return true;
    }

    /**
     * Creates a completed unit of a type for a player at the free position nearest to a point: the hit points of the type after the
     * {@link Stat#HIT_POINTS} modifiers, every damage layer of the type full, the motion profile and speed of the type, standing at its
     * position; the owner's unit counts, the capacity the type provides and the capacity it uses grow, the unit enters the spatial index, gets
     * its idle order and is announced as completed ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle#notifyCompleted}). The free
     * position comes from the collision system, if the game has one.
     *
     * @param owner            the owner
     * @param type             the unit type
     * @param x                the x coordinate of the point in pixels
     * @param y                the y coordinate of the point in pixels
     * @param instructionLimit the instruction limit of each animation program run the creation starts
     * @return the created unit, or {@code null} if the unit pool is full or no free position was found
     * @throws IllegalStateException if the system is not attached
     */
    public @Nullable Unit createUnit(@NotNull Player owner, @NotNull UnitType type, int x, int y, int instructionLimit) {
        Unit unit = this.spawnUnit(owner, type, x, y, true, instructionLimit);

        if (unit != null) {
            this.addCapacityUsed(owner, type, 1);
        }

        return unit;
    }

    /**
     * Returns the width of a building's footprint in world units: its footprint's columns times the cell width of the terrain's tile grid, or the
     * width of its collision bounds without a terrain or a footprint.
     *
     * @param type the unit type
     * @return the width in world units
     * @throws IllegalStateException if the system is not attached
     */
    public int getFootprintWidth(@NotNull UnitType type) {
        return this.getFootprintExtent(type, FootprintProperty.WIDTH_OFFSET);
    }

    /**
     * Returns the height of a building's footprint in world units: its footprint's rows times the cell height of the terrain's tile grid, or the
     * height of its collision bounds without a terrain or a footprint.
     *
     * @param type the unit type
     * @return the height in world units
     * @throws IllegalStateException if the system is not attached
     */
    public int getFootprintHeight(@NotNull UnitType type) {
        return this.getFootprintExtent(type, FootprintProperty.HEIGHT_OFFSET);
    }

    private int getFootprintExtent(@NotNull UnitType type, int offset) {
        TypeTable<UnitType> unitTypes = requireAttached(this.content).getTable(UnitType.KIND);
        int typeIndex = unitTypes.indexOf(type);
        int cells = unitTypes.getColumn(UnitProperties.FOOTPRINT).get(typeIndex * FootprintProperty.VALUE_COUNT + offset);
        TerrainGrid attachedTerrain = this.terrain;
        boolean horizontal = offset == FootprintProperty.WIDTH_OFFSET;

        if (cells > 0 && attachedTerrain != null) {
            GridTopology tiles = attachedTerrain.getTileGrid();

            return cells * (horizontal ? tiles.getCellWidth() : tiles.getCellHeight());
        }

        IntColumn shapes = unitTypes.getColumn(UnitProperties.COLLISION);
        int shape = typeIndex * CollisionShapeProperty.VALUE_COUNT;

        return horizontal
               ? shapes.get(shape + CollisionShapeProperty.LEFT_OFFSET) + shapes.get(shape + CollisionShapeProperty.RIGHT_OFFSET) + 1
               : shapes.get(shape + CollisionShapeProperty.UP_OFFSET) + shapes.get(shape + CollisionShapeProperty.DOWN_OFFSET) + 1;
    }

    /**
     * Checks whether a building can be placed with its footprint centered on a point: every tile under the footprint is buildable on the terrain
     * and no unit that cannot be pushed aside overlaps the footprint (with a spatial index, by its bounds; without one, by its position).
     *
     * @param type the building type
     * @param x    the x coordinate of the center in pixels
     * @param y    the y coordinate of the center in pixels
     * @return {@code true} if the building can be placed there, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean canPlace(@NotNull UnitType type, int x, int y) {
        int left = x - this.getFootprintWidth(type) / HALF;
        int top = y - this.getFootprintHeight(type) / HALF;
        int right = left + this.getFootprintWidth(type) - 1;
        int bottom = top + this.getFootprintHeight(type) - 1;
        TerrainGrid attachedTerrain = this.terrain;

        if (attachedTerrain != null) {
            GridTopology tiles = attachedTerrain.getTileGrid();

            for (int tileY = tiles.findRow(left, top); tileY <= tiles.findRow(right, bottom); tileY++) {
                for (int tileX = tiles.findColumn(left, top); tileX <= tiles.findColumn(right, bottom); tileX++) {
                    if (!attachedTerrain.isBuildable(tileX, tileY)) {
                        return false;
                    }
                }
            }
        }

        Game attachedGame = requireAttached(this.game);

        if (attachedGame.hasSystem(SpatialIndex.KEY)) {
            attachedGame.getSystem(SpatialIndex.KEY).findInRectangle(left, top, right, bottom, this.placementFilter, this.placementBlockers);

            return this.placementBlockers.isEmpty();
        }

        EntityPool<Unit> pool = requireAttached(this.units);

        for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
            if (unit.getPositionX() >= left && unit.getPositionX() <= right && unit.getPositionY() >= top && unit.getPositionY() <= bottom &&
                this.isPlacementBlocker(unit)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Checks whether a unit keeps a building from being placed over it ({@link #canPlace}): an obstacle ({@link UnitLayerRules#isObstacle}) or an
     * immovable unit, which cannot be pushed aside.
     *
     * @param unit the unit
     * @return {@code true} if the unit blocks a building's placement, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean isPlacementBlocker(@NotNull Unit unit) {
        UnitType type = unit.getType();

        if (type == null) {
            return false;
        }

        MovementSystem attachedMovement = this.movement;

        return requireAttached(this.layerRules).isObstacle(type) || attachedMovement != null && attachedMovement.getMotionState().isImmovable(unit);
    }

    /**
     * Checks whether a worker is close enough to a building site to place the building: the worker's position is at most the reach away from the
     * footprint on both axes.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center in pixels
     * @param y      the y coordinate of the site's center in pixels
     * @param reach  the largest distance in pixels
     * @return {@code true} if the worker is within the reach of the footprint, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean isNearSite(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach) {
        int left = x - this.getFootprintWidth(type) / HALF;
        int top = y - this.getFootprintHeight(type) / HALF;
        int right = left + this.getFootprintWidth(type) - 1;
        int bottom = top + this.getFootprintHeight(type) - 1;
        int distanceX = Math.max(0, Math.max(left - worker.getPositionX(), worker.getPositionX() - right));
        int distanceY = Math.max(0, Math.max(top - worker.getPositionY(), worker.getPositionY() - bottom));

        return distanceX <= reach && distanceY <= reach;
    }

    /**
     * Orders a worker to construct a building at a site: the worker goes there and places the building. The default has no construction.
     * <p>
     * The standard system uses the build order of the settings ({@link Builder#setBuildOrder}): the type becomes the worker's construction type
     * and the worker gets the build order on the site, whose behavior ({@link BuildBehavior}) places it.
     *
     * @param worker           the worker
     * @param type             the building type
     * @param x                the x coordinate of the site's center in pixels
     * @param y                the y coordinate of the site's center in pixels
     * @param instructionLimit the instruction limit of each animation program run the order starts
     * @return {@code true} if the worker got the order, {@code false} if the settings have no build order, the game has no order system or the worker has no owner
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean orderConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int instructionLimit) {
        OrderType order = this.buildOrder;
        Game attachedGame = requireAttached(this.game);

        if (order == null || worker.getOwner() == null || !attachedGame.hasSystem(OrderSystem.KEY)) {
            return false;
        }

        attachedGame.getSystem(OrderSystem.KEY).issue(worker, order, x, y, null, instructionLimit);
        requireAttached(this.constructionTypes).set(worker.getIndex(), requireAttached(this.content).getTable(UnitType.KIND).indexOf(type) + 1);
        requireAttached(this.constructedBuildings).set(worker.getIndex(), null);

        return true;
    }

    /**
     * Returns the building type a worker is ordered to construct.
     *
     * @param worker the worker
     * @return the building type, or {@code null} for none
     * @throws IllegalStateException if the system is not attached
     */
    public @Nullable UnitType getConstructionType(@NotNull Unit worker) {
        int value = requireAttached(this.constructionTypes).get(worker.getIndex());

        return value != NONE ? this.getUnitTypes().get(value - 1) : null;
    }

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return the building, or {@code null} if the worker has placed none or it left the game
     * @throws IllegalStateException if the system is not attached
     */
    public @Nullable Unit getConstructedBuilding(@NotNull Unit worker) {
        return requireAttached(this.constructedBuildings).get(worker.getIndex());
    }

    /**
     * Sets the building a worker constructs.
     *
     * @param worker   the worker
     * @param building the building
     * @throws IllegalStateException if the system is not attached
     */
    public void setConstructedBuilding(@NotNull Unit worker, @NotNull Unit building) {
        requireAttached(this.constructedBuildings).set(worker.getIndex(), building);
    }

    /**
     * Clears the construction type and the constructed building of a worker.
     *
     * @param worker the worker
     * @throws IllegalStateException if the system is not attached
     */
    public void clearConstruction(@NotNull Unit worker) {
        requireAttached(this.constructionTypes).set(worker.getIndex(), NONE);
        requireAttached(this.constructedBuildings).set(worker.getIndex(), null);
    }

    /**
     * Places a building under construction for a worker's owner, centered on a point, as the class description says. No building is placed
     * when the worker has no owner, the requirement system does not allow it, the site is not free, the owner lacks the capacity or the cost, or
     * the unit pool is full.
     *
     * @param worker           the worker, the actor of the requirement check
     * @param type             the building type
     * @param x                the x coordinate of the center in pixels
     * @param y                the y coordinate of the center in pixels
     * @param instructionLimit the instruction limit of each animation program run the placement starts
     * @return the building, or {@code null} if no building is placed
     * @throws IllegalStateException if the system is not attached
     */
    public @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int instructionLimit) {
        Player owner = worker.getOwner();

        if (owner == null || !this.isAllowed(RequirementAction.BUILD_UNIT, type, owner, worker) || !this.canPlace(type, x, y) ||
            !this.hasCapacity(owner, type)) {
            return null;
        }

        this.fillUnitCost(type);

        if (!this.spendCost(owner)) {
            return null;
        }

        Unit building = this.spawnUnit(owner, type, x, y, false, instructionLimit);

        if (building == null) {
            this.refundCost(owner, PERCENT);

            return null;
        }

        this.addCapacityUsed(owner, type, 1);

        return building;
    }

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game. The
     * default has no construction.
     * <p>
     * The standard system refunds the construction refund share of the cost ({@link Builder#setConstructionRefundPercent}) and takes the
     * building out of the game, not as a death ({@link UnitAccountingUtils#removeUnit}).
     *
     * @param building         the building
     * @param instructionLimit the instruction limit of each animation program run the cancellation starts
     * @return {@code true} if the construction was cancelled, {@code false} if the unit is not under construction
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean cancelConstruction(@NotNull Unit building, int instructionLimit) {
        Player owner = building.getOwner();
        UnitType type = building.getType();

        if (!this.isUnderConstruction(building) || type == null) {
            return false;
        }

        if (owner != null) {
            this.fillUnitCost(type);
            this.refundCost(owner, this.constructionRefundPercent);
        }

        UnitAccountingUtils.removeUnit(requireAttached(this.game), building, false);

        return true;
    }

    /**
     * Checks whether a unit is a building under construction: it exists but is not complete, so it neither produces nor counts as completed.
     * The default has no construction.
     * <p>
     * The standard production system has a building under construction from its placement until its build time has passed.
     *
     * @param unit the unit
     * @return {@code true} if the unit is under construction, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isUnderConstruction(@NotNull Unit unit) {
        return requireAttached(this.constructionRemainingTimes).get(unit.getIndex()) > 0;
    }

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return the remaining ticks, {@code 0} for a complete unit
     * @throws IllegalStateException if the system is not attached
     */
    public int getConstructionRemainingTime(@NotNull Unit building) {
        return requireAttached(this.constructionRemainingTimes).get(building.getIndex());
    }

    /**
     * Creates a unit, complete or under construction; a complete unit gets the capacity it provides, its idle order and the completed
     * announcement, a building under construction its construction time and the start share of its hit points. A unit under construction is
     * placed where it is asked, a complete one at the free position the collision system finds.
     */
    private @Nullable Unit spawnUnit(@NotNull Player owner, @NotNull UnitType type, int x, int y, boolean completed, int instructionLimit) {
        Game attachedGame = requireAttached(this.game);
        GameContent attachedContent = requireAttached(this.content);
        EntityPool<Unit> pool = requireAttached(this.units);
        TypeTable<UnitType> unitTypes = attachedContent.getTable(UnitType.KIND);
        Unit unit = pool.allocate();

        if (unit == null) {
            return null;
        }

        UnitLifecycle lifecycle = attachedGame.getUnitLifecycle();
        MovementSystem attachedMovement = this.movement;
        CombatSystem attachedCombat = this.combat;

        lifecycle.setOwner(unit, owner);
        lifecycle.setType(unit, type);
        unit.setPosition(x, y);

        if (attachedMovement != null) {
            attachedMovement.getMotionState().setMotionProfile(unit, unitTypes.get(UnitProperties.MOTION_PROFILE, type));
        }

        if (completed && attachedGame.hasSystem(CollisionSystem.KEY)) {
            if (!attachedGame.getSystem(CollisionSystem.KEY).findFreePosition(unit, x, y, this.freePosition)) {
                lifecycle.setOwner(unit, null);
                pool.free(unit);

                return null;
            }

            unit.setPosition(this.freePosition.getX(), this.freePosition.getY());
        }

        int positionX = unit.getPositionX();
        int positionY = unit.getPositionY();
        int hitPoints = this.getHitPoints(owner, type, unit);
        List<DamageLayer> layers = requireAttached(this.rules).getDamageLayers(type);

        if (attachedMovement != null) {
            MotionState motion = attachedMovement.getMotionState();

            motion.setFixedPositionX(unit, positionX << MotionModel.FRACTION_BITS);
            motion.setFixedPositionY(unit, positionY << MotionModel.FRACTION_BITS);
            motion.setMovementDestinationX(unit, positionX);
            motion.setMovementDestinationY(unit, positionY);
            motion.setMovementWaypointX(unit, positionX);
            motion.setMovementWaypointY(unit, positionY);
            motion.setDirectionTargetX(unit, positionX);
            motion.setDirectionTargetY(unit, positionY);
        }

        if (attachedCombat != null) {
            attachedCombat.setHitPoints(unit, (completed ? hitPoints : hitPoints * this.constructionStartPercent / PERCENT) << StandardCombatSystem.FRACTION_BITS);
        }

        for (int index = 0; index < layers.size(); index++) {
            layers.get(index).setPoints(attachedGame, unit, layers.get(index).getMaximumPoints(attachedGame, unit));
        }


        PlayerTable<UnitType> progress = attachedContent.getPlayerTable(UnitType.KIND);

        progress.set(PlayerProperties.UNIT_COUNT, owner, type, progress.get(PlayerProperties.UNIT_COUNT, owner, type) + 1);

        if (!completed) {
            int buildTime = unitTypes.get(UnitProperties.BUILD_TIME, type);

            requireAttached(this.constructionRemainingTimes).set(unit.getIndex(), Math.max(MINIMUM_TIME, buildTime));
        }

        if (attachedGame.hasSystem(MovementSystem.KEY)) {
            attachedGame.getSystem(MovementSystem.KEY).recalculateSpeed(unit, instructionLimit);
        }

        if (attachedGame.hasSystem(SpatialIndex.KEY)) {
            attachedGame.getSystem(SpatialIndex.KEY).insert(unit);
        }

        if (completed) {
            this.complete(unit, instructionLimit);
        }

        return unit;
    }

    /**
     * Completes a unit: its completed count and the capacity it provides grow, it gets its idle order and is announced as completed.
     */
    private void complete(@NotNull Unit unit, int instructionLimit) {
        Game attachedGame = requireAttached(this.game);
        GameContent attachedContent = requireAttached(this.content);
        TypeTable<UnitType> unitTypes = attachedContent.getTable(UnitType.KIND);
        Player owner = unit.getOwner();
        UnitType type = unit.getType();

        if (owner == null || type == null) {
            return;
        }

        PlayerTable<UnitType> progress = attachedContent.getPlayerTable(UnitType.KIND);

        progress.set(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type, progress.get(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type) + 1);

        if (attachedGame.hasSystem(EconomySystem.KEY)) {
            attachedGame.getSystem(EconomySystem.KEY).addCapacityProvided(owner, type, 1);
        }

        if (attachedGame.hasSystem(OrderSystem.KEY)) {
            attachedGame.getSystem(OrderSystem.KEY).finishOrder(unit, instructionLimit);
        }

        attachedGame.getUnitLifecycle().notifyCompleted(unit);
    }

    /**
     * Advances the construction of a building under construction by one tick: its hit points grow by an equal share of what the start share
     * left out, at least one fixed-point unit, up to its full hit points, and it is complete when the time has passed.
     */
    private void updateConstruction(@NotNull Unit building) {
        IntColumn remainingTimes = requireAttached(this.constructionRemainingTimes);
        int index = building.getIndex();
        int remaining = remainingTimes.get(index);
        Player owner = building.getOwner();
        UnitType type = building.getType();

        if (remaining <= 0 || owner == null || type == null) {
            return;
        }

        GameContent attachedContent = requireAttached(this.content);
        TypeTable<UnitType> unitTypes = attachedContent.getTable(UnitType.KIND);
        int fullHitPoints = this.getHitPoints(owner, type, building) << StandardCombatSystem.FRACTION_BITS;
        int buildTime = Math.max(MINIMUM_TIME, unitTypes.get(UnitProperties.BUILD_TIME, type));
        int step = Math.max(1, (fullHitPoints - fullHitPoints * this.constructionStartPercent / PERCENT) / buildTime);

        CombatSystem attachedCombat = this.combat;

        if (attachedCombat != null) {
            attachedCombat.setHitPoints(building, Math.min(fullHitPoints, attachedCombat.getHitPoints(building) + step));
        }

        remainingTimes.set(index, remaining - 1);

        if (remaining == 1) {
            this.complete(building, this.phaseInstructionLimit);
        }
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Advances the construction, the queue and the research of every unit in unit slot order.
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

            if (this.isUnderConstruction(producer)) {
                this.updateConstruction(producer);
            } else {
                this.updateQueue(producer);
                this.updateResearch(producer);
            }

            producer = next;
        }
    }

    private void updateQueue(@NotNull Unit producer) {
        int index = producer.getIndex();
        Player owner = producer.getOwner();

        if (owner == null || requireAttached(this.lengths).get(index) == 0) {
            return;
        }

        BooleanColumn startedEntries = requireAttached(this.started);
        IntColumn remaining = requireAttached(this.remainingTimes);
        UnitType type = this.getQueuedType(producer, 0);

        if (!startedEntries.get(index)) {
            if (!this.capacityHeldWhenQueued) {
                if (!this.hasCapacity(owner, type)) {
                    return;
                }

                this.addCapacityUsed(owner, type, 1);
            }

            startedEntries.set(index, true);
            remaining.set(index, Math.max(MINIMUM_TIME, requireAttached(this.content).getTable(UnitType.KIND).get(UnitProperties.BUILD_TIME, type)));
        }

        if (remaining.get(index) > 0) {
            remaining.set(index, remaining.get(index) - 1);
        }

        if (remaining.get(index) != 0) {
            return;
        }

        Unit unit = this.spawnUnit(owner, type, producer.getPositionX(), producer.getPositionY(), true, this.phaseInstructionLimit);

        if (unit == null) {
            return;
        }

        HookList<QueueSlotClearedHook> hooks = requireAttached(this.slotClearedHooks);

        startedEntries.set(index, false);

        for (int hook = 0; hook < hooks.size(); hook++) {
            hooks.get(hook).onQueueSlotCleared(producer, 0);
        }

        this.removeEntry(producer, 0);

        OrderType order = this.rallyOrder;
        Game attachedGame = requireAttached(this.game);

        if (order != null && requireAttached(this.rallyPointsSet).get(index) && attachedGame.hasSystem(OrderSystem.KEY)) {
            attachedGame.getSystem(OrderSystem.KEY).issue(unit, order,
                                           requireAttached(this.rallyPointsX).get(index), requireAttached(this.rallyPointsY).get(index), null,
                                           this.phaseInstructionLimit);
        }
    }

    private void updateResearch(@NotNull Unit producer) {
        int index = producer.getIndex();
        Player owner = producer.getOwner();
        IntColumn remaining = requireAttached(this.researchRemainingTimes);

        if (owner == null || !this.isResearching(producer)) {
            return;
        }

        remaining.set(index, remaining.get(index) - 1);

        if (remaining.get(index) > 0) {
            return;
        }

        GameContent attachedContent = requireAttached(this.content);
        IntColumn techs = requireAttached(this.researchTechs);
        IntColumn upgrades = requireAttached(this.researchUpgrades);

        if (techs.get(index) != NONE) {
            TechType tech = attachedContent.getDefinition().getTypes(TechType.KIND).get(techs.get(index) - 1);

            attachedContent.getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_RESEARCHED, owner, tech, true);
        } else {
            UpgradeType upgrade = attachedContent.getDefinition().getTypes(UpgradeType.KIND).get(upgrades.get(index) - 1);

            PlayerTable<UpgradeType> levels = attachedContent.getPlayerTable(UpgradeType.KIND);

            levels.set(PlayerProperties.UPGRADE_LEVEL, owner, upgrade, levels.get(PlayerProperties.UPGRADE_LEVEL, owner, upgrade) + 1);
        }

        techs.set(index, NONE);
        upgrades.set(index, NONE);
        remaining.set(index, 0);
    }

    private void removeEntry(@NotNull Unit producer, int slot) {
        IntColumn queueLengths = requireAttached(this.lengths);
        HookList<QueueSlotMovedHook> hooks = requireAttached(this.slotMovedHooks);
        int index = producer.getIndex();
        int length = queueLengths.get(index);

        for (int moved = slot + 1; moved < length; moved++) {
            this.entries[moved - 1].set(index, this.entries[moved].get(index));

            for (int hook = 0; hook < hooks.size(); hook++) {
                hooks.get(hook).onQueueSlotMoved(producer, moved - 1, moved);
            }
        }

        this.entries[length - 1].set(index, NONE);
        queueLengths.set(index, length - 1);
    }

    private <T extends ContentType> boolean isAllowed(@NotNull RequirementAction<T> action, @NotNull T type, @NotNull Player owner,
                                                      @NotNull Unit producer) {
        Game attachedGame = requireAttached(this.game);

        return !attachedGame.hasSystem(RequirementSystem.KEY) || attachedGame.getSystem(RequirementSystem.KEY).check(action, type, owner, producer).isMet();
    }

    /**
     * Checks whether a queue entry holds the capacity of its unit type: every entry when the capacity is held when queued, else a started front
     * entry.
     */
    private boolean holdsCapacity(@NotNull Unit producer, int slot) {
        return this.capacityHeldWhenQueued || slot == 0 && requireAttached(this.started).get(producer.getIndex());
    }

    private boolean hasCapacity(@NotNull Player owner, @NotNull UnitType type) {
        Game attachedGame = requireAttached(this.game);

        return !attachedGame.hasSystem(EconomySystem.KEY) || attachedGame.getSystem(EconomySystem.KEY).hasCapacityFor(owner, type);
    }

    private void addCapacityUsed(@NotNull Player owner, @NotNull UnitType type, int count) {
        Game attachedGame = requireAttached(this.game);

        if (attachedGame.hasSystem(EconomySystem.KEY)) {
            attachedGame.getSystem(EconomySystem.KEY).addCapacityUsed(owner, type, count);
        }
    }

    /**
     * Returns the maximum hit points of a unit of a type: the table value after the owner's {@link Stat#HIT_POINTS} modifiers.
     */
    private int getHitPoints(@NotNull Player owner, @NotNull UnitType type, @NotNull Unit unit) {
        int hitPoints = requireAttached(this.content).getTable(UnitType.KIND).get(UnitProperties.HIT_POINTS, type);

        return requireAttached(this.rules).apply(Stat.HIT_POINTS, requireAttached(this.statQuery).set(owner, type, type, unit), hitPoints);
    }

    private void fillUnitCost(@NotNull UnitType type) {
        TypeTable<UnitType> unitTypes = requireAttached(this.content).getTable(UnitType.KIND);
        List<ResourceKind> kinds = requireAttached(this.resourceKinds);

        for (int kind = 0; kind < kinds.size(); kind++) {
            this.cost[kind] = unitTypes.get(UnitProperties.COST, type, kinds.get(kind));
        }
    }

    /**
     * Takes the filled cost from the owner if the owner holds every amount of it; a game without economy system costs nothing.
     */
    private boolean spendCost(@NotNull Player owner) {
        Game attachedGame = requireAttached(this.game);

        if (!attachedGame.hasSystem(EconomySystem.KEY)) {
            return true;
        }

        EconomySystem economy = attachedGame.getSystem(EconomySystem.KEY);
        List<ResourceKind> kinds = requireAttached(this.resourceKinds);

        for (int kind = 0; kind < kinds.size(); kind++) {
            if (economy.getAmount(owner, kinds.get(kind)) < this.cost[kind]) {
                return false;
            }
        }

        for (int kind = 0; kind < kinds.size(); kind++) {
            economy.setAmount(owner, kinds.get(kind), economy.getAmount(owner, kinds.get(kind)) - this.cost[kind]);
        }

        return true;
    }

    private void refundCost(@NotNull Player owner, int percent) {
        Game attachedGame = requireAttached(this.game);

        if (!attachedGame.hasSystem(EconomySystem.KEY)) {
            return;
        }

        EconomySystem economy = attachedGame.getSystem(EconomySystem.KEY);
        List<ResourceKind> kinds = requireAttached(this.resourceKinds);

        for (int kind = 0; kind < kinds.size(); kind++) {
            economy.setAmount(owner, kinds.get(kind), economy.getAmount(owner, kinds.get(kind)) + this.cost[kind] * percent / PERCENT);
        }
    }

    private @NotNull TypeRegistry<UnitType> getUnitTypes() {
        return requireAttached(this.content).getDefinition().getTypes(UnitType.KIND);
    }
}
