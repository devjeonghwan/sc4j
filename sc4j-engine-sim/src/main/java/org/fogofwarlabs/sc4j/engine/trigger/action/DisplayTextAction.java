package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Displays a text to a player ({@link TriggerContext#displayMessage}). It does nothing when the player selector names no player of the game, and
 * always finishes.
 */
public final class DisplayTextAction implements TriggerAction {
    private final @NotNull PlayerSelector player;
    private final @NotNull String text;

    /**
     * Creates a {@link DisplayTextAction} instance.
     *
     * @param player the player the text is for
     * @param text   the text
     */
    public DisplayTextAction(@NotNull PlayerSelector player, @NotNull String text) {
        this.player = player;
        this.text   = text;
    }

    /**
     * @return the player the text is for
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the text
     */
    public @NotNull String getText() {
        return this.text;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Displays the text to the player.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Player resolved = this.player.resolve(context);

        if (resolved != null) {
            context.displayMessage(resolved, this.text);
        }

        return true;
    }
}
