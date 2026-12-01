package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps one rally point per producing unit in unit columns and sends each unit a producer makes there with a rally order: the engine default
 * {@link RallyPoints}. A mod registers it under {@link RallyPoints#KEY} with the order type of its moves; the system declares its unit columns
 * ({@link #declareColumns}).
 * {@snippet :
 * builder.useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(move));
 *}
 * <p>
 * Every unit with an owner may have a rally point. A unit sent to its producer's rally point gets the rally order on the point
 * ({@link OrderSystem#assignOrder}).
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached. Its state is in its unit columns, which the
 * unit pool mixes into the state hash.
 */
public final class StandardRallyPoints implements RallyPoints {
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

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard rally points are not attached.");
        }

        return value;
    }

    private final @NotNull OrderType rallyOrder;

    private final @NotNull MutableOrderTarget rallyTarget;

    private @Nullable OrderSystem orders;
    private @Nullable BooleanColumn rallyPointsSet;
    private @Nullable IntColumn rallyPointsX;
    private @Nullable IntColumn rallyPointsY;

    /**
     * Creates a {@link StandardRallyPoints} instance; it is attached to its game afterwards.
     *
     * @param rallyOrder the order a made unit gets towards its producer's rally point
     */
    public StandardRallyPoints(@NotNull OrderType rallyOrder) {
        this.rallyOrder = rallyOrder;

        this.rallyTarget = new MutableOrderTarget();

        this.orders         = null;
        this.rallyPointsSet = null;
        this.rallyPointsX   = null;
        this.rallyPointsY   = null;
    }

    /**
     * @return the order a made unit gets towards its producer's rally point
     */
    public @NotNull OrderType getRallyOrder() {
        return this.rallyOrder;
    }

    /**
     * Reads the rally point of a producer.
     *
     * @param producer the producing unit
     * @param point    receives the rally point
     * @return {@code true} if the producer has a rally point and it was written, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean getRallyPoint(@NotNull Unit producer, @NotNull MutablePoint point) {
        int index = producer.getIndex();

        if (!requireAttached(this.rallyPointsSet).get(index)) {
            return false;
        }

        point.set(requireAttached(this.rallyPointsX).get(index), requireAttached(this.rallyPointsY).get(index));

        return true;
    }


    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the unit columns of the rally points: whether one is set and its coordinates.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, RALLY_POINT_SET);
        registrar.addColumn(Unit.KIND, RALLY_POINT_X);
        registrar.addColumn(Unit.KIND, RALLY_POINT_Y);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the order system and the unit pool with this system's columns.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.orders         = game.getSystem(OrderSystem.KEY);
        this.rallyPointsSet = pool.getColumn(RALLY_POINT_SET);
        this.rallyPointsX   = pool.getColumn(RALLY_POINT_X);
        this.rallyPointsY   = pool.getColumn(RALLY_POINT_Y);
    }

    /**
     * Checks whether a producer may have a rally point. The owner of the producer is the player the check is for.
     * <p>
     * Every unit with an owner may have one.
     *
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if a rally point can be set, else {@link ActionVerdict#NOT_OWNED} for a unit without owner
     */
    @Override
    public @NotNull ActionVerdict checkRallyPoint(@NotNull Unit producer) {
        return producer.getOwner() != null ? ActionVerdict.ALLOWED : ActionVerdict.NOT_OWNED;
    }

    /**
     * Sets the rally point of a producer after checking it ({@link #checkRallyPoint}): the units it makes from now on are sent there.
     *
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict setRallyPoint(@NotNull Unit producer, int x, int y) {
        ActionVerdict verdict = this.checkRallyPoint(producer);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        int index = producer.getIndex();

        requireAttached(this.rallyPointsSet).set(index, true);
        requireAttached(this.rallyPointsX).set(index, x);
        requireAttached(this.rallyPointsY).set(index, y);

        return verdict;
    }

    /**
     * Removes the rally point of a producer: the units it makes stay where they appear.
     *
     * @param producer the producing unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void clearRallyPoint(@NotNull Unit producer) {
        requireAttached(this.rallyPointsSet).set(producer.getIndex(), false);
    }

    /**
     * Sends a unit a producer made to the producer's rally point, if it has one.
     * <p>
     * The unit gets the rally order on the point.
     *
     * @param producer the producing unit
     * @param unit     the unit it made
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void sendToRallyPoint(@NotNull Unit producer, @NotNull Unit unit) {
        int index = producer.getIndex();

        if (!requireAttached(this.rallyPointsSet).get(index)) {
            return;
        }

        int rallyX = requireAttached(this.rallyPointsX).get(index);
        int rallyY = requireAttached(this.rallyPointsY).get(index);

        requireAttached(this.orders).assignOrder(unit, this.rallyOrder, this.rallyTarget.setPoint(rallyX, rallyY));
    }
}
