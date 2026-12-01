package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Jump;
import org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.*;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.computer.ComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.computer.ComputerSettings;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerController;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.content.value.Footprint;
import org.fogofwarlabs.sc4j.engine.economy.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.format.json.StandardMapData;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MotionModel;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StandardPathfindingSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.BuildBehavior;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardRallyPoints;
import org.fogofwarlabs.sc4j.engine.production.StandardResearchSystem;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.projectile.StandardProjectileSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.*;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerSystem;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerDefinition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerSystem;
import org.fogofwarlabs.sc4j.engine.visibility.StandardVisibilitySystem;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds engine-only skirmish games over the engine default systems with the small content of two factions, the wardens and the raiders: each
 * has a worker, a town hall that is the drop-off and provides supply, a supply building, a production building, a melee and a ranged fighting
 * unit; both gather gold from neutral gold mines. The requirement graph: the production building needs a completed town hall, a building needs
 * a worker as its builder, a worker needs the town hall and a fighting unit the production building of its faction as its producer. A scout
 * without faction or weapon serves the commands of a person. The workers, buildings and fighting units show the figure visual, whose animation
 * set has an animation of each engine animation kind that shows its own frame; the scout and the gold mine have no visual.
 */
public final class SkirmishScenario {
    /**
     * The tile size of the maps in world units.
     */
    public static final int TILE_SIZE = 32;
    /**
     * The walk cell size of the maps in world units.
     */
    public static final int WALK_CELL_SIZE = 8;
    /**
     * The number of walk cells along each side of a tile.
     */
    public static final int WALK_DIVISIONS = TILE_SIZE / WALK_CELL_SIZE;
    /**
     * The gold a player starts with.
     */
    public static final int START_GOLD = 50;
    /**
     * The motion model of the units and projectiles: 256 directions, an instant stop below three quarters of a pixel per tick, braking for a
     * turn within 32 world units of a waypoint with a margin of one and a half.
     */
    public static final @NotNull MotionModel MOTION_MODEL;
    /**
     * The number of entries a producer's queue holds.
     */
    public static final int QUEUE_CAPACITY = 5;
    /**
     * The number of ticks from one decision of a computer player to the next.
     */
    public static final int DECISION_INTERVAL = 8;
    /**
     * The frame the figure visual shows in its {@link AnimationKind#IDLE} animation.
     */
    public static final int IDLE_FRAME = 0;
    /**
     * The frame the figure visual shows in its {@link AnimationKind#WALK} animation.
     */
    public static final int WALK_FRAME = 1;
    /**
     * The frame the figure visual shows in its {@link AnimationKind#ATTACK} animation.
     */
    public static final int ATTACK_FRAME = 2;
    /**
     * The frame the figure visual shows in its {@link AnimationKind#CONSTRUCT} animation.
     */
    public static final int CONSTRUCT_FRAME = 3;

    private static final int UNIT_LIMIT = 400;
    private static final int ORDER_LIMIT = 800;
    private static final int PROJECTILE_LIMIT = 200;
    private static final int MAXIMUM_FLIGHT_TIME = 120;
    private static final int DIRECTION_COUNT = 256;
    private static final int INSTANT_STOP_SPEED = 192;
    private static final int BRAKING_CHECK_DISTANCE = 32;
    private static final int BRAKING_MARGIN_PERCENT = 150;
    private static final int INNER_SPLASH_PERCENT = 100;
    private static final int MIDDLE_SPLASH_PERCENT = 50;
    private static final int OUTER_SPLASH_PERCENT = 25;
    private static final int INNER_SPLASH_RADIUS = 6;
    private static final int MIDDLE_SPLASH_RADIUS = 12;
    private static final int OUTER_SPLASH_RADIUS = 18;
    private static final int MINIMUM_DAMAGE = FixedPointUtils.ONE / 2;
    private static final int CONSTRUCTION_REFUND_PERCENT = 75;
    private static final int CONSTRUCTION_START_PERCENT = 10;
    private static final int FREE_POSITION_DISTANCE = 128;
    private static final int GATHER_AMOUNT = 8;
    private static final int GATHER_TIME = 24;
    private static final int REACH = 6;
    private static final int RESOURCE_SEARCH_RANGE = 640;
    private static final int ARRIVAL_DISTANCE = 24;
    private static final int FIGURE_WAIT = 4;
    private static final int FIGURE_BLOCK_LENGTH = 3;

