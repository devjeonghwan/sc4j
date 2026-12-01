package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.MissingUnitResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Checks whether a player may make a unit type with an acting unit, the shared check of the actions that train and build ({@link TrainAction},
 * {@link ConstructAction}): the requirement system's build check with the actor, then each resource of the type's cost, then, when the production
 * takes it now, the capacity of each kind the type uses. It holds the type's cost from the unit type table and one refusal per resource kind of the
 * cost, so a check allocates nothing unless a requirement names a unit type the player lacks.
 */
public final class ProductionCheck {
    private final @NotNull Game game;
    private final @NotNull UnitType unitType;
    private final @NotNull ResourceCost cost;
    private final @NotNull TypeAmounts<CapacityKind> capacityCost;
    private final @NotNull CommandRefusal @NotNull [] resourceRefusals;
    private final @NotNull CommandRefusal @NotNull [] capacityRefusals;

    private @Nullable MissingUnitResult lastMissing;
    private @Nullable CommandRefusal lastMissingRefusal;

    /**
     * Creates a {@link ProductionCheck} instance.
     *
     * @param game     the game
     * @param unitType the unit type to make
     */
    public ProductionCheck(@NotNull Game game, @NotNull UnitType unitType) {
        TypeTable<UnitType> unitTypes = game.getContent().getTable(UnitType.KIND);
        List<ResourceKind> kinds = game.getContent().getDefinition().getTypes(ResourceKind.KIND).getTypes();
        List<CapacityKind> capacities = game.getContent().getDefinition().getTypes(CapacityKind.KIND).getTypes();
        ResourceCost.Builder builder = new ResourceCost.Builder();
        TypeAmounts.Builder<CapacityKind> capacityBuilder = new TypeAmounts.Builder<>();

        for (ResourceKind kind : kinds) {
            int amount = unitTypes.get(UnitProperties.COST, unitType, kind);

            if (amount > 0) {
                builder.add(kind, amount);
            }
        }

        for (CapacityKind kind : capacities) {
            int amount = unitTypes.get(UnitProperties.CAPACITY_USED, unitType, kind);

            if (amount > 0) {
                capacityBuilder.add(kind, amount);
            }
        }

        this.game             = game;
        this.unitType         = unitType;
        this.cost             = builder.build();
        this.capacityCost     = capacityBuilder.build();
        this.resourceRefusals = new CommandRefusal[this.cost.getCount()];
        this.capacityRefusals = new CommandRefusal[this.capacityCost.getCount()];

        for (int index = 0; index < this.cost.getCount(); index++) {
            this.resourceRefusals[index] = CommandRefusal.ofMissingResource(this.cost.getKind(index));
        }

        for (int index = 0; index < this.capacityCost.getCount(); index++) {
            this.capacityRefusals[index] = CommandRefusal.ofMissingCapacity(this.capacityCost.getType(index));
        }

        this.lastMissing        = null;
        this.lastMissingRefusal = null;
    }

    /**
     * @return the unit type to make
     */
    public @NotNull UnitType getUnitType() {
        return this.unitType;
    }

    /**
     * @return the resources making the unit type costs, the resource kinds it costs nothing of left out
     */
    public @NotNull ResourceCost getCost() {
        return this.cost;
    }

    /**
     * @return the capacity of each kind the unit type uses, the kinds it uses none of left out
     */
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return this.capacityCost;
    }


    /**
     * Checks the requirement of making the unit type with an acting unit; a game without requirement system allows it.
     *
     * @param player the player
     * @param actor  the acting unit
     * @return {@code true} if the requirement is met, {@code false} otherwise
     */
    public boolean isAllowed(@NotNull Player player, @NotNull Unit actor) {
        return !this.game.hasSystem(RequirementSystem.KEY) ||
               this.game.getSystem(RequirementSystem.KEY).check(RequirementAction.BUILD_UNIT, this.unitType, player, actor).isMet();
    }

    /**
     * Finds why the player may not make the unit type with an acting unit now: the requirement, then each resource of the cost, then each
     * capacity the unit type uses when it is checked.
     *
     * @param player        the player
     * @param actor         the acting unit
     * @param capacityTaken whether making the unit takes its capacity now, so missing capacity refuses it
     * @return the refusal, or {@code null} if the player may make it
     */
    public @Nullable CommandRefusal findRefusal(@NotNull Player player, @NotNull Unit actor, boolean capacityTaken) {
        if (this.game.hasSystem(RequirementSystem.KEY)) {
            RequirementResult result = this.game.getSystem(RequirementSystem.KEY).check(RequirementAction.BUILD_UNIT, this.unitType, player, actor);

            if (!result.isMet()) {
                return this.findRequirementRefusal(result);
            }
        }

        if (!this.game.hasSystem(EconomySystem.KEY)) {
            return null;
        }

        EconomySystem economy = this.game.getSystem(EconomySystem.KEY);

        for (int index = 0; index < this.cost.getCount(); index++) {
            if (economy.getAmount(player, this.cost.getKind(index)) < this.cost.getAmount(index)) {
                return this.resourceRefusals[index];
            }
        }

        Faction faction = this.game.getContent().getTable(UnitType.KIND).get(UnitProperties.FACTION, this.unitType);

        for (int index = 0; capacityTaken && index < this.capacityCost.getCount(); index++) {
            CapacityKind kind = this.capacityCost.getType(index);
            int used = economy.getCapacityUsed(player, kind, faction) + this.capacityCost.getAmount(index);

            if (used > economy.getCapacityProvided(player, kind, faction)) {
                return this.capacityRefusals[index];
            }
        }

        return null;
    }

    private @NotNull CommandRefusal findRequirementRefusal(@NotNull RequirementResult result) {
        if (!(result instanceof MissingUnitResult missing)) {
            return CommandRefusal.NOT_AVAILABLE;
        }

        CommandRefusal refusal = this.lastMissingRefusal;

        if (missing != this.lastMissing || refusal == null) {
            refusal                 = CommandRefusal.ofMissingUnit(missing.getUnitType());
            this.lastMissing        = missing;
            this.lastMissingRefusal = refusal;
        }

        return refusal;
    }
}
