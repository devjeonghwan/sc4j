package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Waits a number of ticks: the trigger stops at the action, which keeps its wait in the running trigger ({@link RunningTrigger#setWait}), and the
 * action finishes in the run after the wait.
 */
public final class WaitAction implements TriggerAction {
    private final int ticks;

    /**
     * Creates a {@link WaitAction} instance.
     *
     * @param ticks the ticks to wait
     */
    public WaitAction(int ticks) {
        this.ticks = ticks;
    }

    /**
     * @return the ticks to wait
     */
    public int getTicks() {
        return this.ticks;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Starts the wait the first time and finishes once it ran out.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true} if the wait ran out, {@code false} while the trigger waits
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        if (!trigger.isWaiting()) {
            trigger.setWait(true, this.ticks);
        }

        if (trigger.getWaitRemaining() > 0) {
            return false;
        }

        trigger.setWait(false, 0);

        return true;
    }
}