    static {
        MOTION_MODEL = new MotionModel.Builder(DIRECTION_COUNT).setInstantStopSpeed(INSTANT_STOP_SPEED)
                                                               .setBrakingCheckDistance(BRAKING_CHECK_DISTANCE)
                                                               .setBrakingMarginPercent(BRAKING_MARGIN_PERCENT)
                                                               .build();
    }

    /**
     * Creates an open square map: {@value #TILE_SIZE} world units per tile, {@value #WALK_DIVISIONS} walk cells per tile side, every walk cell
     * passable for the ground and every tile buildable, without start locations and preplaced units.
     *
     * @param columns the number of tile columns
     * @param rows    the number of tile rows
     * @return the created {@link MapModel} instance
     */
    public static @NotNull MapModel createOpenMap(int columns, int rows) {
        return new MapModel.Builder("open", createOpenTerrain(columns, rows)).build();
    }

    /**
     * Creates the terrain of an open square map ({@link #createOpenMap}), for a test that changes cells of it before it builds its map.
     *
     * @param columns the number of tile columns
     * @param rows    the number of tile rows
     * @return the created {@link TerrainGrid} instance
     */
    public static @NotNull TerrainGrid createOpenTerrain(int columns, int rows) {
        SquareGridTopology tiles = new SquareGridTopology(TILE_SIZE, columns, rows);
        TerrainGrid terrain = new TerrainGrid(tiles, tiles.subdivide(WALK_DIVISIONS));
        GridTopology walkCells = terrain.getWalkGrid();

        for (int row = 0; row < walkCells.getRowCount(); row++) {
            for (int column = 0; column < walkCells.getColumnCount(); column++) {
                terrain.setPassable(MovementLayer.GROUND, column, row, true);
            }
        }

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                terrain.setBuildable(column, row, true);
            }
        }

        return terrain;
    }

    /**
     * Spawns a complete unit through the game's unit lifecycle at the free position nearest to a point that the game's collision system finds.
     *
     * @param game  the game
     * @param owner the owner
     * @param type  the unit type
     * @param x     the x coordinate of the point
     * @param y     the y coordinate of the point
     * @return the unit, or {@code null} if the unit pool is full or no free position was found
     */
    public static @Nullable Unit spawnUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, type, x, y, game.getSystem(CollisionSystem.KEY));

        if (unit != null) {
            lifecycle.complete(unit);
        }

        return unit;
    }

    /**
     * Creates the program of the figure visual: for each frame a block that shows it, waits and loops.
     */
    private static @NotNull AnimationProgram createFigureProgram() {
        List<AnimationInstruction> instructions = new ArrayList<>();

        for (int frame : new int[]{IDLE_FRAME, WALK_FRAME, ATTACK_FRAME, CONSTRUCT_FRAME}) {
            instructions.add(new ShowFrame(frame));
            instructions.add(new Wait(FIGURE_WAIT));
            instructions.add(new Jump(frame * FIGURE_BLOCK_LENGTH));
        }

        return new AnimationProgram(ContentId.of("test", "figure"), instructions, List.of());
    }

    /**
     * Creates the animation set of the figure visual: each engine animation kind starts at the block of its frame.
     */
    private static @NotNull AnimationSet createFigureSet(@NotNull AnimationProgram program) {
        return new AnimationSet.Builder(ContentId.of("test", "figure"))
                .setAnimation(AnimationKind.IDLE, program, IDLE_FRAME * FIGURE_BLOCK_LENGTH)
                .setAnimation(AnimationKind.WALK, program, WALK_FRAME * FIGURE_BLOCK_LENGTH)
                .setAnimation(AnimationKind.ATTACK, program, ATTACK_FRAME * FIGURE_BLOCK_LENGTH)
                .setAnimation(AnimationKind.CONSTRUCT, program, CONSTRUCT_FRAME * FIGURE_BLOCK_LENGTH)
                .build();
    }

    private final @NotNull ResourceKind gold;
    private final @NotNull CapacityKind supply;
    private final @NotNull Faction wardens;
    private final @NotNull Faction raiders;
    private final @NotNull MotionProfile walker;
    private final @NotNull MotionProfile runner;
    private final @NotNull MotionProfile arrow;
    private final @NotNull WeaponType spear;
    private final @NotNull WeaponType bow;
    private final @NotNull WeaponType club;
    private final @NotNull WeaponType sling;
    private final @NotNull OrderType idle;
    private final @NotNull OrderType guard;
    private final @NotNull OrderType move;
    private final @NotNull OrderType stop;
    private final @NotNull OrderType attack;
    private final @NotNull OrderType attackMove;
    private final @NotNull OrderType patrol;
    private final @NotNull OrderType holdPosition;
    private final @NotNull OrderType gather;
    private final @NotNull OrderType returnResources;
    private final @NotNull OrderType build;
    private final @NotNull UnitType goldMine;
    private final @NotNull UnitType keeper;
    private final @NotNull UnitType keep;
    private final @NotNull UnitType granary;
    private final @NotNull UnitType barracks;
    private final @NotNull UnitType spearman;
    private final @NotNull UnitType archer;
    private final @NotNull UnitType thrall;
    private final @NotNull UnitType lodge;
    private final @NotNull UnitType pen;
    private final @NotNull UnitType warcamp;
    private final @NotNull UnitType brute;
    private final @NotNull UnitType slinger;
    private final @NotNull UnitType scout;

    private final @NotNull AnimationProgram figureProgram;
    private final @NotNull AnimationSet figureSet;
    private final @NotNull VisualType figure;

    /**
     * Creates a {@link SkirmishScenario} instance with its content types.
     */
    public SkirmishScenario() {
        this.gold            = new ResourceKind(ContentId.of("test", "gold"));
        this.supply          = new CapacityKind(ContentId.of("test", "supply"));
        this.wardens         = new Faction(ContentId.of("test", "wardens"));
        this.raiders         = new Faction(ContentId.of("test", "raiders"));
        this.walker          = new MotionProfile(ContentId.of("test", "walker"));
        this.runner          = new MotionProfile(ContentId.of("test", "runner"));
        this.arrow           = new MotionProfile(ContentId.of("test", "arrow"));
        this.spear           = new WeaponType(ContentId.of("test", "spear"));
        this.bow             = new WeaponType(ContentId.of("test", "bow"));
        this.club            = new WeaponType(ContentId.of("test", "club"));
        this.sling           = new WeaponType(ContentId.of("test", "sling"));
        this.idle            = new OrderType(ContentId.of("test", "idle"));
        this.guard           = new OrderType(ContentId.of("test", "guard"));
        this.move            = new OrderType(ContentId.of("test", "move"));
        this.stop            = new OrderType(ContentId.of("test", "stop"));
        this.attack          = new OrderType(ContentId.of("test", "attack"));
        this.attackMove      = new OrderType(ContentId.of("test", "attack-move"));
        this.patrol          = new OrderType(ContentId.of("test", "patrol"));
        this.holdPosition    = new OrderType(ContentId.of("test", "hold-position"));
        this.gather          = new OrderType(ContentId.of("test", "gather"));
        this.returnResources = new OrderType(ContentId.of("test", "return-resources"));
        this.build           = new OrderType(ContentId.of("test", "build"));
        this.goldMine        = new UnitType(ContentId.of("test", "gold-mine"));
        this.keeper          = new UnitType(ContentId.of("test", "keeper"));
        this.keep            = new UnitType(ContentId.of("test", "keep"));
        this.granary         = new UnitType(ContentId.of("test", "granary"));
        this.barracks        = new UnitType(ContentId.of("test", "barracks"));
        this.spearman        = new UnitType(ContentId.of("test", "spearman"));
        this.archer          = new UnitType(ContentId.of("test", "archer"));
        this.thrall          = new UnitType(ContentId.of("test", "thrall"));
        this.lodge           = new UnitType(ContentId.of("test", "lodge"));
        this.pen             = new UnitType(ContentId.of("test", "pen"));
        this.warcamp         = new UnitType(ContentId.of("test", "warcamp"));
        this.brute           = new UnitType(ContentId.of("test", "brute"));
        this.slinger         = new UnitType(ContentId.of("test", "slinger"));
        this.scout           = new UnitType(ContentId.of("test", "scout"));

        this.figureProgram = createFigureProgram();
        this.figureSet     = createFigureSet(this.figureProgram);
        this.figure        = new VisualType(ContentId.of("test", "figure"));
    }

    /**
     * @return the supply, the capacity kind the units use and the halls and supply buildings provide, counted per faction
     */
    public @NotNull CapacityKind getSupply() {
        return this.supply;
    }

    /**
     * @return the unit types of the content in registration order
     */
    public @NotNull List<@NotNull UnitType> getUnitTypes() {
        return List.of(this.goldMine, this.keeper, this.keep, this.granary, this.barracks, this.spearman, this.archer, this.thrall, this.lodge,
                       this.pen, this.warcamp, this.brute, this.slinger, this.scout);
    }

    /**
     * Creates a content registry with the content of the scenario registered: the schema and the types a map names, for reading a map before
     * the game definition is built.
     *
     * @return the created content registry, open
     */
    public @NotNull ContentRegistry createSchema() {
        ContentRegistry registry = new ContentRegistry();

        this.registerContent(registry);

        return registry;
    }

    /**
     * @return the resource kinds of the content in registration order
     */
    public @NotNull List<@NotNull ResourceKind> getResourceKinds() {
        return List.of(this.gold);
    }

    /**
     * @return the gold resource kind
     */
    public @NotNull ResourceKind getGold() {
        return this.gold;
    }

    /**
     * @return the wardens faction
     */
    public @NotNull Faction getWardens() {
        return this.wardens;
    }

    /**
     * @return the raiders faction
     */
    public @NotNull Faction getRaiders() {
        return this.raiders;
    }

    /**
     * @return the move order type
     */
    public @NotNull OrderType getMove() {
        return this.move;
    }

    /**
     * @return the patrol order type
     */
    public @NotNull OrderType getPatrol() {
        return this.patrol;
    }

    /**
     * @return the gold mine unit type
     */
    public @NotNull UnitType getGoldMine() {
        return this.goldMine;
    }

    /**
     * @return the town hall of the wardens
     */
    public @NotNull UnitType getKeep() {
        return this.keep;
    }

    /**
     * @return the town hall of the raiders
     */
    public @NotNull UnitType getLodge() {
        return this.lodge;
    }

    /**
     * @return the worker of the wardens
     */
    public @NotNull UnitType getKeeper() {
        return this.keeper;
    }

    /**
     * @return the melee fighting unit of the wardens, whose weapon has no projectile
     */
    public @NotNull UnitType getSpearman() {
        return this.spearman;
    }

    /**
     * @return the ranged fighting unit of the wardens, whose weapon launches a projectile
     */
    public @NotNull UnitType getArcher() {
        return this.archer;
    }

    /**
     * @return the melee fighting unit of the raiders
     */
    public @NotNull UnitType getBrute() {
        return this.brute;
    }

    /**
     * @return the scout, which has no visual
     */
    public @NotNull UnitType getScout() {
        return this.scout;
    }

    /**
     * @return the figure visual of the workers, buildings and fighting units
     */
    public @NotNull VisualType getFigure() {
        return this.figure;
    }

    /**
     * @return the program of the figure visual, which an animation library of the content holds
     */
    public @NotNull AnimationProgram getFigureProgram() {
        return this.figureProgram;
    }

    /**
     * @return the animation set of the figure visual, which an animation library of the content holds
     */
    public @NotNull AnimationSet getFigureSet() {
        return this.figureSet;
    }

    /**
     * Creates the game definition builder of a skirmish on a map: the content, every engine default system, the tick phases and the start state
     * of {@link #prepare} as an initializer; every game of it is played on the map, which the engine default populator puts into the game
     * after the initializer. The standard trigger system runs the triggers of the map's {@link StandardMapData}, none for a map without it. The
     * definition serves one game, since its harvest system is created with it.
     *
     * @param map the map of the games
     * @return the builder, ready to build
     */
    public @NotNull GameDefinition.Builder createDefinition(@NotNull MapModel map) {
        StandardMapData data = map.find(StandardMapData.KEY);

        return this.createDefinition(map, data != null ? data.getTriggers() : List.of());
    }

    /**
     * Creates the game definition builder of a skirmish on a map with the given triggers of the standard trigger system, as
     * {@link #createDefinition(MapModel)} does.
     *
     * @param map      the map of the games
     * @param triggers the triggers of the standard trigger system
     * @return the builder, ready to build
     */
    public @NotNull GameDefinition.Builder createDefinition(@NotNull MapModel map, @NotNull List<@NotNull TriggerDefinition> triggers) {
        ComputerSettings settings = new ComputerSettings.Builder(this.gather, this.attackMove).build();
        DeclarativeRequirements requirements = this.createRequirements();
        StandardHarvestSystem harvest = new StandardHarvestSystem(REACH);
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .setPoolCapacity(Projectile.KIND, PROJECTILE_LIMIT)
                .setMaps(reference -> map)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(PathfindingSystem.KEY, context -> new StandardPathfindingSystem())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(MOTION_MODEL))
                .useSystem(CollisionSystem.KEY, context -> new StandardCollisionSystem(FREE_POSITION_DISTANCE))
                .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(RequirementSystem.KEY, context -> new DeclarativeRequirementSystem(requirements))
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(MINIMUM_DAMAGE).build())
                .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(MAXIMUM_FLIGHT_TIME, MOTION_MODEL))
                .useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(this.move))
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(QUEUE_CAPACITY).build())
                .useSystem(ResearchSystem.KEY, context -> new StandardResearchSystem())
                .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder()
                        .setBuildOrder(this.build)
                        .setConstructionRefundPercent(CONSTRUCTION_REFUND_PERCENT)
                        .setConstructionStartPercent(CONSTRUCTION_START_PERCENT)
                        .build())
                .useSystem(HarvestSystem.KEY, context -> harvest)
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .useSystem(TriggerSystem.KEY, context -> new StandardTriggerSystem.Builder().addTriggers(triggers).build())
                .useSystem(ComputerPlayerSystem.KEY,
                           context -> new StandardComputerPlayerSystem(StandardComputerController.createFactory(settings), DECISION_INTERVAL))
                .addHook(CollisionSystem.BLOCKING, HarvestSystem.KEY)
                .addTickPhase(ComputerPlayerSystem.KEY)
                .addTickPhase(OrderSystem.KEY)
                .addTickPhase(ConstructionSystem.KEY)
                .addTickPhase(ProductionSystem.KEY)
                .addTickPhase(ResearchSystem.KEY)
                .addTickPhase(MovementSystem.KEY)
                .addTickPhase(CollisionSystem.KEY)
                .addTickPhase(ProjectileSystem.KEY)
                .addTickPhase(VisibilitySystem.KEY)
                .addTickPhase(TriggerSystem.KEY)
                .addInitializer(this::prepare);

        this.registerContent(builder.getContent());

        return builder;
    }

    /**
     * Prepares a created game before its map is put into it: every unit type of the factions is available to every player and every player
     * starts with the start gold. The definitions of {@link #createDefinition} run it as their initializer.
     *
     * @param game the game
     */
    public void prepare(@NotNull Game game) {
        for (int index = 0; index < game.getPlayerCount(); index++) {
            for (UnitType type : game.getContent().getDefinition().getTypes(UnitType.KIND).getTypes()) {
                game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, game.getPlayer(index), type, true);
            }

            game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(index), this.gold, START_GOLD);
        }
    }

    private @NotNull DeclarativeRequirements createRequirements() {
        DeclarativeRequirements.Builder builder = new DeclarativeRequirements.Builder();

        builder.requireBuild(this.keeper, Requirement.allOf(new ActorTypeCondition(this.keep)));
        builder.requireBuild(this.thrall, Requirement.allOf(new ActorTypeCondition(this.lodge)));
        builder.requireBuild(this.keep, Requirement.allOf(new ActorTypeCondition(this.keeper)));
        builder.requireBuild(this.lodge, Requirement.allOf(new ActorTypeCondition(this.thrall)));
        builder.requireBuild(this.granary, Requirement.allOf(new ActorTypeCondition(this.keeper)));
        builder.requireBuild(this.pen, Requirement.allOf(new ActorTypeCondition(this.thrall)));
        builder.requireBuild(this.barracks, Requirement.allOf(new ActorTypeCondition(this.keeper), new CompletedUnitCondition(this.keep)));
        builder.requireBuild(this.warcamp, Requirement.allOf(new ActorTypeCondition(this.thrall), new CompletedUnitCondition(this.lodge)));
        builder.requireBuild(this.spearman, Requirement.allOf(new ActorTypeCondition(this.barracks)));
        builder.requireBuild(this.archer, Requirement.allOf(new ActorTypeCondition(this.barracks)));
        builder.requireBuild(this.brute, Requirement.allOf(new ActorTypeCondition(this.warcamp)));
        builder.requireBuild(this.slinger, Requirement.allOf(new ActorTypeCondition(this.warcamp)));

        return builder.build();
    }

    private void registerContent(@NotNull ContentRegistry content) {
        content.register(this.gold, new TypeDefinition.Builder<>(ResourceKind.KIND).set(ResourceKindProperties.GATHER_AMOUNT, GATHER_AMOUNT)
                                                                                   .set(ResourceKindProperties.GATHER_TIME, GATHER_TIME)
                                                                                   .build());
        content.register(this.supply, new TypeDefinition.Builder<>(CapacityKind.KIND).set(CapacityKindProperties.PER_FACTION, true).build());
        content.setAnimations(new AnimationLibrary(List.of(), List.of(this.figureProgram), List.of(this.figureSet)));
        content.register(this.figure, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.ANIMATION_SET, this.figureSet).build());

        for (OrderType order : List.of(this.idle, this.guard, this.move, this.stop, this.attack, this.attackMove, this.patrol, this.holdPosition,
                                       this.gather, this.returnResources, this.build)) {
            content.register(order);
        }

        content.register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 320)
                                                                                      .set(MotionProperties.ACCELERATION, 64)
                                                                                      .set(MotionProperties.STOPPING_DISTANCE, 1024)
                                                                                      .set(MotionProperties.TURN_RATE, 40)
                                                                                      .build());
        content.register(this.runner, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 384)
                                                                                      .set(MotionProperties.ACCELERATION, 64)
                                                                                      .set(MotionProperties.STOPPING_DISTANCE, 1280)
                                                                                      .set(MotionProperties.TURN_RATE, 40)
                                                                                      .build());
        content.register(this.arrow, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 1536)
                                                                                     .set(MotionProperties.ACCELERATION, 1536)
                                                                                     .set(MotionProperties.STOPPING_DISTANCE, 0)
                                                                                     .set(MotionProperties.TURN_RATE, 127)
                                                                                     .build());
        content.register(this.spear, this.createWeapon(7, 22, 20).build());
        content.register(this.bow, this.createWeapon(5, 28, 96).set(WeaponProperties.PROJECTILE, this.arrow).build());
        content.register(this.club, this.createWeapon(9, 26, 20).build());
        content.register(this.sling, this.createWeapon(4, 30, 88).set(WeaponProperties.PROJECTILE, this.arrow)
                                                                 .set(WeaponProperties.HOMING, false)
                                                                 .set(WeaponProperties.SPLASH, new SplashProfile.Builder()
                                                                         .addRing(INNER_SPLASH_RADIUS, INNER_SPLASH_PERCENT)
                                                                         .addRing(MIDDLE_SPLASH_RADIUS, MIDDLE_SPLASH_PERCENT)
                                                                         .addRing(OUTER_SPLASH_RADIUS, OUTER_SPLASH_PERCENT)
                                                                         .build())
                                                                 .build());
        content.register(this.wardens, new TypeDefinition.Builder<>(Faction.KIND).set(FactionProperties.WORKER, this.keeper)
                                                                                 .set(FactionProperties.TOWN_HALL, this.keep)
                                                                                 .set(FactionProperties.CAPACITY_PROVIDER, this.granary)
                                                                                 .add(FactionProperties.RESOURCE_KINDS, this.gold)
                                                                                 .add(FactionProperties.START_UNITS, this.keeper)
                                                                                 .add(FactionProperties.START_UNITS, this.keeper)
                                                                                 .add(FactionProperties.START_UNITS, this.keeper)
                                                                                 .add(FactionProperties.START_UNITS, this.keeper)
                                                                                 .build());
        content.register(this.raiders, new TypeDefinition.Builder<>(Faction.KIND).set(FactionProperties.WORKER, this.thrall)
                                                                                 .set(FactionProperties.TOWN_HALL, this.lodge)
                                                                                 .set(FactionProperties.CAPACITY_PROVIDER, this.pen)
                                                                                 .add(FactionProperties.RESOURCE_KINDS, this.gold)
                                                                                 .add(FactionProperties.START_UNITS, this.thrall)
                                                                                 .add(FactionProperties.START_UNITS, this.thrall)
                                                                                 .add(FactionProperties.START_UNITS, this.thrall)
                                                                                 .add(FactionProperties.START_UNITS, this.thrall)
                                                                                 .build());
        content.register(this.goldMine, this.createBox(TILE_SIZE - 1).add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                     .add(UnitProperties.TAGS, UnitTag.RESOURCE_CONTAINER)
                                                                     .set(UnitProperties.FOOTPRINT, Footprint.of(2, 2))
                                                                     .build());
        this.registerFaction(content, this.wardens, this.keeper, this.keep, this.granary, this.barracks, this.spearman, this.archer, this.walker,
                             this.spear, this.bow);
        this.registerFaction(content, this.raiders, this.thrall, this.lodge, this.pen, this.warcamp, this.brute, this.slinger, this.runner, this.club,
                             this.sling);
        content.register(this.scout, this.createBox(5).set(UnitProperties.MOTION_PROFILE, this.runner)
                                                      .set(UnitProperties.HIT_POINTS, 30)
                                                      .set(UnitProperties.SIGHT_RANGE, 9 * TILE_SIZE)
                                                      .set(UnitProperties.IDLE_ORDER, this.idle)
                                                      .build());
    }

    private void registerFaction(@NotNull ContentRegistry content, @NotNull Faction faction, @NotNull UnitType worker, @NotNull UnitType hall,
                                 @NotNull UnitType supply, @NotNull UnitType producer, @NotNull UnitType melee, @NotNull UnitType ranged,
                                 @NotNull MotionProfile motionProfile, @NotNull WeaponType meleeWeapon, @NotNull WeaponType rangedWeapon) {
        content.register(worker, this.createUnit(faction, motionProfile, 6, 40, 50, 60).add(UnitProperties.TAGS, UnitTag.WORKER)
                                                                                       .set(UnitProperties.IDLE_ORDER, this.idle)
                                                                                       .build());
        content.register(hall, this.createBuilding(faction, 3, 600, 400, 600).add(UnitProperties.TAGS, UnitTag.RESOURCE_DEPOT)
                                                                             .set(UnitProperties.CAPACITY_PROVIDED, TypeAmounts.of(this.supply, 10))
                                                                             .build());
        content.register(supply, this.createBuilding(faction, 2, 200, 100, 240).set(UnitProperties.CAPACITY_PROVIDED, TypeAmounts.of(this.supply, 8))
                                                                               .build());
        content.register(producer, this.createBuilding(faction, 2, 400, 150, 360).build());
        content.register(melee, this.createFighter(faction, motionProfile, 70, 50, 150).set(UnitProperties.WEAPONS, List.of(WeaponMount.of(meleeWeapon)))
                                                                                       .set(UnitProperties.ARMOR, 1)
                                                                                       .build());
        content.register(ranged, this.createFighter(faction, motionProfile, 45, 60, 180).set(UnitProperties.WEAPONS, List.of(WeaponMount.of(rangedWeapon)))
                                                                                        .build());
    }

    private @NotNull TypeDefinition.Builder<UnitType> createBox(int extent) {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(extent));
    }

    private @NotNull TypeDefinition.Builder<UnitType> createUnit(@NotNull Faction faction, @NotNull MotionProfile motionProfile, int extent,
                                                                 int hitPoints, int cost, int buildTime) {
        return this.createBox(extent).set(UnitProperties.FACTION, faction)
                   .set(UnitProperties.MOTION_PROFILE, motionProfile)
                   .set(UnitProperties.HIT_POINTS, hitPoints)
                   .set(UnitProperties.SIGHT_RANGE, 7 * TILE_SIZE)
                   .set(UnitProperties.COST, ResourceCost.of(this.gold, cost))
                   .set(UnitProperties.BUILD_TIME, buildTime)
                   .set(UnitProperties.CAPACITY_USED, TypeAmounts.of(this.supply, 1))
                   .set(UnitProperties.VISUAL, this.figure);
    }

    private @NotNull TypeDefinition.Builder<UnitType> createFighter(@NotNull Faction faction, @NotNull MotionProfile motionProfile, int hitPoints,
                                                                    int cost, int buildTime) {
        return this.createUnit(faction, motionProfile, 7, hitPoints, cost, buildTime).set(UnitProperties.CAPACITY_USED, TypeAmounts.of(this.supply, 2))
                   .set(UnitProperties.TARGET_ACQUISITION_RANGE, 160)
                   .set(UnitProperties.IDLE_ORDER, this.guard);
    }

    private @NotNull TypeDefinition.Builder<UnitType> createBuilding(@NotNull Faction faction, int tiles, int hitPoints, int cost, int buildTime) {
        return this.createBox(tiles * TILE_SIZE / 2 - 1).set(UnitProperties.FACTION, faction)
                   .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                   .set(UnitProperties.HIT_POINTS, hitPoints)
                   .set(UnitProperties.ARMOR, 1)
                   .set(UnitProperties.SIGHT_RANGE, 8 * TILE_SIZE)
                   .set(UnitProperties.COST, ResourceCost.of(this.gold, cost))
                   .set(UnitProperties.BUILD_TIME, buildTime)
                   .set(UnitProperties.FOOTPRINT, Footprint.of(tiles, tiles))
                   .set(UnitProperties.VISUAL, this.figure);
    }

    private @NotNull TypeDefinition.Builder<WeaponType> createWeapon(int damage, int cooldown, int range) {
        return new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, damage)
                                                            .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                            .set(WeaponProperties.COOLDOWN, cooldown)
                                                            .set(WeaponProperties.MAXIMUM_RANGE, range)
                                                            .set(WeaponProperties.TARGETS, new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build());
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        HarvestSystem harvest = game.getSystem(HarvestSystem.KEY);

        behaviors.register(this.guard, new GuardBehavior(combat, this.attack));
        behaviors.register(this.attack, new AttackBehavior(combat));
        behaviors.register(this.move, new MoveBehavior(ARRIVAL_DISTANCE));
        behaviors.register(this.stop, new StopBehavior());
        behaviors.register(this.attackMove, new AttackMoveBehavior(combat, ARRIVAL_DISTANCE));
        behaviors.register(this.patrol, new PatrolBehavior(game, combat, ARRIVAL_DISTANCE));
        behaviors.register(this.holdPosition, new HoldPositionBehavior(combat));
        behaviors.register(this.gather, new GatherBehavior(harvest, this.returnResources, RESOURCE_SEARCH_RANGE));
        behaviors.register(this.returnResources, new ReturnResourcesBehavior(harvest, this.gather));
        behaviors.register(this.build, new BuildBehavior(game.getSystem(ConstructionSystem.KEY), REACH, true));
    }
}
