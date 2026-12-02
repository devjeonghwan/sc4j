package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the execution state of one trigger for one player: the action the next run resumes at, the wait of a wait action, whether the trigger
 * repeats and whether it is done. A trigger system keeps one running trigger per trigger and player and hands it to the actions
 * ({@link TriggerAction#execute}); an action that does not finish keeps its state here between runs.
 * <p>
 * The engine default is {@link StandardRunningTrigger}, which holds the state in its own fields. A game that keeps the execution state of its
 * triggers in its own memory, such as execution flags and an action cursor that the game's memory writes change, implements this interface over
 * that memory: the engine actions then run on the game's state, and the standard trigger system walks it when the game creates its running
 * triggers ({@link StandardTriggerSystem.Builder#setRunningTriggerFactory}).
 * <p>
 * Determinism contract: the getters read only the state of the game; the setters change only that state and allocate nothing.
 */
public interface RunningTrigger {
    /**
     * @return the trigger
     */
    @NotNull Trigger getTrigger();

    /**
     * @return the player the trigger runs for
     */
    @NotNull Player getPlayer();

    /**
     * @return the index of the action the next run resumes at, {@code 0} when the trigger tests its conditions first
     */
    int getActionIndex();

    /**
     * Sets the index of the action the next run resumes at.
     *
     * @param actionIndex the action index, {@code 0} to test the conditions first
     */
    void setActionIndex(int actionIndex);

    /**
     * @return {@code true} if a wait action of the trigger is waiting, {@code false} otherwise
     */
    boolean isWaiting();

    /**
     * @return the ticks the waiting action still waits
     */
    int getWaitRemaining();

    /**
     * Sets the wait of a wait action.
     *
     * @param waiting       whether the action waits
     * @param waitRemaining the ticks it still waits
     */
    void setWait(boolean waiting, int waitRemaining);

    /**
     * @return {@code true} if the trigger runs again each time its conditions hold, {@code false} if it is done after one run
     */
    boolean isRepeating();

    /**
     * Sets whether the trigger runs again each time its conditions hold.
     *
     * @param repeating whether the trigger repeats
     */
    void setRepeating(boolean repeating);

    /**
     * @return {@code true} if the trigger ran and does not repeat, so it does not run again, {@code false} otherwise
     */
    boolean isDone();

    /**
     * Sets whether the trigger is done.
     *
     * @param done whether the trigger is done
     */
    void setDone(boolean done);
}
