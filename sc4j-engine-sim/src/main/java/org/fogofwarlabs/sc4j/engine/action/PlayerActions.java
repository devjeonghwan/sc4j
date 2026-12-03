package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceListProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderValidator;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Does what a player asks of the game: issue an order, train, research, upgrade, build, cancel, set a rally point, surrender. The engine commands
 * and the computer players act through it alike, so an action is validated once, by the same rules, whoever asks: the player must own the acting
 * unit, and the game's systems check the rest (the order validator of the order system, {@link OrderSystem#checkOrder}; requirements, costs,
 * capacity, queue room and sites, {@link ProductionSystem#checkTraining} and the other checks). Every action returns the verdict of what it did;
 * a refused action changes nothing. The checks without action tell the client and the computer players beforehand what an action would answer,
 * and the offers say what a unit makes at all, as the content of its type lists it ({@link #getTrainingOffers} and the others).
 * <p>
 * The game owns one ({@link Game#getPlayerActions()}); it uses the game's order, production, research, construction and rally point systems,
 * which are always registered (the game definition registers their defaults when a mod leaves one out).
 * <p>
 * Determinism contract: an action changes only what its system documents, draws no random value and allocates nothing, except a refused order
 * whose requirement is not met, which gets a new verdict ({@link OrderValidator}).
 */
public final class PlayerActions {
    private final @NotNull GameOutcome outcome;
    private final @NotNull ContentDefinition content;

    private final @NotNull OrderSystem orders;
    private final @NotNull ProductionSystem production;
    private final @NotNull ResearchSystem research;
    private final @NotNull ConstructionSystem construction;
    private final @NotNull RallyPoints rallyPoints;

    /**
     * Creates a {@link PlayerActions} instance for a game whose systems and outcome exist. Only the game creates its player actions.
     *
     * @param game the game
     */
    @ApiStatus.Internal
    public PlayerActions(@NotNull Game game) {
        this.outcome = game.getOutcome();
        this.content = game.getContentDefinition();

        this.orders       = game.getSystem(OrderSystem.KEY);
        this.production   = game.getSystem(ProductionSystem.KEY);
        this.research     = game.getSystem(ResearchSystem.KEY);
        this.construction = game.getSystem(ConstructionSystem.KEY);
        this.rallyPoints  = game.getSystem(RallyPoints.KEY);
    }

    /**
     * Returns the unit types a unit trains, as the content of its type lists them ({@link UnitProperties#TRAINS}): what a command card offers it
     * to train. Whether an offer is accepted now is {@link #checkTraining}; whether it can be met at all is the verdict's
     * {@link ActionVerdict#isAttainable()}. Allocates nothing.
     *
     * @param unit the unit
     * @return the unit types in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UnitType> getTrainingOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.TRAINS);
    }

    /**
     * Returns the building types a worker constructs, as the content of its type lists them ({@link UnitProperties#BUILDS}): what a command card
     * offers it to build. Whether an offer is accepted now is {@link #checkConstruction(Player, Unit, UnitType)}. Allocates nothing.
     *
     * @param worker the worker
     * @return the building types in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UnitType> getConstructionOffers(@NotNull Unit worker) {
        return this.getOffers(worker, UnitProperties.BUILDS);
    }

    /**
     * Returns the techs a unit researches, as the content of its type lists them ({@link UnitProperties#RESEARCHES}): what a command card offers
     * it to research. Whether an offer is accepted now is {@link #checkResearch}. Allocates nothing.
     *
     * @param unit the unit
     * @return the techs in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull TechType> getResearchOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.RESEARCHES);
    }

    /**
     * Returns the upgrades a unit researches the levels of, as the content of its type lists them ({@link UnitProperties#UPGRADES}): what a
     * command card offers it to upgrade. Whether an offer is accepted now is {@link #checkUpgrade}. Allocates nothing.
     *
     * @param unit the unit
     * @return the upgrades in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UpgradeType> getUpgradeOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.UPGRADES);
    }

    private <T extends ContentType> @NotNull List<@NotNull T> getOffers(@NotNull Unit unit, @NotNull ReferenceListProperty<T> property) {
        UnitType type = unit.getType();
        List<T> offers = type != null ? this.content.getDefinition(type).get(property) : null;

        return offers != null ? offers : List.of();
    }


    /**
     * Checks whether a player may give a unit an order: the player owns the unit, then the order system's check ({@link OrderSystem#checkOrder}).
     *
     * @param player    the player
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order would be given, else why not
     */
    public @NotNull ActionVerdict checkOrder(@NotNull Player player, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                             boolean queued) {
        return unit.getOwner() != player ? ActionVerdict.NOT_OWNED : this.orders.checkOrder(unit, orderType, target, queued);
    }

    /**
     * Checks whether a player may queue a unit type at a producer: the player owns the producer, then the production system's check
     * ({@link ProductionSystem#checkTraining}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     */
    public @NotNull ActionVerdict checkTraining(@NotNull Player player, @NotNull Unit producer, @NotNull UnitType type) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.production.checkTraining(producer, type);
    }

    /**
     * Checks whether a player may research a tech at a producer: the player owns the producer, then the research system's check
     * ({@link ResearchSystem#checkResearch}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research would start, else why not
     */
    public @NotNull ActionVerdict checkResearch(@NotNull Player player, @NotNull Unit producer, @NotNull TechType tech) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.research.checkResearch(producer, tech);
    }

    /**
     * Checks whether a player may research the next level of an upgrade at a producer: the player owns the producer, then the research system's
     * check ({@link ResearchSystem#checkUpgrade}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade would start, else why not
     */
    public @NotNull ActionVerdict checkUpgrade(@NotNull Player player, @NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.research.checkUpgrade(producer, upgrade);
    }

    /**
     * Checks whether a player may have a worker construct a building type, wherever its site will be: the player owns the worker, then the
     * construction system's check ({@link ConstructionSystem#checkConstruction(Unit, UnitType)}).
     *
     * @param player the player
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#ALLOWED} if the worker would get the order, else why not
     */
    public @NotNull ActionVerdict checkConstruction(@NotNull Player player, @NotNull Unit worker, @NotNull UnitType type) {
        return worker.getOwner() != player ? ActionVerdict.NOT_OWNED : this.construction.checkConstruction(worker, type);
    }

    /**
     * Checks whether a player's worker could place a building type at a site now: the player owns the worker, then the construction system's
     * check with the site ({@link ConstructionSystem#checkConstruction(Unit, UnitType, int, int)}).
     *
     * @param player the player
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the building could be placed there now, else why not
     */
    public @NotNull ActionVerdict checkConstruction(@NotNull Player player, @NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return worker.getOwner() != player ? ActionVerdict.NOT_OWNED : this.construction.checkConstruction(worker, type, x, y);
    }

    /**
     * Checks whether a player may set the rally point of a producer: the player owns the producer, then the rally points' check
     * ({@link RallyPoints#checkRallyPoint}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if the rally point would be set, else why not
     */
    public @NotNull ActionVerdict checkRallyPoint(@NotNull Player player, @NotNull Unit producer) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.rallyPoints.checkRallyPoint(producer);
    }


    /**
     * Gives a player's unit an order after checking that the player owns it; the order system checks and gives the order
     * ({@link OrderSystem#issue}): it replaces the unit's orders, or with {@code queued} is appended after them.
     *
     * @param player    the player
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order was given, {@link ActionVerdict#QUEUE_FULL} if the unit's order queue is full, else why
     *         not
     */
    public @NotNull ActionVerdict issueOrder(@NotNull Player player, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                             boolean queued) {
        return unit.getOwner() != player ? ActionVerdict.NOT_OWNED : this.orders.issue(unit, orderType, target, queued);
    }

    /**
     * Queues a unit type at a player's producer after checking that the player owns it; the production system checks and queues the entry
     * ({@link ProductionSystem#enqueueUnit}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was queued, else why not
     */
    public @NotNull ActionVerdict train(@NotNull Player player, @NotNull Unit producer, @NotNull UnitType type) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.production.enqueueUnit(producer, type);
    }

    /**
     * Starts researching a tech at a player's producer after checking that the player owns it; the research system checks and starts the research
     * ({@link ResearchSystem#startResearch}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started, else why not
     */
    public @NotNull ActionVerdict research(@NotNull Player player, @NotNull Unit producer, @NotNull TechType tech) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.research.startResearch(producer, tech);
    }

    /**
     * Starts the next level of an upgrade at a player's producer after checking that the player owns it; the research system checks and starts the
     * upgrade ({@link ResearchSystem#startUpgrade}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started, else why not
     */
    public @NotNull ActionVerdict upgrade(@NotNull Player player, @NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.research.startUpgrade(producer, upgrade);
    }

    /**
     * Orders a player's worker to construct a building at a site after checking that the player owns it; the construction system checks and
     * orders the construction ({@link ConstructionSystem#orderConstruction}).
     *
     * @param player the player
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order, else why not
     */
    public @NotNull ActionVerdict build(@NotNull Player player, @NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return worker.getOwner() != player ? ActionVerdict.NOT_OWNED : this.construction.orderConstruction(worker, type, x, y);
    }

    /**
     * Cancels what a player's producer makes: for a building under construction its construction ({@link ConstructionSystem#cancelConstruction}),
     * whatever the slot, for any other unit the entry in a slot of its queue ({@link ProductionSystem#cancel}).
     *
     * @param player   the player
     * @param producer the producing unit or the building under construction
     * @param slot     the queue slot
     * @return {@link ActionVerdict#ALLOWED} if something was cancelled, {@link ActionVerdict#INVALID_TARGET} if there was nothing to cancel, else
     *         why not
     */
    public @NotNull ActionVerdict cancel(@NotNull Player player, @NotNull Unit producer, int slot) {
        if (producer.getOwner() != player) {
            return ActionVerdict.NOT_OWNED;
        }

        boolean cancelled = producer.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION
                            ? this.construction.cancelConstruction(producer)
                            : this.production.cancel(producer, slot);

        return cancelled ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }

    /**
     * Cancels the research of a player's producer ({@link ResearchSystem#cancelResearch}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if a research was cancelled, {@link ActionVerdict#INVALID_TARGET} if the producer researches nothing,
     *         else why not
     */
    public @NotNull ActionVerdict cancelResearch(@NotNull Player player, @NotNull Unit producer) {
        if (producer.getOwner() != player) {
            return ActionVerdict.NOT_OWNED;
        }

        return this.research.cancelResearch(producer) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }

    /**
     * Sets the rally point of a player's producer after checking that the player owns it; the rally points check and set it
     * ({@link RallyPoints#setRallyPoint}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not
     */
    public @NotNull ActionVerdict setRallyPoint(@NotNull Player player, @NotNull Unit producer, int x, int y) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.rallyPoints.setRallyPoint(producer, x, y);
    }

    /**
     * Sets the rally point of a player's producer on a unit after checking that the player owns the producer; the rally points check and set it
     * ({@link RallyPoints#setRallyTarget}).
     *
     * @param player   the player
     * @param producer the producing unit
     * @param target   the target unit
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not
     */
    public @NotNull ActionVerdict setRallyTarget(@NotNull Player player, @NotNull Unit producer, @NotNull Unit target) {
        return producer.getOwner() != player ? ActionVerdict.NOT_OWNED : this.rallyPoints.setRallyTarget(producer, target);
    }

    /**
     * Makes a player lose: decides a defeat for the player in the outcome of the game ({@link GameOutcome#decide}); a player decided before keeps
     * its outcome.
     *
     * @param player the player
     * @return {@link ActionVerdict#ALLOWED} if the defeat was decided, {@link ActionVerdict#INVALID_TARGET} if the player was decided before
     */
    public @NotNull ActionVerdict surrender(@NotNull Player player) {
        return this.outcome.decide(player, PlayerOutcome.DEFEAT) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }
}
