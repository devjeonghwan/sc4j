package org.fogofwarlabs.sc4j.engine.rollback;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.TimeUnit;

/**
 * Chooses the local input delay and mode from the measured costs, the engine default {@link DelayPolicy}. Every {@value #EVALUATION_INTERVAL}
 * ticks it converts the worst round trip time into the ticks an input travels one way and chooses:
 * <ul>
 *     <li>rollback mode, if the room allows it and this machine can afford it: a delay of {@value #ROLLBACK_DELAY} tick, longer only when the
 *     one-way ticks exceed the room's rollback depth; affordable means a snapshot capture plus a restore and the re-simulation of the
 *     predicted ticks fit {@value #BUDGET_PERCENT}% of a tick's time;</li>
 *     <li>delay mode otherwise: a delay of the one-way ticks plus {@value #DELAY_MARGIN}, so the remote inputs usually arrive in time.</li>
 * </ul>
 * The delay never exceeds the room's maximum. Before the first round trip measurement, or while the tick time is not set, the policy keeps the
 * current choice.
 */
public final class AdaptiveDelayPolicy implements DelayPolicy {
    /**
     * The ticks between two choices.
     */
    public static final int EVALUATION_INTERVAL = 48;
    /**
     * The input delay of rollback mode while the one-way ticks fit the rollback depth.
     */
    public static final int ROLLBACK_DELAY = 1;
    /**
     * The ticks of delay mode beyond the one-way ticks.
     */
    public static final int DELAY_MARGIN = 1;
    /**
     * The share of a tick's time that the rollback work of one tick may take, in percent.
     */
    public static final int BUDGET_PERCENT = 50;

    private static final long PERCENT = 100L;

    /**
     * Creates an {@link AdaptiveDelayPolicy} instance.
     */
    public AdaptiveDelayPolicy() {
    }


    /**
     * Chooses the delay and the mode for the local inputs from the given tick on: at every evaluation interval from the measured round
     * trip time and costs, otherwise the current choice.
     *
     * @param tick     the tick whose local input the session stamps next
     * @param costs    what the session measured
     * @param settings the room's rules
     * @param current  the current choice
     * @return the choice, {@code current} to keep it
     */
    @Override
    public @NotNull DelayChoice choose(int tick, @NotNull RollbackCosts costs, @NotNull RollbackSettings settings, @NotNull DelayChoice current) {
        long roundTripMillis = costs.getRoundTripMillis();
        long tickMillis = costs.getTickMillis();

        if (tick % EVALUATION_INTERVAL != 0 || roundTripMillis == RollbackCosts.UNKNOWN || tickMillis == RollbackCosts.UNKNOWN) {
            return current;
        }

        int oneWayTicks = (int) Math.ceilDiv(roundTripMillis, 2L * tickMillis);
        int maximumDelay = settings.getMaximumDelay();

        if (settings.isRollbackAllowed()) {
            int delay = Math.min(Math.max(ROLLBACK_DELAY, oneWayTicks - settings.getMaximumRollbackTicks()), maximumDelay);
            int predictedTicks = Math.max(0, oneWayTicks - delay);

            if (predictedTicks <= settings.getMaximumRollbackTicks() && this.isAffordable(costs, predictedTicks)) {
                return this.keepEqual(current, new DelayChoice(delay, InputMode.ROLLBACK));
            }
        }

        return this.keepEqual(current, new DelayChoice(Math.min(oneWayTicks + DELAY_MARGIN, maximumDelay), InputMode.DELAY));
    }

    private boolean isAffordable(@NotNull RollbackCosts costs, int predictedTicks) {
        long capture = costs.getCaptureNanos();
        long restore = costs.getRestoreNanos();
        long simulation = costs.getSimulationNanos();

        if (capture == RollbackCosts.UNKNOWN || simulation == RollbackCosts.UNKNOWN) {
            return true;
        }

        long work = capture + (restore == RollbackCosts.UNKNOWN ? capture : restore) + predictedTicks * simulation;
        long budget = TimeUnit.MILLISECONDS.toNanos(costs.getTickMillis()) * BUDGET_PERCENT / PERCENT;

        return work <= budget;
    }

    private @NotNull DelayChoice keepEqual(@NotNull DelayChoice current, @NotNull DelayChoice chosen) {
        return chosen.equals(current) ? current : chosen;
    }
}
