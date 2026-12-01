package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.TrainUnitCommandType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Trains a unit type at a selected producer: an action without a target that submits one {@link TrainUnitCommandType} command for the first
 * selected unit of the local player the game's rules let train the type now ({@link PlayerActions#checkTraining}). The game checks the command
 * again when it runs. The action is refused ({@link #findRefusal}) while no selected unit may train the type, with the verdict of the first
 * selected unit that could train it but not now (a full queue, a missing resource or capacity), else of the first selected unit of the player.
 */
public final class TrainAction implements CommandAction {
    private final @NotNull Game game;
    private final @NotNull TrainUnitCommandType commandType;
    private final @NotNull UnitType unitType;

    private final @NotNull PlayerActions actions;
    private final @NotNull ProductionSystem production;
    private final @NotNull RefusalCache refusals;
    private final @NotNull RefusalCache warnings;

    /**
     * Creates a {@link TrainAction} instance.
     *
     * @param game        the game the selected units belong to
     * @param commandType the training command of the mod's command stream
     * @param unitType    the unit type to train
     */
    public TrainAction(@NotNull Game game, @NotNull TrainUnitCommandType commandType, @NotNull UnitType unitType) {
        this.game        = game;
        this.commandType = commandType;
        this.unitType    = unitType;

        this.actions    = game.getPlayerActions();
        this.production = game.getSystem(ProductionSystem.KEY);
        this.refusals   = new RefusalCache();
        this.warnings   = new RefusalCache();
    }

    /**
     * @return the unit type to train
     */
    public @NotNull UnitType getUnitType() {
        return this.unitType;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once: training runs at once
     */
    @Override
    public boolean isTargeted() {
        return false;
    }

    /**
     * Returns the resources the action spends.
     *
     * @return the cost of the unit type in the game's production system
     */
    @Override
    public @NotNull ResourceCost getCost() {
        return this.production.getCost(this.unitType);
    }

    /**
     * Returns the capacity of each kind the action's unit uses.
     *
     * @return the capacity amounts of the unit type in the game's production system
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return this.production.getCapacityCost(this.unitType);
    }


    /**
     * Submits the action's commands. A targeted action is still the waiting action of the translator's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     * <p>
     * Submits one training command for the first selected unit of the local player that may train the type now; training always joins the
     * producer's queue.
     *
     * @param translator the translator: the local player, the selection and the command sink
     * @param target     the target the player pointed at, or {@code null} for an action without a target
     * @param queued     whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if the action took the target (or ran without one), {@code false} if it refused the target: here if no selected unit may train the type
     */
    @Override
    public boolean issue(@NotNull CommandTranslator translator, @Nullable CommandTarget target, boolean queued) {
        Unit producer = this.findProducer(translator);

        if (producer == null) {
            return false;
        }

        translator.getSink().submit(translator.getPlayer(), this.commandType, this.commandType.create(this.game, producer, this.unitType));

        return true;
    }

    /**
     * Finds why the action cannot run now for the translator's player and selection, for example a missing requirement or resource.
     * <p>
     * Without a selected unit that may train the type now, the verdict of the game's rules for the first selected unit of the player that could
     * train it but not now, else for the first selected unit of the player.
     *
     * @param translator the translator: the local player and the selection
     * @return the refusal, or {@code null} if the action may run
     */
    @Override
    public @Nullable CommandRefusal findRefusal(@NotNull CommandTranslator translator) {
        Player player = translator.getPlayer();
        ActionVerdict refused = null;

        for (Unit unit : translator.getSelection().getUnits()) {
            if (unit.getOwner() != player || unit.getType() == null) {
                continue;
            }

            ActionVerdict verdict = this.actions.checkTraining(player, unit, this.unitType);

            if (verdict.isAllowed()) {
                return null;
            }

            if (verdict.getReason() != ActionVerdict.Reason.MISSING_REQUIREMENT && verdict.getReason() != ActionVerdict.Reason.UNSUPPORTED) {
                return this.refusals.toRefusal(verdict);
            }

            refused = refused != null ? refused : verdict;
        }

        return refused != null ? this.refusals.toRefusal(refused) : null;
    }

    /**
     * Finds why the result of the action, which may run now, will wait, for example the missing capacity of a unit that a production queues
     * without holding the capacity first. The command card shows it in the button's tooltip.
     * <p>
     * Warns of the capacity the queued unit would wait for at the producer the action trains at ({@link ProductionSystem#checkWaiting}).
     *
     * @param translator the translator: the local player and the selection
     * @return the refusal of the missing capacity if the queued unit will wait for it, {@code null} otherwise
     */
    @Override
    public @Nullable CommandRefusal findWarning(@NotNull CommandTranslator translator) {
        Unit producer = this.findProducer(translator);

        return producer != null ? this.warnings.toRefusal(this.production.checkWaiting(producer, this.unitType)) : null;
    }

    private @Nullable Unit findProducer(@NotNull CommandTranslator translator) {
        Player player = translator.getPlayer();

        for (Unit unit : translator.getSelection().getUnits()) {
            if (unit.getOwner() == player && this.actions.checkTraining(player, unit, this.unitType).isAllowed()) {
                return unit;
            }
        }

        return null;
    }
}
