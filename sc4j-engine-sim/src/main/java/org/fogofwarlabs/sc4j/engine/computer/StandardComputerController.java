package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.FactionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Plays one computer player by simple, deterministic rules over the engine defaults: the engine default {@link ComputerController}. A mod
 * registers the engine computer player system with its factory ({@link #createFactory}), the settings of its orders and numbers and the interval
 * of its decisions.
 * {@snippet :
 * ComputerSettings settings = new ComputerSettings.Builder(gather, attackMove).build();
 * builder.useSystem(ComputerPlayerSystem.KEY, context -> new StandardComputerPlayerSystem(StandardComputerController.createFactory(settings), 8))
 *        .addTickPhase(ComputerPlayerSystem.KEY);
 *}
 * <p>
 * The controller knows nothing of the content beyond the engine model: the faction of its player slot names the worker, the town hall and the
 * capacity provider ({@link FactionProperties}); every other structure type ({@link UnitTag#STRUCTURE}) of the faction is a production building, and
 * every other unit type of the faction with a weapon mount a fighting unit. The controller acts through the game's player actions
 * ({@link PlayerActions}) as a player's commands do, and asks them beforehand what it may do: what a building trains and what a worker builds
 * is what the requirements ({@link RequirementAction#BUILD_UNIT} with the producing unit as actor), the costs and the capacity allow
 * ({@link PlayerActions#checkTraining}, {@link ProductionSystem#checkWaiting}, {@link PlayerActions#checkConstruction}), and a building site is
 * one the construction system's placement rules take ({@link PlacementRules#checkSite}). It needs the harvest system ({@link HarvestSystem})
 * for resources; it sees the whole map.
 * <p>
 * In every decision it decides in this order, from its base, the first completed town hall of its player in slot order (without one it only
 * sends attack waves): every idle worker (its order is its type's idle order, {@link UnitProperties#IDLE_ORDER}) gathers from the resource container
 * nearest to the base within the search range; the capacity provider is built when the free capacity of a kind it provides is below the margin and
 * none is being built; workers are trained at the base up to the target; production building types are built in content order, one of each, until the
 * target number of production buildings is reached; every completed production building with an empty queue trains the allowed fighting unit type the
 * player has fewest of (content order among equal counts), when the player can pay it and has the capacity; and when the idle fighting units reach
 * the wave size, they all get the attack-move order to the enemy building nearest to the base (or the nearest enemy unit without enemy buildings),
 * and the next wave is larger by the growth, up to the largest wave size. Without a base of its own, or when the enemies have no building left, every
 * idle fighting unit goes at once. A building is ordered from the worker of the lowest slot that is not building, at the first free site of rings of
 * growing size around the base ({@link #findBuildSite}).
 * <p>
 * Determinism contract: the controller decides in every tick its system's schedule runs it in, visits units in slot order, draws no random value
 * and allocates nothing after it is created.
 */
public final class StandardComputerController implements ComputerController, StateHashContributor, SnapshotContributor {
    /**
     * The distance in rings from the base at which the building search starts, so that buildings keep the base's surroundings free.
     */
    private static final int FIRST_BUILD_RING = 2;
    /**
     * The divisor that gives the half of a size.
     */
    private static final int HALF = 2;
    /**
     * The queue length below which a production building trains another unit.
     */
    private static final int QUEUE_TARGET = 1;
    /**
     * The square lattice of one world unit the build site search walks in a game without a map, scaled to the site step of the placement rules.
     */
    private static final @NotNull GridTopology PLAIN_LATTICE = new SquareGridTopology(1, 1, 1);

    /**
     * Creates the factory of the controllers of a computer player system.
     *
     * @param settings the settings of every created controller
     * @return the created {@link ComputerControllerFactory} instance
     */
    public static @NotNull ComputerControllerFactory createFactory(@NotNull ComputerSettings settings) {
        return (game, player) -> new StandardComputerController(game, player, settings);
    }


    private final @NotNull Game game;
    private final @NotNull Player player;
    private final @NotNull ComputerSettings settings;

    private final @NotNull PlayerActions actions;
    private final @NotNull OrderSystem orders;
    private final @NotNull ProductionSystem production;
    private final @NotNull ConstructionSystem construction;
    private final @NotNull EconomySystem economy;
    private final @NotNull HarvestSystem harvest;

    private final @Nullable Faction faction;
    private final @Nullable UnitType worker;
    private final @Nullable UnitType townHall;
    private final @Nullable UnitType capacityProvider;
    private final @NotNull UnitType @NotNull [] productionTypes;
    private final @NotNull UnitType @NotNull [] fightingTypes;
    private final @NotNull List<@NotNull CapacityKind> capacityKinds;

    private final @NotNull TypeTable<UnitType> unitTypes;
    private final int @NotNull [] counts;
    private final @NotNull MutablePoint site;

    private int waveSize;

    /**
     * Creates a {@link StandardComputerController} instance for a player of a game whose systems exist; it reads the faction of the player's setup
     * slot and sorts the unit types of that faction.
     *
     * @param game     the game
     * @param player   the player
     * @param settings the settings
     * @throws IllegalStateException if the game has no harvest system
     */
    public StandardComputerController(@NotNull Game game, @NotNull Player player, @NotNull ComputerSettings settings) {
        Faction slotFaction = null;

        for (PlayerSlot slot : game.getPlayers()) {
            if (slot.getSlotIndex() == player.getIndex()) {
                slotFaction = slot.getFaction();
            }
        }

        TypeDefinition<Faction> definition = slotFaction != null ? game.getContent().getDefinition().getDefinition(slotFaction) : null;
        List<UnitType> types = game.getContent().getDefinition().getTypes(UnitType.KIND).getTypes();
        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);

        this.game     = game;
        this.player   = player;
        this.settings = settings;

        this.actions      = game.getPlayerActions();
        this.orders       = game.getSystem(OrderSystem.KEY);
        this.production   = game.getSystem(ProductionSystem.KEY);
        this.construction = game.getSystem(ConstructionSystem.KEY);
        this.economy      = game.getSystem(EconomySystem.KEY);
        this.harvest      = game.getSystem(HarvestSystem.KEY);

        this.faction         = slotFaction;
        this.worker          = definition != null ? definition.get(FactionProperties.WORKER) : null;
        this.townHall        = definition != null ? definition.get(FactionProperties.TOWN_HALL) : null;
        this.capacityProvider = definition != null ? definition.get(FactionProperties.CAPACITY_PROVIDER) : null;
        this.productionTypes = types.stream()
                                    .filter(type -> table.get(UnitProperties.FACTION, type) == this.faction &&
                                                    table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) &&
                                                    type != this.townHall && type != this.capacityProvider)
                                    .toArray(UnitType[]::new);
        this.fightingTypes   = types.stream()
                                    .filter(type -> table.get(UnitProperties.FACTION, type) == this.faction &&
                                                    !table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) && type != this.worker &&
                                                    !table.get(UnitProperties.WEAPONS, type).isEmpty())
                                    .toArray(UnitType[]::new);
        this.capacityKinds   = game.getContent().getDefinition().getTypes(CapacityKind.KIND).getTypes();

        this.unitTypes = table;
        this.counts    = new int[types.size()];
        this.site      = new MutablePoint();

        this.waveSize = settings.getFirstWaveSize();
    }

    /**
     * @return the player the controller plays
     */
    @Override
    public @NotNull Player getPlayer() {
        return this.player;
    }

    /**
     * @return the size of the next attack wave
     */
    public int getWaveSize() {
        return this.waveSize;
    }

    /**
     * Mixes this part of the simulation state into the hash: the size of the next attack wave. The other fields are the settings and
     * per-decision scratch.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        hash.mix(this.waveSize);
    }

    /**
     * Writes this part of the simulation state: the size of the next attack wave. The other fields are the settings and per-decision scratch.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.waveSize);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.waveSize = reader.readInt();
    }

    /**
     * Runs the decisions of this computer player at the point of the tick where its system's schedule reaches it: the player issues its
     * orders ({@link org.fogofwarlabs.sc4j.engine.order.OrderSystem}) and uses the other systems of the game.
     * <p>
     * Decides as the class description says.
     *
     * @param game the game
     */
    @Override
    public void update(@NotNull Game game) {
        Unit base = this.countUnits();

        if (base != null) {
            this.gatherWithIdleWorkers(base);
            this.buildCapacityProvider(base);
            this.trainWorker(base);
            this.buildProduction(base);
        }

        this.trainFighters();
        this.launchWave(base);
    }

    /**
     * Finds a free site for a building around a base: the positions on the rings of the map's topology around the base
     * ({@link GridTopology#getRingColumn}), from ring {@value #FIRST_BUILD_RING} up to the build radius, each ring in the topology's ring order;
     * ring cell {@code (column, row)} lies at the world offset of the centre of cell {@code (column, row)} from the centre of cell
     * {@code (0, 0)}, one tile apart. A game without a map walks the square lattice of the site step of the placement rules
     * ({@link PlacementRules#getSiteStep}) instead. A site is free when the construction system's placement rules take the building there
     * ({@link PlacementRules#checkSite}), it keeps the building spacing from every other building and the resource clearance from every resource
     * container, and lies farther from the container nearest to the base than the base itself, so that buildings stay out of the workers' way.
     *
     * @param type the building type
     * @param base the base
     * @param site receives the site
     * @return {@code true} if a site was found and written, {@code false} otherwise
     */
    public boolean findBuildSite(@NotNull UnitType type, @NotNull Unit base, @NotNull MutablePoint site) {
        PlacementRules rules = this.construction.getPlacementRules();
        MapModel map = this.game.findMap();
        GridTopology lattice = map != null ? map.getTopology() : PLAIN_LATTICE;
        int stepX = map != null ? lattice.getCellWidth() : rules.getSiteStep(type);
        int stepY = map != null ? lattice.getCellHeight() : rules.getSiteStep(type);
        Unit container = this.harvest.findResourceContainer(null, base.getPositionX(), base.getPositionY(), this.settings.getResourceSearchRange());

        for (int ring = FIRST_BUILD_RING; ring <= this.settings.getBuildRadius(); ring++) {
            for (int cell = 0; cell < lattice.getRingCellCount(ring); cell++) {
                int column = lattice.getRingColumn(0, 0, ring, cell);
                int row = lattice.getRingRow(0, 0, ring, cell);
                int x = base.getPositionX() + (lattice.getCenterX(column, row) - lattice.getCenterX(0, 0)) * stepX / lattice.getCellWidth();
                int y = base.getPositionY() + (lattice.getCenterY(column, row) - lattice.getCenterY(0, 0)) * stepY / lattice.getCellHeight();

                if (this.isGoodSite(rules, type, base, container, x, y)) {
                    site.set(x, y);

                    return true;
                }
            }
        }

        return false;
    }

    private boolean isGoodSite(@NotNull PlacementRules rules, @NotNull UnitType type, @NotNull Unit base, @Nullable Unit container, int x, int y) {
        if (!rules.checkSite(type, x, y).isPlaceable()) {
            return false;
        }

        if (container != null && IntegerMathUtils.getSquaredDistance(x, y, container.getPositionX(), container.getPositionY()) <=
                                 IntegerMathUtils.getSquaredDistance(base.getPositionX(), base.getPositionY(), container.getPositionX(),
                                                                     container.getPositionY())) {
            return false;
        }

        EntityPool<Unit> units = this.game.getPool(Unit.KIND);
        TypeTable<UnitType> table = this.game.getContent().getTable(UnitType.KIND);
        long clearance = this.settings.getResourceClearance();

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            UnitType unitType = unit.getType();

            if (unitType == null) {
                continue;
            }

            if (table.has(UnitProperties.TAGS, unitType, UnitTag.RESOURCE_CONTAINER) &&
                IntegerMathUtils.getSquaredDistance(x, y, unit.getPositionX(), unit.getPositionY()) <= clearance * clearance) {
                return false;
            }

            if (table.has(UnitProperties.TAGS, unitType, UnitTag.STRUCTURE) &&
                Math.abs(x - unit.getPositionX()) < (rules.getFootprintWidth(type) + rules.getFootprintWidth(unitType)) / HALF +
                                                    this.settings.getBuildingSpacing() &&
                Math.abs(y - unit.getPositionY()) < (rules.getFootprintHeight(type) + rules.getFootprintHeight(unitType)) / HALF +
                                                    this.settings.getBuildingSpacing()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Counts the player's units by type, counting buildings under construction and buildings a worker is ordered to build as well, and finds
     * the base.
     *
     * @return the base, or {@code null} if the player has no completed town hall
     */
    private @Nullable Unit countUnits() {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);
        Unit base = null;

        Arrays.fill(this.counts, 0);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            UnitType type = unit.getType();

            if (unit.getOwner() != this.player || type == null) {
                continue;
            }

            this.counts[this.unitTypes.indexOf(type)]++;

            UnitType planned = this.construction.getConstructionType(unit);

            if (planned != null && this.construction.getConstructedBuilding(unit) == null) {
                this.counts[this.unitTypes.indexOf(planned)]++;
            }

            if (base == null && type == this.townHall && unit.isComplete()) {
                base = unit;
            }
        }

        return base;
    }

    private void gatherWithIdleWorkers(@NotNull Unit base) {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() != this.player || unit.getType() != this.worker || !this.isIdle(unit)) {
                continue;
            }

            Unit container = this.harvest.findResourceContainer(null, base.getPositionX(), base.getPositionY(),
                                                                this.settings.getResourceSearchRange());

            if (container == null) {
                return;
            }

            this.actions.issueOrder(this.player, unit, this.settings.getGatherOrder(), container.getPositionX(), container.getPositionY(), container,
                                    false);
        }
    }

    private void buildCapacityProvider(@NotNull Unit base) {
        UnitType provider = this.capacityProvider;

        if (provider == null || this.isPlanned(provider)) {
            return;
        }

        for (CapacityKind kind : this.capacityKinds) {
            int free = this.economy.getCapacityProvided(this.player, kind, this.faction) -
                       this.economy.getCapacityUsed(this.player, kind, this.faction);

            if (this.unitTypes.get(UnitProperties.CAPACITY_PROVIDED, provider, kind) > 0 && free < this.settings.getCapacityMargin()) {
                this.build(provider, base);

                return;
            }
        }
    }

    private void trainWorker(@NotNull Unit base) {
        UnitType workerType = this.worker;

        if (workerType != null && this.counts[this.unitTypes.indexOf(workerType)] < this.settings.getWorkerTarget() &&
            this.production.getQueueLength(base) < QUEUE_TARGET && this.canTrain(workerType, base)) {
            this.actions.train(this.player, base, workerType);
        }
    }

    private void buildProduction(@NotNull Unit base) {
        int built = 0;

        for (UnitType type : this.productionTypes) {
            built += this.counts[this.unitTypes.indexOf(type)];
        }

        for (UnitType type : this.productionTypes) {
            if (built >= this.settings.getProductionBuildingTarget()) {
                return;
            }

            if (this.counts[this.unitTypes.indexOf(type)] == 0 && this.build(type, base)) {
                built++;
            }
        }
    }

    private void trainFighters() {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);
        TypeTable<UnitType> table = this.game.getContent().getTable(UnitType.KIND);

        for (Unit producer = units.getFirstUsed(); producer != null; producer = units.getNextUsed(producer)) {
            UnitType type = producer.getType();

            if (producer.getOwner() != this.player || type == null || !table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) ||
                !producer.isComplete() || this.production.getQueueLength(producer) >= QUEUE_TARGET) {
                continue;
            }

            UnitType chosen = null;

            for (UnitType fighter : this.fightingTypes) {
                if (this.canTrain(fighter, producer) &&
                    (chosen == null || this.counts[this.unitTypes.indexOf(fighter)] < this.counts[this.unitTypes.indexOf(chosen)])) {
                    chosen = fighter;
                }
            }

            if (chosen != null && this.actions.train(this.player, producer, chosen).isAllowed()) {
                this.counts[this.unitTypes.indexOf(chosen)]++;
            }
        }
    }

    private void launchWave(@Nullable Unit base) {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);
        int idle = 0;
        Unit reference = base;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == this.player && this.isFighter(unit) && this.isIdle(unit)) {
                idle++;
                reference = reference != null ? reference : unit;
            }
        }

        if (idle == 0) {
            return;
        }

        Unit target = this.findEnemy(reference);
        UnitType targetType = target != null ? target.getType() : null;

        if (target == null || targetType == null) {
            return;
        }

        boolean finalBlow = base == null || !this.unitTypes.has(UnitProperties.TAGS, targetType, UnitTag.STRUCTURE);

        if (idle < this.waveSize && !finalBlow) {
            return;
        }

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == this.player && this.isFighter(unit) && this.isIdle(unit)) {
                this.actions.issueOrder(this.player, unit, this.settings.getAttackMoveOrder(), target.getPositionX(), target.getPositionY(), null,
                                        false);
            }
        }

        this.waveSize = Math.min(this.waveSize + this.settings.getWaveGrowth(), this.settings.getMaximumWaveSize());
    }

    /**
     * Finds the enemy building nearest to a unit of the player, or the nearest enemy unit when the enemies have no building.
     */
    private @Nullable Unit findEnemy(@NotNull Unit reference) {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);
        TypeTable<UnitType> table = this.game.getContent().getTable(UnitType.KIND);
        PlayerRelations relations = this.game.getRelations();
        Unit nearestBuilding = null;
        Unit nearestUnit = null;
        long buildingDistance = Long.MAX_VALUE;
        long unitDistance = Long.MAX_VALUE;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            UnitType type = unit.getType();
            Player owner = unit.getOwner();

            if (type == null || owner == null || !relations.isEnemy(this.player, owner)) {
                continue;
            }

            long distance = IntegerMathUtils.getSquaredDistance(unit.getPositionX(), unit.getPositionY(), reference.getPositionX(),
                                                                reference.getPositionY());

            if (table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) && distance < buildingDistance) {
                nearestBuilding  = unit;
                buildingDistance = distance;
            }

            if (distance < unitDistance) {
                nearestUnit  = unit;
                unitDistance = distance;
            }
        }

        return nearestBuilding != null ? nearestBuilding : nearestUnit;
    }

    /**
     * Orders a building from the player's first worker in slot order that is not building and may build it, at the first free site around the
     * base.
     *
     * @return {@code true} if a worker got the order, {@code false} otherwise
     */
    private boolean build(@NotNull UnitType type, @NotNull Unit base) {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);
        MutablePoint buildSite = this.site;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() != this.player || unit.getType() != this.worker || this.construction.getConstructionType(unit) != null ||
                !this.actions.checkConstruction(this.player, unit, type).isAllowed()) {
                continue;
            }

            if (!this.findBuildSite(type, base, buildSite) ||
                !this.actions.build(this.player, unit, type, buildSite.getX(), buildSite.getY()).isAllowed()) {
                return false;
            }

            this.counts[this.unitTypes.indexOf(type)]++;

            return true;
        }

        return false;
    }

    private boolean isPlanned(@NotNull UnitType type) {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() != this.player) {
                continue;
            }

            if (unit.getType() == type && unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION ||
                this.construction.getConstructionType(unit) == type) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks whether a producer may train a unit type now and the entry would start without waiting for capacity.
     */
    private boolean canTrain(@NotNull UnitType type, @NotNull Unit producer) {
        return this.actions.checkTraining(this.player, producer, type).isAllowed() && this.production.checkWaiting(producer, type).isAllowed();
    }

    private boolean isFighter(@NotNull Unit unit) {
        UnitType type = unit.getType();

        if (type == null) {
            return false;
        }

        for (UnitType fighter : this.fightingTypes) {
            if (fighter == type) {
                return true;
            }
        }

        return false;
    }

    private boolean isIdle(@NotNull Unit unit) {
        UnitType type = unit.getType();
        OrderType order = this.orders.getOrderType(unit);

        return type != null && (order == null || order == this.unitTypes.get(UnitProperties.IDLE_ORDER, type));
    }
}
