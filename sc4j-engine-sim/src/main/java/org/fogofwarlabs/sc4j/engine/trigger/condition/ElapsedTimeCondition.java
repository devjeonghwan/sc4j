package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Holds when the game time, the ticks that advanced the game ({@link GameClock#getGameTime()}), compares with a number of ticks.
 */
public final class ElapsedTimeCondition implements TriggerCondition {
    private final @NotNull Comparison comparison;
    private final int ticks;

    /**
     * Creates an {@link ElapsedTimeCondition} instance.
     *
     * @param comparison how the game time compares with the ticks
     * @param ticks      the ticks
     */
    public ElapsedTimeCondition(@NotNull Comparison comparison, int ticks) {
        this.comparison = comparison;
        this.ticks      = ticks;
    }

    /**
     * @return how the game time compares with the ticks
     */
    public @NotNull Comparison getComparison() {
        return this.comparison;
    }

    /**
     * @return the ticks the game time is compared with
     */
    public int getTicks() {
        return this.ticks;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Compares the game time with the ticks.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        return this.comparison.test(context.getGame().getClock().getGameTime(), this.ticks);
    }
}
