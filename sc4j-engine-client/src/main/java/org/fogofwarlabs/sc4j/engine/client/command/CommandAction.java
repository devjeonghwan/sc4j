package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the player's input into commands: a key binding or a button of the command card runs an action, which submits commands for the
 * selected units through the translator ({@link CommandTranslator#submit}). A targeted action first waits for the player to point at its target.
 * An action that costs something states its cost ({@link #getCost}, {@link #getCapacityCost}) and why it cannot run now ({@link #findRefusal}): the
 * verdict of the game's rules ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions}), never a check of its own; the translator does not run a
 * refused action, and the command card shows it disabled. An action that may run but whose result will wait says why ({@link #findWarning}), for
 * example a unit queued without the capacity it needs.
 */
public interface CommandAction {
    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    boolean isTargeted();

    /**
     * Submits the action's commands. A targeted action is still the waiting action of the translator's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     *
     * @param translator the translator: the local player, the selection and the command sink
     * @param target     the target the player pointed at, or {@code null} for an action without a target
     * @param queued     whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if the action took the target (or ran without one), {@code false} if it refused the target
     */
    boolean issue(@NotNull CommandTranslator translator, @Nullable CommandTarget target, boolean queued);

    /**
     * Returns the resources the action spends. The default spends none.
     *
     * @return the cost
     */
    default @NotNull ResourceCost getCost() {
        return ResourceCost.NONE;
    }

    /**
     * Returns the capacity of each kind the action's unit uses. The default uses none.
     *
     * @return the capacity amounts
     */
    default @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return TypeAmounts.empty();
    }

    /**
     * Finds why the action cannot run now for the translator's player and selection, for example a missing requirement or resource: the verdict
     * of the game's rules. The default is never refused.
     *
     * @param translator the translator: the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run
     */
    default @Nullable ActionVerdict findRefusal(@NotNull CommandTranslator translator) {
        return null;
    }

    /**
     * Finds why the result of the action, which may run now, will wait, for example the missing capacity of a unit that a production queues
     * without holding the capacity first: the verdict of the game's rules. The command card shows it in the button's tooltip. The default never
     * warns.
     *
     * @param translator the translator: the local player and the selection
     * @return the refused verdict of the wait, or {@code null} if the result will not wait
     */
    default @Nullable ActionVerdict findWarning(@NotNull CommandTranslator translator) {
        return null;
    }
}
