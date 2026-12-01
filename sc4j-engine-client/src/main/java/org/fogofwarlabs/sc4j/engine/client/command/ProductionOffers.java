package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Decides what the game's rules let a unit make, now or later: the offers of a command card. A unit type, tech or upgrade is offered to a unit
 * that makes it (today a unit type only to a unit of its faction, a type without faction, such as a neutral resource container, to none) and
 * whose requirement for it is attainable
 * ({@link org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult#isAttainable}); a unit type is constructed when the construction rules
 * take it as a building ({@link PlayerActions#checkConstruction} does not answer {@link ActionVerdict.Reason#INVALID_TARGET} or
 * {@link ActionVerdict.Reason#UNSUPPORTED}), else trained at a unit with a production queue. A producer is a unit that may train a unit type.
 * The client decides no rule itself: the requirement system and the systems' checks do.
 */
public final class ProductionOffers {
    private final @NotNull Game game;
    private final @NotNull PlayerActions actions;
    private final @NotNull RequirementSystem requirements;
    private final @NotNull ProductionSystem production;
    private final @NotNull TypeTable<UnitType> unitTypes;

    /**
     * Creates a {@link ProductionOffers} instance.
     *
     * @param game the game
     */
    public ProductionOffers(@NotNull Game game) {
        this.game         = game;
        this.actions      = game.getPlayerActions();
        this.requirements = game.getSystem(RequirementSystem.KEY);
        this.production   = game.getSystem(ProductionSystem.KEY);
        this.unitTypes    = game.getContent().getTable(UnitType.KIND);
    }

    /**
     * Checks whether a unit of a player is offered the construction of a unit type.
     *
     * @param player the player
     * @param unit   the unit
     * @param type   the unit type
     * @return {@code true} if the unit makes the type, its requirement is attainable for the unit and the construction rules take the type,
     *         {@code false} otherwise
     */
    public boolean isConstructionOffered(@NotNull Player player, @NotNull Unit unit, @NotNull UnitType type) {
        return this.isOffered(RequirementAction.BUILD_UNIT, type, player, unit) && this.isConstructed(player, unit, type);
    }

    /**
     * Checks whether a unit of a player is offered the training of a unit type.
     *
     * @param player the player
     * @param unit   the unit
     * @param type   the unit type
     * @return {@code true} if the unit has a production queue, makes the type, the type's requirement is attainable for the unit and the type is
     *         not constructed, {@code false} otherwise
     */
    public boolean isTrainingOffered(@NotNull Player player, @NotNull Unit unit, @NotNull UnitType type) {
        return this.production.getQueueCapacity(unit) > 0 &&
               this.isOffered(RequirementAction.BUILD_UNIT, type, player, unit) &&
               !this.isConstructed(player, unit, type);
    }

    /**
     * Checks whether a unit of a player is offered the research of a tech.
     *
     * @param player the player
     * @param unit   the unit
     * @param tech   the tech
     * @return {@code true} if the tech's research requirement is attainable for the unit, {@code false} otherwise
     */
    public boolean isResearchOffered(@NotNull Player player, @NotNull Unit unit, @NotNull TechType tech) {
        return this.isOffered(RequirementAction.RESEARCH_TECH, tech, player, unit);
    }

    /**
     * Checks whether a unit of a player is offered the research of an upgrade's next level.
     *
     * @param player  the player
     * @param unit    the unit
     * @param upgrade the upgrade
     * @return {@code true} if the upgrade's research requirement is attainable for the unit, {@code false} otherwise
     */
    public boolean isUpgradeOffered(@NotNull Player player, @NotNull Unit unit, @NotNull UpgradeType upgrade) {
        return this.isOffered(RequirementAction.RESEARCH_UPGRADE, upgrade, player, unit);
    }

    /**
     * Checks whether a unit is a producer: it has an owner and is offered the training of a unit type.
     *
     * @param unit the unit
     * @return {@code true} if the unit trains units, {@code false} otherwise
     */
    public boolean isProducer(@NotNull Unit unit) {
        Player owner = unit.getOwner();

        if (owner == null || unit.getType() == null) {
            return false;
        }

        for (UnitType type : this.game.getContent().getDefinition().getTypes(UnitType.KIND).getTypes()) {
            if (this.isTrainingOffered(owner, unit, type)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks whether a unit makes a content type: the one question of what a unit produces, researches or upgrades. Today the client answers it
     * by the faction of unit types (a unit makes a unit type of its own faction, and every tech and upgrade); the simulation's answer replaces
     * this method's body.
     */
    private boolean isMadeBy(@NotNull Unit unit, @NotNull ContentType type) {
        if (!(type instanceof UnitType unitType)) {
            return true;
        }

        UnitType actorType = unit.getType();
        Faction faction = actorType != null ? this.unitTypes.get(UnitProperties.FACTION, actorType) : null;

        return faction != null && this.unitTypes.get(UnitProperties.FACTION, unitType) == faction;
    }

    /**
     * Checks whether a unit of a player is offered a content type: the unit makes it ({@link #isMadeBy}) and the requirement of the action is
     * attainable for the unit.
     */
    private <T extends ContentType> boolean isOffered(@NotNull RequirementAction<T> action, @NotNull T type,
                                                      @NotNull Player player, @NotNull Unit unit) {
        return this.isMadeBy(unit, type) && this.requirements.check(action, type, player, unit).isAttainable();
    }

    private boolean isConstructed(@NotNull Player player, @NotNull Unit unit, @NotNull UnitType type) {
        ActionVerdict.Reason reason = this.actions.checkConstruction(player, unit, type).getReason();

        return reason != ActionVerdict.Reason.INVALID_TARGET && reason != ActionVerdict.Reason.UNSUPPORTED;
    }
}
