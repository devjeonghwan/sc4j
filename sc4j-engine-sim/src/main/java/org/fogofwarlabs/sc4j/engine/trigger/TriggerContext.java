package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Carries what a {@link TriggerCondition} or {@link TriggerAction} reads besides its own fields while a trigger system evaluates triggers: the
 * game (its systems, unit lifecycle, player relations and outcome), the player whose triggers run, the timers of the trigger system and where its
 * messages go. A game keeps further state of its triggers (switches, counters) in its own system and reaches it through the game.
 * <p>
 * A trigger system keeps one context per game and updates it while it walks the triggers; a condition or action reads it only during the
 * call and does not keep it.
 */
public interface TriggerContext {
    /**
     * @return the game whose triggers run
     */
    @NotNull Game getGame();

    /**
     * @return the player whose triggers run, or {@code null} outside the triggers of a player
     */
    @Nullable Player getCurrentPlayer();

    /**
     * @return the timers of the trigger system
     */
    @NotNull TriggerTimers getTimers();

    /**
     * Displays a message of a trigger to a player: an event of the simulation, which a client shows as text.
     *
     * @param player the player the message is for
     * @param text   the text
     */
    void displayMessage(@NotNull Player player, @NotNull String text);
}
