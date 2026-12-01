package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.CancelProductionCommandType;
import org.fogofwarlabs.sc4j.engine.production.CancelResearchCommandType;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Cancels what a selected unit makes: an action without a target that cancels, for the first selected unit of the local player that has
 * something to cancel ({@link #canCancel}), its construction, else the last entry of its production queue, else its research. The game refunds
 * by its rules. The queue panel cancels a chosen slot through the same action ({@link #cancelSlot}).
 */
public final class CancelAction implements CommandAction {
    private final @NotNull Game game;
    private final @NotNull CancelProductionCommandType commandType;
    private final @Nullable CancelResearchCommandType researchCommandType;

    private final @NotNull ProductionSystem production;
    private final @NotNull ResearchSystem research;

    /**
     * Creates a {@link CancelAction} instance.
     *
     * @param game                the game the selected units belong to
     * @param commandType         the cancel command of the mod's command stream (construction and queue slots)
     * @param researchCommandType the research cancel command of the mod's command stream, or {@code null} if research is not cancelled
     */
    public CancelAction(@NotNull Game game, @NotNull CancelProductionCommandType commandType, @Nullable CancelResearchCommandType researchCommandType) {
        this.game                = game;
        this.commandType         = commandType;
        this.researchCommandType = researchCommandType;

        this.production = game.getSystem(ProductionSystem.KEY);
        this.research   = game.getSystem(ResearchSystem.KEY);
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once: cancelling runs at once
     */
    @Override
    public boolean isTargeted() {
        return false;
    }

    /**
     * Checks whether a unit of a player has something the action cancels: a construction, a queue entry, or a research while the action has a
     * research cancel command.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the unit belongs to the player and has something to cancel, {@code false} otherwise
     */
    public boolean canCancel(@NotNull Player player, @NotNull Unit unit) {
        if (unit.getOwner() != player) {
            return false;
        }

        return unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION || this.production.getQueueLength(unit) > 0 ||
               this.researchCommandType != null && this.research.isResearching(unit);
    }


    /**
     * Submits the action's commands. A targeted action is still the waiting action of the translator's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     * <p>
     * Cancels, for the first selected unit of the local player that has something to cancel, its construction, else its queue's last entry,
     * else its research.
     *
     * @param translator the translator: the local player, the selection and the command sink
     * @param target     the target the player pointed at, or {@code null} for an action without a target
     * @param queued     whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if a cancel was submitted, {@code false} if no selected unit has something to cancel
     */
    @Override
    public boolean issue(@NotNull CommandTranslator translator, @Nullable CommandTarget target, boolean queued) {
        Player player = translator.requirePlayer();
        CancelResearchCommandType researchCancel = this.researchCommandType;

        for (Unit unit : translator.getSelection().getUnits()) {
            if (!this.canCancel(player, unit)) {
                continue;
            }

            if (unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.cancelSlot(translator, unit, 0);
            } else if (this.production.getQueueLength(unit) > 0) {
                this.cancelSlot(translator, unit, this.production.getQueueLength(unit) - 1);
            } else if (researchCancel != null) {
                translator.submit(researchCancel, researchCancel.create(this.game, unit));
            }

            return true;
        }

        return false;
    }

    /**
     * Cancels one slot of a producer: a queue entry, or slot {@code 0} of a building under construction, its construction.
     *
     * @param translator the translator: the local player and the command sink
     * @param producer   the producer
     * @param slot       the queue slot
     */
    public void cancelSlot(@NotNull CommandTranslator translator, @NotNull Unit producer, int slot) {
        translator.submit(this.commandType, this.commandType.create(this.game, producer, slot));
    }

    /**
     * Cancels the research of a producer, when the action has a research cancel command.
     *
     * @param translator the translator: the local player and the command sink
     * @param producer   the producer
     */
    public void cancelResearch(@NotNull CommandTranslator translator, @NotNull Unit producer) {
        CancelResearchCommandType researchCancel = this.researchCommandType;

        if (researchCancel != null) {
            translator.submit(researchCancel, researchCancel.create(this.game, producer));
        }
    }
}
