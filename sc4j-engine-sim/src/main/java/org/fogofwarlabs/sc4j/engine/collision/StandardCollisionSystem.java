package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.CellRange;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.UnitLayerRules;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the units of the game apart over the game's spatial index, unit bounds ({@link Game#getUnitBounds()}) and movement system: the engine
 * default {@link CollisionSystem}. A mod registers it under {@link CollisionSystem#KEY} with the largest distance a free position is searched
 * at and the distance overlapping units are pushed apart per tick, and lists it as a tick phase after the movement; it reads the terrain of the
 * game's map, and a game without a map has none.
 * {@snippet :
 * builder.useSystem(CollisionSystem.KEY, context -> new StandardCollisionSystem(searchDistance, pushDistance))
 *        .addTickPhase(CollisionSystem.KEY, collision -> (StandardCollisionSystem) collision);
 *}
 * <p>
 * The general blocking rule: a placed unit other than the moving unit collides with it; the {@link CollisionSystem#BLOCKING} hooks then decide
 * in registration order, and without an answer the other unit blocks. The free position search tries the requested position, then the
 * positions on the rings of the map's topology around it ({@link GridTopology#getRingColumn}), ring by ring in the topology's ring order up to
 * the search distance: ring cell {@code (column, row)} lies at the world offset of the centre of cell {@code (column, row)} from the centre of
 * cell {@code (0, 0)}, scaled from the cell's width and height to the unit's, so that the positions of a ring lie one unit size apart along the
 * cell axes; a game without a map searches the square lattice of the unit's size. A position is free when no unit that blocks the unit
 * overlaps its bounds there and, over a terrain, every walk cell under its bounds is passable for the unit's movement layer (a layer without
 * pathing ignores the terrain).
 * <p>
 * The phase separates overlapping ground units, which is also how moving units avoid each other locally: they slide off what they run into. A unit is
 * pushable when it is placed, can move (top speed above {@code 0}), is not immovable and its type moves on a movement layer with collision and is no
 * structure ({@link UnitLayerRules}); units collide only with the units of their own layer. For every pushable unit in slot order, the ground units
 * that block it and overlap its bounds (in spatial index order, at most {@value #MAXIMUM_CONTACTS}) are pushed apart along the axis of the smaller
 * overlap, by at most the push distance per tick: a unit that cannot be pushed stays and the pushable one takes the whole push; two idle units (ones
 * that stand at their destinations) that overlap by at most {@value #IDLE_OVERLAP_TOLERANCE} world units along the axis are not pushed, so that a settled
 * crowd stands still; of two pushable units an idle unit gives way to a moving one, of two moving units that go the same way the one behind (whose
 * velocity points at the other) gives way, so that a column queues through a narrow gap, and otherwise each takes half, the unit of the lower slot
 * the larger half. A pair of pushable units is resolved once, from its lower slot. The push goes away from the other unit's position, for equal
 * positions towards the lower coordinate for the lower slot.
 * <p>
 * A moving unit that runs head-on (its velocity along that axis points at the other unit) into a unit that cannot be pushed, into an idle unit
 * or into a moving unit that comes the other way also steers around it: it gives back its move towards the other unit along the axis in this
 * tick and moves by the push distance across the axis. Around a unit that cannot be pushed or an idle unit it goes the way it slid in the
 * previous tick if it slid across this axis then, otherwise the way its velocity goes across the axis, or for a velocity straight along it
 * away from the other unit's position by the same tie rule; it keeps that side while it keeps running into one across the same axis, so that it
 * does not turn back into the obstacle. Two moving units that meet each go to their right-hand side, so that they pass.
 * <p>
 * Every push is bounded by the pushed unit's speed: over the tick, a unit's position stays within its top speed (at least one world unit) of where
 * it stood when the previous phase ended, its own motion step included; a push that would carry it farther is shortened, and a push back
 * towards that point is never shortened. So no crowd, wall or structure speeds a unit up. A push does not happen that would put the unit's
 * position on a walk cell of the terrain that its movement layer does not pass, or move it towards a unit that cannot be pushed whose bounds it
 * would then overlap (other than the one it is pushed away from). Before its pushes, a pushable unit whose position lies on a walk cell it does
 * not pass (a straight step cut a corner) is moved to the center of the nearest passable walk cell on the rings of the walk grid. A pushed idle unit stops where it is pushed to
 * ({@link MovementSystem#stop}), so it does not walk back.
 * <p>
 * Determinism contract: the operations and the phase draw no random value and allocate nothing; candidates are visited in spatial index order,
 * pushed units in slot order. The remembered slides and the positions of the previous phase end are unit columns this system declares, part of
 * the unit pool's hash and snapshot.
 */
public final class StandardCollisionSystem implements CollisionSystem, TickPhase {
    /**
     * The unit column of the remembered slide of each unit ({@link #NO_SLIDE} for none).
     */
    private static final @NotNull ColumnKey<IntColumn> SLIDE = ColumnKey.ofInt("collision.slide", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the horizontal position of each unit when the previous phase ended.
     */
    private static final @NotNull ColumnKey<IntColumn> ORIGIN_X = ColumnKey.ofInt("collision.origin-x", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the vertical position of each unit when the previous phase ended.
     */
    private static final @NotNull ColumnKey<IntColumn> ORIGIN_Y = ColumnKey.ofInt("collision.origin-y", 0, ColumnReset.ON_ALLOCATE);

    /**
     * The distance in world units overlapping units are pushed apart per tick when the mod names none.
     */
    public static final int DEFAULT_PUSH_DISTANCE = 4;
    /**
     * The overlap in world units along the push axis that two idle units tolerate: an idle pair that overlaps by no more is not pushed apart, so that a
     * settled crowd stands still instead of pushing its last world units to and fro.
     */
    public static final int IDLE_OVERLAP_TOLERANCE = 2;

    /**
     * The largest number of overlapping units one unit is pushed apart from in a tick.
     */
    private static final int MAXIMUM_CONTACTS = 16;
    /**
     * The divisor that splits a push between two pushable units.
     */
    private static final int PUSH_SHARE_DIVISOR = 2;
    /**
     * The largest ring of walk cells a unit on a walk cell it does not pass is moved out to.
     */
    private static final int MAXIMUM_ESCAPE_RING = 8;
    /**
     * The remembered slide of a unit that did not slide around a unit that cannot be pushed in the last tick.
     */
    private static final int NO_SLIDE = 0;
    /**
     * The magnitude of a remembered slide along the vertical axis.
     */
    private static final int SLIDE_VERTICAL = 1;
    /**
     * The magnitude of a remembered slide along the horizontal axis.
     */
    private static final int SLIDE_HORIZONTAL = 2;
    /**
     * The smallest speed a push bound allows, one world unit per tick.
     */
    private static final int MINIMUM_PUSH_SPEED = FixedPointUtils.ONE;
    /**
     * The square lattice of one world unit the free position search walks in a game without a map, scaled to the unit's size.
     */
    private static final @NotNull GridTopology PLAIN_LATTICE = new SquareGridTopology(1, 1, 1);
    /**
     * The world units a unit may stand away from its position at the previous phase end, beyond its top speed, before that position no longer bounds
     * its pushes (the unit was put elsewhere).
     */
    private static final int RELOCATION_MARGIN = 2;

    private static boolean containsPosition(@NotNull GridTopology grid, int x, int y) {
        return grid.contains(grid.findColumn(x, y), grid.findRow(x, y));
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard collision system is not attached.");
        }

        return value;
    }


    private final int searchDistance;
    private final int pushDistance;

    private final @NotNull UnitFilter blockerFilter;
    private final @NotNull UnitFilter contactFilter;
    private final @NotNull UnitFilter structureFilter;
    private final @NotNull UnitList candidates;
    private final @NotNull UnitList contacts;
    private final @NotNull UnitList structures;
    private final @NotNull CellRange walkCells;

    private @Nullable UnitBounds bounds;
    private @Nullable TerrainGrid terrain;
    private @NotNull GridTopology searchLattice;
    private @Nullable TerrainLayer @NotNull [] passabilities;

    private @Nullable HookList<BlockingHook> blockingHooks;
    private @Nullable SpatialIndex spatialIndex;
    private @Nullable MovementSystem movement;
    private @Nullable EntityPool<Unit> units;
    private @Nullable UnitLayerRules layerRules;

    private @Nullable Unit searchedUnit;
    private @Nullable Unit pushSource;
    private int pushChangeX;
    private int pushChangeY;

    private @Nullable IntColumn slides;
    private @Nullable IntColumn originsX;
    private @Nullable IntColumn originsY;

    /**
     * Creates a {@link StandardCollisionSystem} instance that pushes units apart by {@link #DEFAULT_PUSH_DISTANCE}; it serves nothing until it is
     * attached.
     *
     * @param searchDistance the largest distance in world units from the requested position at which a free position is searched
     */
    public StandardCollisionSystem(int searchDistance) {
        this(searchDistance, DEFAULT_PUSH_DISTANCE);
    }

    /**
     * Creates a {@link StandardCollisionSystem} instance; it serves nothing until it is attached.
     *
     * @param searchDistance the largest distance in world units from the requested position at which a free position is searched
     * @param pushDistance   the largest distance in world units overlapping units are pushed apart per tick, at least {@code 1}
     * @throws IllegalArgumentException if the push distance is below {@code 1}
     */
    public StandardCollisionSystem(int searchDistance, int pushDistance) {
        if (pushDistance < 1) {
            throw Exceptions.newIllegalArgumentException("The push distance {0} is below 1.", pushDistance);
        }

        this.searchDistance = searchDistance;
        this.pushDistance   = pushDistance;

        this.blockerFilter   = this::isSearchBlocker;
        this.contactFilter   = this::isContact;
        this.structureFilter = this::isStructureInPushWay;
        this.candidates      = new UnitList(1);
        this.contacts        = new UnitList(MAXIMUM_CONTACTS);
        this.structures      = new UnitList(1);
        this.walkCells       = new CellRange();

        this.bounds        = null;
        this.terrain       = null;
        this.searchLattice = PLAIN_LATTICE;
        this.passabilities = new TerrainLayer[0];

        this.blockingHooks = null;
        this.spatialIndex  = null;
        this.movement      = null;
        this.units         = null;
        this.layerRules    = null;

        this.searchedUnit = null;
        this.pushSource   = null;
        this.pushChangeX  = 0;
        this.pushChangeY  = 0;

        this.slides   = null;
        this.originsX = null;
        this.originsY = null;
    }

    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the unit columns of the remembered slide and of the position at the previous phase end.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, SLIDE);
        registrar.addColumn(Unit.KIND, ORIGIN_X);
        registrar.addColumn(Unit.KIND, ORIGIN_Y);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit bounds, the terrain and topology of the map and the passability of every movement layer, the
     * {@link CollisionSystem#BLOCKING} hooks, the spatial index, the movement system, the unit pool with the columns of the remembered slide and
     * the position at the previous phase end of each unit, and the unit type table.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        MapModel map = game.findMap();
        TerrainGrid mapTerrain = map != null ? map.getTerrain() : null;
        TypeRegistry<MovementLayer> layers = game.getContent().getDefinition().getTypes(MovementLayer.KIND);

        this.bounds        = game.getUnitBounds();
        this.terrain       = mapTerrain;
        this.searchLattice = map != null ? map.getTopology() : PLAIN_LATTICE;
        this.passabilities = new TerrainLayer[layers.getCount()];

        if (mapTerrain != null) {
            for (int index = 0; index < layers.getCount(); index++) {
                this.passabilities[index] = mapTerrain.findPassability(layers.get(index));
            }
        }

        this.blockingHooks = game.getHooks(CollisionSystem.BLOCKING);
        this.spatialIndex  = game.getSystem(SpatialIndex.KEY);
        this.movement      = game.getSystem(MovementSystem.KEY);
        this.units         = game.getPool(Unit.KIND);
        this.layerRules    = new UnitLayerRules(game.getContent());

        this.slides   = this.units.getColumn(SLIDE);
        this.originsX = this.units.getColumn(ORIGIN_X);
        this.originsY = this.units.getColumn(ORIGIN_Y);
    }

    /**
     * Checks whether one unit blocks the movement of another.
     *
     * @param unit      the moving unit
     * @param otherUnit the unit in the way
     * @return {@code true} if the other unit blocks the moving unit, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isBlocking(@NotNull Unit unit, @NotNull Unit otherUnit) {
        HookList<BlockingHook> hooks = requireAttached(this.blockingHooks);

        if (otherUnit == unit || !this.getBounds().isPlaced(otherUnit)) {
            return false;
        }

        for (int index = 0; index < hooks.size(); index++) {
            CollisionAnswer answer = hooks.get(index).answerBlocking(unit, otherUnit);

            if (answer != CollisionAnswer.NONE) {
                return answer == CollisionAnswer.BLOCKS;
            }
        }

        return true;
    }

    /**
     * Finds a free position for a unit near a position, within the search area of the implementation: the requested
     * position itself if the unit can stand there, else the nearest free one the search meets.
     *
     * @param unit     the unit to put down
     * @param x        the x coordinate to search around
     * @param y        the y coordinate to search around
     * @param position receives the found position
     * @return {@code true} if a free position was found and written, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean findFreePosition(@NotNull Unit unit, int x, int y, @NotNull MutablePoint position) {
        SpatialIndex index = requireAttached(this.spatialIndex);
        GridTopology lattice = this.searchLattice;
        int stepX = Math.max(this.getBounds().getWidth(unit), 1);
        int stepY = Math.max(this.getBounds().getHeight(unit), 1);
        int ringCount = this.searchDistance / Math.min(stepX, stepY);
        int originX = lattice.getCenterX(0, 0);
        int originY = lattice.getCenterY(0, 0);

        this.searchedUnit = unit;

        try {
            for (int ring = 0; ring <= ringCount; ring++) {
                for (int cell = 0; cell < lattice.getRingCellCount(ring); cell++) {
                    int column = lattice.getRingColumn(0, 0, ring, cell);
                    int row = lattice.getRingRow(0, 0, ring, cell);
                    long offsetX = (long) (lattice.getCenterX(column, row) - originX) * stepX / lattice.getCellWidth();
                    long offsetY = (long) (lattice.getCenterY(column, row) - originY) * stepY / lattice.getCellHeight();

                    if (this.tryPosition(index, unit, (int) (x + offsetX), (int) (y + offsetY), position)) {
                        return true;
                    }
                }
            }

            return false;
        } finally {
            this.searchedUnit = null;
        }
    }

    /**
     * Makes a unit immovable for other units: pushing does not move it until it moves again by itself.
     * <p>
     * The unit stops: its next speed becomes {@code 0}, the movement system stops it (its speed becomes {@code 0}) and sets its destination to
     * its position, then it is marked immovable ({@link MotionState#isImmovable}).
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void makeImmovable(@NotNull Unit unit) {
        MovementSystem attachedMovement = requireAttached(this.movement);

        this.getMotion().setNextSpeed(unit, 0);
        attachedMovement.stop(unit);
        attachedMovement.setDestination(unit, unit.getPositionX(), unit.getPositionY());
        this.getMotion().setImmovable(unit, true);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Pushes the overlapping ground units apart, as the class description says, then keeps every unit's position as the point that bounds its
     * pushes in the next tick. A unit that stands farther from its kept point than its top speed allows was put there (created, or moved by a
     * rule), so its current position bounds its pushes instead.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);
        SpatialIndex index = requireAttached(this.spatialIndex);

        for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
            int slot = unit.getIndex();
            int reach = (Math.max(this.getMotion().getTopSpeed(unit), MINIMUM_PUSH_SPEED) >> FixedPointUtils.FRACTION_BITS) + RELOCATION_MARGIN;

            if (Math.abs(unit.getPositionX() - requireAttached(this.originsX).get(slot)) > reach || Math.abs(unit.getPositionY() - requireAttached(this.originsY).get(slot)) > reach) {
                requireAttached(this.originsX).set(slot, unit.getPositionX());
                requireAttached(this.originsY).set(slot, unit.getPositionY());
            }
        }

        for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
            if (this.isPushable(unit)) {
                this.leaveUnwalkableCell(unit);
                this.separate(index, unit);
            }
        }

        for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
            int slot = unit.getIndex();

            requireAttached(this.originsX).set(slot, unit.getPositionX());
            requireAttached(this.originsY).set(slot, unit.getPositionY());
        }
    }

    /**
     * Checks whether the phase pushes a unit when it overlaps another.
     *
     * @param unit the unit
     * @return {@code true} if the unit is placed, can move, is not immovable, moves on a layer with collision and is no structure, {@code false}
     *         otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean isPushable(@NotNull Unit unit) {
        if (!this.getBounds().isPlaced(unit) || this.getMotion().isImmovable(unit) || this.getMotion().getTopSpeed(unit) == 0) {
            return false;
        }

        UnitLayerRules rules = requireAttached(this.layerRules);
        UnitType type = unit.getType();

        return rules.hasCollision(type) && !rules.hasTag(type, UnitTag.STRUCTURE);
    }

    private void separate(@NotNull SpatialIndex index, @NotNull Unit unit) {
        UnitList found = this.contacts;
        int slot = unit.getIndex();
        int previousSlide = requireAttached(this.slides).get(slot);

        requireAttached(this.slides).set(slot, NO_SLIDE);

        this.searchedUnit = unit;

        try {
            index.findInRectangle(this.getBounds().getLeft(unit), this.getBounds().getTop(unit), this.getBounds().getRight(unit), this.getBounds().getBottom(unit),
                                  this.contactFilter, found);
        } finally {
            this.searchedUnit = null;
        }

        for (int position = 0; position < found.size(); position++) {
            Unit other = found.get(position);
            boolean otherPushable = this.isPushable(other);

            if (otherPushable && other.getIndex() < unit.getIndex()) {
                continue;
            }

            int overlapX = Math.min(this.getBounds().getRight(unit), this.getBounds().getRight(other)) -
                           Math.max(this.getBounds().getLeft(unit), this.getBounds().getLeft(other)) + 1;
            int overlapY = Math.min(this.getBounds().getBottom(unit), this.getBounds().getBottom(other)) -
                           Math.max(this.getBounds().getTop(unit), this.getBounds().getTop(other)) + 1;

            if (overlapX <= 0 || overlapY <= 0) {
                continue;
            }

            boolean horizontal = overlapX <= overlapY;
            int push = Math.min(horizontal ? overlapX : overlapY, this.pushDistance);
            int unitCenter = horizontal ? unit.getPositionX() : unit.getPositionY();
            int otherCenter = horizontal ? other.getPositionX() : other.getPositionY();
            int sign = unitCenter != otherCenter ? Integer.signum(unitCenter - otherCenter) : unit.getIndex() < other.getIndex() ? -1 : 1;

            boolean unitIdle = this.isIdle(unit);

            if (!otherPushable) {
                this.push(unit, horizontal, sign * push, other);

                int slide = unitIdle ? NO_SLIDE : this.slideAround(unit, other, horizontal, previousSlide);

                if (slide != NO_SLIDE) {
                    requireAttached(this.slides).set(slot, slide);
                }

                continue;
            }

            boolean otherIdle = this.isIdle(other);

            if (unitIdle && otherIdle && (horizontal ? overlapX : overlapY) <= IDLE_OVERLAP_TOLERANCE) {
                continue;
            }

            if (unitIdle && !otherIdle) {
                this.push(unit, horizontal, sign * push, other);
                this.slideAround(other, unit, horizontal, NO_SLIDE);
            } else if (otherIdle && !unitIdle) {
                this.push(other, horizontal, -sign * push, unit);

                int slide = this.slideAround(unit, other, horizontal, previousSlide);

                if (slide != NO_SLIDE) {
                    requireAttached(this.slides).set(slot, slide);
                }
            } else if (!unitIdle && this.isFollowing(unit, other)) {
                this.push(unit, horizontal, sign * push, other);
            } else if (!unitIdle && this.isFollowing(other, unit)) {
                this.push(other, horizontal, -sign * push, unit);
            } else {
                int otherShare = push / PUSH_SHARE_DIVISOR;

                this.push(unit, horizontal, sign * (push - otherShare), other);
                this.push(other, horizontal, -sign * otherShare, unit);

                if (!unitIdle) {
                    this.passRight(unit, other, horizontal);
                    this.passRight(other, unit, horizontal);
                }
            }
        }
    }

    private boolean isIdle(@NotNull Unit unit) {
        return requireAttached(this.movement).isAtDestination(unit);
    }

    /**
     * Checks whether a moving unit follows another moving unit: both go the same way and the follower's velocity points at the other unit.
     */
    private boolean isFollowing(@NotNull Unit follower, @NotNull Unit leader) {
        long sameWay = (long) this.getMotion().getVelocityX(follower) * this.getMotion().getVelocityX(leader) + (long) this.getMotion().getVelocityY(follower) * this.getMotion().getVelocityY(leader);
        long towardsLeader = (long) this.getMotion().getVelocityX(follower) * (leader.getPositionX() - follower.getPositionX()) +
                             (long) this.getMotion().getVelocityY(follower) * (leader.getPositionY() - follower.getPositionY());

        return sameWay > 0 && towardsLeader > 0;
    }

    /**
     * Steers a moving unit that runs head-on into another unit along the push axis around it, as the class description says: the same way as in
     * the previous tick if it slid across this axis then, otherwise the way its velocity goes across the axis, or for a velocity straight along
     * the axis away from the other unit's position (for equal positions towards the lower coordinate for the lower slot). A slide is its sign
     * times {@link #SLIDE_VERTICAL} or {@link #SLIDE_HORIZONTAL}.
     *
     * @return the slide of this tick, {@link #NO_SLIDE} if the unit does not run head-on into the other unit
     */
    private int slideAround(@NotNull Unit unit, @NotNull Unit other, boolean pushHorizontal, int previousSlide) {
        if (!this.isHeadOn(unit, other, pushHorizontal)) {
            return NO_SLIDE;
        }

        int axis = pushHorizontal ? SLIDE_VERTICAL : SLIDE_HORIZONTAL;
        int crossVelocity = pushHorizontal ? this.getMotion().getVelocityY(unit) : this.getMotion().getVelocityX(unit);
        int unitCenter = pushHorizontal ? unit.getPositionY() : unit.getPositionX();
        int otherCenter = pushHorizontal ? other.getPositionY() : other.getPositionX();
        int sign;

        if (Math.abs(previousSlide) == axis) {
            sign = Integer.signum(previousSlide);
        } else if (crossVelocity != 0) {
            sign = Integer.signum(crossVelocity);
        } else if (unitCenter != otherCenter) {
            sign = Integer.signum(unitCenter - otherCenter);
        } else {
            sign = unit.getIndex() < other.getIndex() ? -1 : 1;
        }

        this.slide(unit, other, pushHorizontal, sign);

        return sign * axis;
    }

    /**
     * Steers a moving unit that runs head-on into another moving unit to its right-hand side across the push axis, so that two units that meet
     * pass each other.
     */
    private void passRight(@NotNull Unit unit, @NotNull Unit other, boolean pushHorizontal) {
        if (!this.isHeadOn(unit, other, pushHorizontal)) {
            return;
        }

        // The right-hand side of a velocity (x, y) with y downward is (-y, x).
        int sign = pushHorizontal ? Integer.signum(this.getMotion().getVelocityX(unit)) : -Integer.signum(this.getMotion().getVelocityY(unit));

        this.slide(unit, other, pushHorizontal, sign);
    }

    private boolean isHeadOn(@NotNull Unit unit, @NotNull Unit other, boolean pushHorizontal) {
        int velocity = pushHorizontal ? this.getMotion().getVelocityX(unit) : this.getMotion().getVelocityY(unit);
        int towardsOther = pushHorizontal ? other.getPositionX() - unit.getPositionX() : other.getPositionY() - unit.getPositionY();

        return (long) velocity * towardsOther > 0;
    }

    /**
     * Moves a unit that runs head-on into another unit back along the push axis by its move towards the other unit in this tick, then across
     * the axis by the push distance the way of the sign.
     */
    private void slide(@NotNull Unit unit, @NotNull Unit other, boolean pushHorizontal, int sign) {
        int slot = unit.getIndex();
        int progress = pushHorizontal ? unit.getPositionX() - requireAttached(this.originsX).get(slot) : unit.getPositionY() - requireAttached(this.originsY).get(slot);
        int towardsOther = pushHorizontal ? other.getPositionX() - unit.getPositionX() : other.getPositionY() - unit.getPositionY();

        if ((long) progress * towardsOther > 0) {
            this.push(unit, pushHorizontal, -progress, other);
        }

        this.push(unit, !pushHorizontal, sign * this.pushDistance, other);
    }

    /**
     * Moves a pushable unit along one axis, shortened to the speed bound of the class description; a push onto unwalkable terrain or towards a
     * unit that cannot be pushed in its way, other than the source of the push, does not happen.
     *
     * @param unit       the pushed unit
     * @param horizontal whether the push goes along the horizontal axis
     * @param distance   the signed distance in world units
     * @param source     the unit the push comes from
     */
    private void push(@NotNull Unit unit, boolean horizontal, int distance, @NotNull Unit source) {
        int bounded = this.limitToSpeed(unit, horizontal, distance);

        if (bounded == 0) {
            return;
        }

        int changeX = horizontal ? bounded : 0;
        int changeY = horizontal ? 0 : bounded;

        if (!this.isPassable(unit, unit.getPositionX() + changeX, unit.getPositionY() + changeY) ||
            this.isStructureInWay(unit, changeX, changeY, source)) {
            return;
        }

        boolean idle = this.isIdle(unit);

        unit.setPosition(unit.getPositionX() + changeX, unit.getPositionY() + changeY);
        requireAttached(this.spatialIndex).relocate(unit, changeX, changeY);

        if (idle) {
            requireAttached(this.movement).stop(unit);
        }
    }

    /**
     * Shortens a push so that the unit stays within its top speed (at least one world unit per tick) of its position at the previous phase end; a push
     * back towards that position is never shortened below it.
     *
     * @return the shortened signed distance
     */
    private int limitToSpeed(@NotNull Unit unit, boolean horizontal, int distance) {
        int slot = unit.getIndex();
        long speed = Math.max(this.getMotion().getTopSpeed(unit), MINIMUM_PUSH_SPEED);
        int along = horizontal ? unit.getPositionX() - requireAttached(this.originsX).get(slot) : unit.getPositionY() - requireAttached(this.originsY).get(slot);
        long across = (long) (horizontal ? unit.getPositionY() - requireAttached(this.originsY).get(slot)
                                         : unit.getPositionX() - requireAttached(this.originsX).get(slot)) << FixedPointUtils.FRACTION_BITS;
        long remaining = speed * speed - across * across;
        int limit = remaining > 0 ? (int) (IntegerMathUtils.squareRoot(remaining) >> FixedPointUtils.FRACTION_BITS) : 0;

        if (distance > 0) {
            return Math.clamp(limit - along, 0, distance);
        }

        return Math.clamp(-limit - along, distance, 0);
    }

    /**
     * Checks whether a unit moved by a change would move towards a unit that cannot be pushed whose bounds it would overlap, other than the
     * source of the push.
     */
    private boolean isStructureInWay(@NotNull Unit unit, int changeX, int changeY, @NotNull Unit source) {
        this.searchedUnit = unit;
        this.pushSource   = source;
        this.pushChangeX  = changeX;
        this.pushChangeY  = changeY;

        try {
            requireAttached(this.spatialIndex).findInRectangle(this.getBounds().getLeft(unit) + changeX, this.getBounds().getTop(unit) + changeY,
                                                               this.getBounds().getRight(unit) + changeX, this.getBounds().getBottom(unit) + changeY,
                                                               this.structureFilter, this.structures);
        } finally {
            this.searchedUnit = null;
            this.pushSource   = null;
        }

        return !this.structures.isEmpty();
    }

    private boolean isStructureInPushWay(@NotNull Unit otherUnit) {
        Unit unit = this.searchedUnit;

        if (unit == null || otherUnit == this.pushSource || this.isPushable(otherUnit) || !this.isBlocking(unit, otherUnit)) {
            return false;
        }

        long towardsOther = (long) this.pushChangeX * (otherUnit.getPositionX() - unit.getPositionX()) +
                            (long) this.pushChangeY * (otherUnit.getPositionY() - unit.getPositionY());

        return towardsOther > 0;
    }

    private boolean tryPosition(@NotNull SpatialIndex index, @NotNull Unit unit, int x, int y, @NotNull MutablePoint position) {
        int horizontalChange = x - this.getBounds().getCenterX(unit);
        int verticalChange = y - this.getBounds().getCenterY(unit);
        int left = this.getBounds().getLeft(unit) + horizontalChange;
        int top = this.getBounds().getTop(unit) + verticalChange;
        int right = this.getBounds().getRight(unit) + horizontalChange;
        int bottom = this.getBounds().getBottom(unit) + verticalChange;
        UnitList found = this.candidates;

        index.findInRectangle(left, top, right, bottom, this.blockerFilter, found);

        if (!found.isEmpty() || !this.isPassable(unit, left, top, right, bottom)) {
            return false;
        }

        position.set(x, y);

        return true;
    }

    /**
     * Moves a unit whose position lies on a walk cell its movement layer does not pass to the center of the nearest passable walk cell: the cells
     * on the rings of the walk grid around the unit's cell, ring by ring up to {@value #MAXIMUM_ESCAPE_RING}, each ring in the topology's ring
     * order.
     */
    private void leaveUnwalkableCell(@NotNull Unit unit) {
        TerrainGrid attachedTerrain = this.terrain;

        if (attachedTerrain == null || this.isPassable(unit, unit.getPositionX(), unit.getPositionY())) {
            return;
        }

        GridTopology walkGrid = attachedTerrain.getWalkGrid();
        int column = walkGrid.findColumn(unit.getPositionX(), unit.getPositionY());
        int row = walkGrid.findRow(unit.getPositionX(), unit.getPositionY());

        for (int ring = 1; ring <= MAXIMUM_ESCAPE_RING; ring++) {
            for (int cell = 0; cell < walkGrid.getRingCellCount(ring); cell++) {
                int ringColumn = walkGrid.getRingColumn(column, row, ring, cell);
                int ringRow = walkGrid.getRingRow(column, row, ring, cell);
                int centerX = walkGrid.getCenterX(ringColumn, ringRow);
                int centerY = walkGrid.getCenterY(ringColumn, ringRow);

                if (walkGrid.contains(ringColumn, ringRow) && this.isPassable(unit, centerX, centerY)) {
                    int changeX = centerX - unit.getPositionX();
                    int changeY = centerY - unit.getPositionY();

                    unit.setPosition(centerX, centerY);
                    requireAttached(this.spatialIndex).relocate(unit, changeX, changeY);

                    return;
                }
            }
        }
    }

    /**
     * Finds the passability of the movement layer of a unit.
     *
     * @return the passability, or {@code null} if the unit passes everywhere: the game has no terrain or the unit's layer has no pathing
     */
    private @Nullable TerrainLayer findPassability(@NotNull Unit unit) {
        UnitLayerRules rules = requireAttached(this.layerRules);
        UnitType type = unit.getType();

        if (this.terrain == null || !rules.hasPathing(type)) {
            return null;
        }

        return this.passabilities[rules.getLayerIndex(type)];
    }

    /**
     * Checks whether the movement layer of a unit passes the walk cell of a position; a layer the terrain has no passability for passes none.
     */
    private boolean isPassable(@NotNull Unit unit, int x, int y) {
        TerrainGrid attachedTerrain = this.terrain;

        if (attachedTerrain == null || !requireAttached(this.layerRules).hasPathing(unit.getType())) {
            return true;
        }

        TerrainLayer passability = this.findPassability(unit);
        GridTopology walkGrid = attachedTerrain.getWalkGrid();

        return passability != null && passability.isSet(walkGrid.findColumn(x, y), walkGrid.findRow(x, y));
    }

    /**
     * Checks whether the movement layer of a unit passes every walk cell under a rectangle.
     */
    private boolean isPassable(@NotNull Unit unit, int left, int top, int right, int bottom) {
        TerrainGrid attachedTerrain = this.terrain;

        if (attachedTerrain == null || !requireAttached(this.layerRules).hasPathing(unit.getType())) {
            return true;
        }

        TerrainLayer passability = this.findPassability(unit);
        GridTopology walkGrid = attachedTerrain.getWalkGrid();
        CellRange range = this.walkCells;

        if (passability == null || !containsPosition(walkGrid, left, top) || !containsPosition(walkGrid, right, top) ||
            !containsPosition(walkGrid, left, bottom) || !containsPosition(walkGrid, right, bottom)) {
            return false;
        }

        range.set(walkGrid, left, top, right, bottom);

        for (int row = range.getFirstRow(); row <= range.getLastRow(); row++) {
            for (int column = range.getFirstColumn(); column <= range.getLastColumn(); column++) {
                if (walkGrid.overlaps(column, row, left, top, right, bottom) && !passability.isSet(column, row)) {
                    return false;
                }
            }
        }

        return true;
    }

    private boolean isSearchBlocker(@NotNull Unit otherUnit) {
        Unit unit = this.searchedUnit;

        return unit != null && this.isBlocking(unit, otherUnit);
    }

    private boolean isContact(@NotNull Unit otherUnit) {
        Unit unit = this.searchedUnit;

        if (unit == null || !this.isBlocking(unit, otherUnit)) {
            return false;
        }

        return requireAttached(this.layerRules).isColliding(unit.getType(), otherUnit.getType());
    }

    private @NotNull UnitBounds getBounds() {
        return requireAttached(this.bounds);
    }

    private @NotNull MotionState getMotion() {
        return requireAttached(this.movement).getMotionState();
    }
}
