package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Walks a worker to a building site and places the building there: the engine behavior of a worker's build order, carried out by the steps of
 * the construction system ({@link ConstructionSystem#placeBuilding}, {@link ConstructionSystem#attachBuilder},
 * {@link ConstructionSystem#detachBuilder}). A mod registers it for each build order type of its construction settings
 * ({@link StandardConstructionSystem.Builder#setBuildOrder}, {@link StandardConstructionSystem.Builder#addBuildOrder}); the construction system
 * issues the order ({@link ConstructionSystem#orderConstruction}).
 * {@snippet :
 * behaviors.register(build, new BuildBehavior(game.getSystem(ConstructionSystem.KEY), 8, true));
 *}
 * <p>
 * The building type is the operand of the order ({@link ConstructionSystem#findConstructionType}) and the site is the order's target point, the
 * center of the building. When the order starts the worker constructs no building and the site is checked again by the placement rules with the
 * worker as builder; a site that does not take the building ends the order. A worker out of reach of the site
 * ({@link ConstructionSystem#isNearSite}) walks to it; a worker in reach stops and places the building. The order ends when the order has no
 * building type, the site is unreachable ({@link PathfindingSystem#isReachable}), the worker stands still out of reach or the placement fails. A
 * worker that stays ends the order once its building is no longer under construction; one that does not stay ends it after the placement. An
 * ended order detaches the worker from its building.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class BuildBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull ConstructionSystem construction;

    private final int reach;
    private final boolean builderStays;

    /**
     * Creates a {@link BuildBehavior} instance.
     *
     * @param construction the construction system of the game
     * @param reach        the largest distance in world units between a worker and the building's footprint at which it places the building
     * @param builderStays whether a worker stays by its building until it is complete
     */
    public BuildBehavior(@NotNull ConstructionSystem construction, int reach, boolean builderStays) {
        this.construction = construction;

        this.reach        = reach;
        this.builderStays = builderStays;
    }

    /**
     * Starts the build order of a unit: the unit constructs no building, and the order ends if its site does not take the building.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order starts
     */
    @Override
    public void start(@NotNull OrderContext context, @NotNull Unit unit) {
        this.construction.detachBuilder(unit);

        UnitType type = this.construction.findConstructionType(unit);

        if (type == null) {
            return;
        }

        OrderSystem orders = context.getOrders();
        int siteX = orders.getOrderTargetX(unit);
        int siteY = orders.getOrderTargetY(unit);

        if (!this.construction.getPlacementRules().checkSite(unit, type, siteX, siteY, null).isPlaceable()) {
            this.end(context, unit);
        }
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        Game game = context.getGame();
        Unit building = this.construction.getConstructedBuilding(unit);

        if (building != null) {
            if (!this.builderStays || building.getLifecycleState() != UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.end(context, unit);
            }

            return;
        }

        UnitType type = this.construction.findConstructionType(unit);

        if (type == null) {
            this.end(context, unit);

            return;
        }

        int siteX = context.getOrders().getOrderTargetX(unit);
        int siteY = context.getOrders().getOrderTargetY(unit);

        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.requireMotionState();

        if (!this.construction.isNearSite(unit, type, siteX, siteY, this.reach)) {
            if (!game.getSystem(PathfindingSystem.KEY).isReachable(unit, siteX, siteY)) {
                this.end(context, unit);
            } else if (motion.getMovementDestinationX(unit) != siteX || motion.getMovementDestinationY(unit) != siteY) {
                movement.setDestination(unit, siteX, siteY);
            } else if (movement.isAtDestination(unit)) {
                this.end(context, unit);
            }

            return;
        }

        movement.stop(unit);

        Unit placed = this.construction.placeBuilding(unit, type, siteX, siteY);

        if (placed == null || !this.builderStays) {
            this.end(context, unit);

            return;
        }

        this.construction.attachBuilder(unit, placed);
    }

    private void end(@NotNull OrderContext context, @NotNull Unit unit) {
        this.construction.detachBuilder(unit);
        context.getOrders().finishOrder(unit);
    }
}
