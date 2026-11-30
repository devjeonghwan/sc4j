package org.fogofwarlabs.sc4j.engine.rollback;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.TimeUnit;

/**
 * Chooses the local input delay and mode from the measured costs, the engine default {@link DelayPolicy}. Every {@value #EVALUATION_INTERVAL}
 * game loops it converts the worst round trip time into the game loops an input travels one way and chooses:
 * <ul>
 *     <li>rollback mode, if the room allows it and this machine can afford it: a delay of {@value #ROLLBACK_DELAY} loop, longer only when the
 *     one-way loops exceed the room's rollback depth; affordable means a snapshot capture plus a restore and the re-simulation of the
 *     predicted loops fit {@value #BUDGET_PERCENT}% of a game loop's time;</li>
 *     <li>delay mode otherwise: a delay of the one-way loops plus {@value #DELAY_MARGIN}, so the remote inputs usually arrive in time.</li>
 * </ul>
 * The delay never exceeds the room's maximum. Before the first round trip measurement the policy keeps the current choice.
 */
public final class AdaptiveDelayPolicy implements DelayPolicy {
    /**
     * The game loops between two choices.
     */
    public static final int EVALUATION_INTERVAL = 48;
    /**
     * The input delay of rollback mode while the one-way loops fit the rollback depth.
     */
    public static final int ROLLBACK_DELAY = 1;
    /**
     * The game loops of delay mode beyond the one-way loops.
     */
    public static final int DELAY_MARGIN = 1;
    /**
     * The share of a game loop's time that the rollback work of one loop may take, in percent.
     */
    public static final int BUDGET_PERCENT = 50;

    private static final long PERCENT = 100L;

    /**
     * Creates an {@link AdaptiveDelayPolicy} instance.
     */
    public AdaptiveDelayPolicy() {
    }


    /**
     * Chooses the delay and the mode for the local inputs from the given game loop on: at every evaluation interval from the measured round
     * trip time and costs, otherwise the current choice.
     *
     * @param loop     the game loop whose local input the session stamps next
     * @param costs    what the session measured
     * @param settings the room's rules
     * @param current  the current choice
     * @return the choice, {@code current} to keep it
     */
    @Override
    public @NotNull DelayChoice choose(int loop, @NotNull RollbackCosts costs, @NotNull RollbackSettings settings, @NotNull DelayChoice current) {
        long roundTripMillis = costs.getRoundTripMillis();

        if (loop % EVALUATION_INTERVAL != 0 || roundTripMillis == RollbackCosts.UNKNOWN) {
            return current;
        }

        int oneWayFrames = (int) Math.ceilDiv(roundTripMillis, 2L * costs.getFrameMillis());
        int maximumDelay = settings.getMaximumDelay();

        if (settings.isRollbackAllowed()) {
            int delay = Math.min(Math.max(ROLLBACK_DELAY, oneWayFrames - settings.getMaximumRollbackFrames()), maximumDelay);
            int predictedFrames = Math.max(0, oneWayFrames - delay);

            if (predictedFrames <= settings.getMaximumRollbackFrames() && this.isAffordable(costs, predictedFrames)) {
                return this.keepEqual(current, new DelayChoice(delay, InputMode.ROLLBACK));
            }
        }

        return this.keepEqual(current, new DelayChoice(Math.min(oneWayFrames + DELAY_MARGIN, maximumDelay), InputMode.DELAY));
    }

    private boolean isAffordable(@NotNull RollbackCosts costs, int predictedFrames) {
        long capture = costs.getCaptureNanos();
        long restore = costs.getRestoreNanos();
        long simulation = costs.getSimulationNanos();

        if (capture == RollbackCosts.UNKNOWN || simulation == RollbackCosts.UNKNOWN) {
            return true;
        }

        long work = capture + (restore == RollbackCosts.UNKNOWN ? capture : restore) + predictedFrames * simulation;
        long budget = TimeUnit.MILLISECONDS.toNanos(costs.getFrameMillis()) * BUDGET_PERCENT / PERCENT;

        return work <= budget;
    }

    private @NotNull DelayChoice keepEqual(@NotNull DelayChoice current, @NotNull DelayChoice chosen) {
        return chosen.equals(current) ? current : chosen;
    }
}
