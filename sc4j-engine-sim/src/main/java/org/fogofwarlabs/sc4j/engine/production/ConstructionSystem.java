package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds buildings with workers: a worker gets the order to construct a building at a site, walks there and places it by the placement rules
 * ({@link #getPlacementRules()}); the building then stands under construction until the system's tick phase completes it, unless its construction
 * is cancelled. Commands and computer players order constructions through the player actions
 * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions}); the worker's build order behavior ({@link BuildBehavior}) carries the steps out.
 * <p>
 * Whether a worker may build a type is one check ({@link #checkConstruction}), with the site's verdict when a site is named; the order, the
 * placement, the client's buttons and footprint and the computer players read it. A game without construction system gets
 * {@link NoConstruction}, under which no worker builds.
 * <p>
 * Positions are world units; a site is the center of the building's footprint.
 * <p>
 * Determinism contract: a placement checks the building and spends its cost in that order and changes nothing when the check fails;
 * {@link #cancelConstruction} refunds in the implementation's documented share; the operations draw no random value and allocate nothing. The
 * queries and checks change nothing.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
 */
public interface ConstructionSystem extends GameSystem {
    /**
     * The key of the construction system.
     */
    @NotNull SystemKey<ConstructionSystem> KEY = SystemKey.of("construction", ConstructionSystem.class);

    /**
     * @return the rules of where buildings may stand
     */
    @NotNull PlacementRules getPlacementRules();

    /**
     * Returns the building type a worker is ordered to construct.
     *
     * @param worker the worker
     * @return the building type, or {@code null} for none
     */
    @Nullable UnitType getConstructionType(@NotNull Unit worker);

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return the building, or {@code null} if the worker has placed none or it left the game
     */
    @Nullable Unit getConstructedBuilding(@NotNull Unit worker);

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return the remaining ticks, {@code 0} for a unit that is not under construction
     */
    int getConstructionRemainingTime(@NotNull Unit building);

    /**
     * Returns the ticks the construction of a building takes in all, so that its progress is the share of this time that has passed.
     *
     * @param building the building
     * @return the ticks of the construction, {@code 0} for a unit that is not under construction
     */
    int getConstructionTotalTime(@NotNull Unit building);

    /**
     * Returns what constructing a building type costs.
     *
     * @param type the building type
     * @return the cost
     */
    @NotNull ResourceCost getCost(@NotNull UnitType type);


    /**
     * Checks whether a worker may construct a building type now, wherever its site will be, by the rules {@link #orderConstruction} applies. The
     * owner of the worker is the player the check is for.
     *
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#ALLOWED} if the worker may construct the type, else why not
     */
    @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type);

    /**
     * Checks whether a worker may construct a building type at a site now: {@link #checkConstruction(Unit, UnitType)}, then the site by the
     * placement rules with the worker as the builder of the site, as {@link #placeBuilding} checks it.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the building could be placed there now, else why not
     */
    @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y);

    /**
     * Checks whether a worker is close enough to a building site to place the building.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param reach  the largest distance in world units between the worker and the footprint
     * @return {@code true} if the worker is within the reach of the footprint, {@code false} otherwise
     */
    boolean isNearSite(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach);

    /**
     * Orders a worker to construct a building at a site after checking it ({@link #checkConstruction(Unit, UnitType)}): the worker goes there and
     * places the building; the cost is spent when the building is placed.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order, else why not, and nothing changed
     */
    @NotNull ActionVerdict orderConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y);

    /**
     * Places a building under construction for a worker's owner at a site after checking it ({@link #checkConstruction(Unit, UnitType, int, int)})
     * and spending its cost; the step of the worker's build order that reached the site.
     *
     * @param worker the worker, the actor of the check
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return the building, or {@code null} if no building is placed
     */
    @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y);

    /**
     * Sets the building a worker constructs, after the worker placed it and stays by it.
     *
     * @param worker   the worker
     * @param building the building
     */
    void setConstructedBuilding(@NotNull Unit worker, @NotNull Unit building);

    /**
     * Clears the construction type and the constructed building of a worker, when its build order ends.
     *
     * @param worker the worker
     */
    void clearConstruction(@NotNull Unit worker);

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game.
     *
     * @param building the building
     * @return {@code true} if the construction was cancelled, {@code false} if the unit is not under construction
     */
    boolean cancelConstruction(@NotNull Unit building);
}
