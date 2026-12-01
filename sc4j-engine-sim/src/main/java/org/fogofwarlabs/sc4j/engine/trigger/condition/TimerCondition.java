package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerTimers;
import org.jetbrains.annotations.NotNull;

/**
 * Holds when the ticks a timer of the trigger system still counts down ({@link TriggerTimers#get}) compare with a number of ticks, through the
 * timers of the context ({@link TriggerContext#requireTimers}). It does not hold for a timer the trigger system does not have.
 */
public final class TimerCondition implements TriggerCondition {
    private final int timer;
    private final @NotNull Comparison comparison;
    private final int ticks;

    /**
     * Creates a {@link TimerCondition} instance.
     *
     * @param timer      the timer index, at least {@code 0}
     * @param comparison how the remaining ticks compare with the ticks
     * @param ticks      the ticks
     */
    public TimerCondition(int timer, @NotNull Comparison comparison, int ticks) {
        this.timer      = timer;
        this.comparison = comparison;
        this.ticks      = ticks;
    }

    /**
     * @return the timer index
     */
    public int getTimer() {
        return this.timer;
    }

    /**
     * @return how the remaining ticks compare with the ticks
     */
    public @NotNull Comparison getComparison() {
        return this.comparison;
    }

    /**
     * @return the ticks the remaining ticks are compared with
     */
    public int getTicks() {
        return this.ticks;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Compares the remaining ticks of the timer with the ticks.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     * @throws IllegalStateException if the context has no timers
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        TriggerTimers timers = context.requireTimers();

        return this.timer >= 0 && this.timer < timers.getCount() && this.comparison.test(timers.get(this.timer), this.ticks);
    }
}
