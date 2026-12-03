package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Carries what a {@link TriggerCondition} or {@link TriggerAction} reads besides its own fields while a trigger system evaluates triggers: the
 * game (its systems, unit lifecycle, player relations and outcome), the player whose triggers run and the time the waits count down by in the
 * update that runs, which states the wait unit of the triggers ({@link #getWaitCountdown()}). A game keeps further state of its triggers
 * (switches, counters) in its own system and reaches it through the game.
 * <p>
 * The timers ({@link TriggerTimers}) and the messages ({@link TriggerMessages}) are optional services: a context without them returns
 * {@code null} from {@link #findTimers} and {@link #findMessages}, which it does not need to override. The engine conditions and actions that
 * use a service get it through {@link #requireTimers} or {@link #requireMessages} and fail without it; the others run on any context.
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
     * Returns the time by which the trigger system counts the waits of its running triggers down in the update that runs ({@link TriggerWait}),
     * in the wait unit of its triggers: the unit of the wait actions' times
     * ({@link org.fogofwarlabs.sc4j.engine.trigger.action.WaitAction}) and of the remaining waits. A game whose waits count another unit than
     * ticks gives the time of an update in its unit, which may change from one update to the next, such as the duration of a tick at the game
     * speed.
     * <p>
     * The default returns {@code 1}: waits in ticks, counted down by a trigger system that runs every tick.
     *
     * @return the time of the update, in the wait unit
     */
    default int getWaitCountdown() {
        return 1;
    }

    /**
     * Finds the timers of the trigger system.
     * <p>
     * The default returns {@code null}: a trigger system without timers.
     *
     * @return the timers, or {@code null} if the trigger system has none
     */
    default @Nullable TriggerTimers findTimers() {
        return null;
    }

    /**
     * Returns the timers of the trigger system.
     *
     * @return the timers
     * @throws IllegalStateException if the trigger system has no timers
     */
    default @NotNull TriggerTimers requireTimers() {
        TriggerTimers timers = this.findTimers();

        if (timers == null) {
            throw Exceptions.newIllegalStateException("The trigger context {0} has no timers.", this.getClass().getName());
        }

        return timers;
    }

    /**
     * Finds where the messages of triggers go.
     * <p>
     * The default returns {@code null}: a trigger system without messages.
     *
     * @return the messages, or {@code null} if the trigger system has none
     */
    default @Nullable TriggerMessages findMessages() {
        return null;
    }

    /**
     * Returns where the messages of triggers go.
     *
     * @return the messages
     * @throws IllegalStateException if the trigger system has no messages
     */
    default @NotNull TriggerMessages requireMessages() {
        TriggerMessages messages = this.findMessages();

        if (messages == null) {
            throw Exceptions.newIllegalStateException("The trigger context {0} has no messages.", this.getClass().getName());
        }

        return messages;
    }
}
