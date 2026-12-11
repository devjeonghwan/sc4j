package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.TimeUnit;

/**
 * Chooses the local input delay and mode from the measured round trip time and costs; the engine default {@link DelayPolicy}.
 * <p>
 * It starts in rollback mode with a delay of {@value #ROLLBACK_DELAY} tick if the rules allow it, otherwise in delay mode with a delay of
 * {@value #INITIAL_DELAY} ticks. Every {@value #EVALUATION_MILLIS} ms of game time (at least every tick), at a change of the tick duration and
 * at the end of the opening, it converts half the worst round trip time into one-way ticks and chooses:
 * <ul>
 *     <li>rollback mode, if the rules allow it and the policy is not over the budget: the one-way ticks beyond the rollback target become
 *     delay, at least {@value #ROLLBACK_DELAY} tick, and the rest is predicted;</li>
 *     <li>delay mode otherwise, with a delay of the one-way ticks plus {@value #DELAY_MARGIN}.</li>
 * </ul>
 * The rollback target ({@link #setRollbackTarget}) applies after the opening, the opening target ({@link #setOpening}) during it; both are
 * capped by the rules' rollback depth. The delay never exceeds the rules' maximum. Before the first round trip measurement the current choice
 * is kept.
 * <p>
 * At every choice with rollback allowed, the policy compares the rollback work of one tick with shares of a tick's time: a tick's share of a
 * snapshot capture, a restore ({@link TimelineCosts#estimateRestoreNanos()}) and the re-simulation of the predicted ticks plus the snapshot
 * interval less one tick. After {@link #setDelayEvaluations delay evaluations} in a row over the budget ({@link #setBudgetPercent}) it is over
 * the budget and switches to delay mode ({@link #isOverBudget()}); after {@link #setRecoveryEvaluations recovery evaluations} in a row at or
 * below the recovery share ({@link #setRecoveryPercent}) it switches back. A choice compares only once the costs are warm: at least the
 * warm-up captures and simulated ticks ({@link #setWarmUp}) were measured since the game started or the mode last changed. The costs are
 * running averages ({@link TimelineCosts#AVERAGE_WEIGHT}), so the measurements before the warm-up weigh little in them. Each change of the
 * mode is logged with the measured costs.
 * <p>
 * A policy keeps the state of one game; each session needs its own instance.
 */
public final class AdaptiveDelayPolicy implements DelayPolicy {
    /**
     * The game time between two choices, in milliseconds.
     */
    public static final long EVALUATION_MILLIS = 2000L;
    /**
     * The fewest ticks of delay in rollback mode.
     */
    public static final int ROLLBACK_DELAY = 1;
    /**
     * The input delay of delay mode before the first choice.
     */
    public static final int INITIAL_DELAY = 2;
    /**
     * The ticks of delay mode beyond the one-way ticks.
     */
    public static final int DELAY_MARGIN = 1;
    /**
     * The rollback target of a policy that sets none: the rules' rollback depth.
     */
    public static final int DEPTH_TARGET = Integer.MAX_VALUE;
    /**
     * The budget of a policy that sets none: the share of a tick's time that the rollback work of one tick may take, in percent.
     */
    public static final int DEFAULT_BUDGET_PERCENT = 50;
    /**
     * The recovery share of a policy that sets none: the share of a tick's time at or below which the rollback work of one tick lets the policy
     * return to rollback mode, in percent.
     */
    public static final int DEFAULT_RECOVERY_PERCENT = 30;
    /**
     * The evaluations in a row over the budget after which a policy that sets none switches to delay mode.
     */
    public static final int DEFAULT_DELAY_EVALUATIONS = 3;
    /**
     * The evaluations in a row at or below the recovery share after which a policy that sets none returns to rollback mode.
     */
    public static final int DEFAULT_RECOVERY_EVALUATIONS = 3;
    /**
     * The snapshot captures a policy that sets none needs measured before it compares the rollback work.
     */
    public static final int DEFAULT_WARM_UP_CAPTURES = 32;
    /**
     * The simulated ticks a policy that sets none needs measured before it compares the rollback work.
     */
    public static final int DEFAULT_WARM_UP_TICKS = 96;

    private static final long PERCENT = 100L;

    private static final @NotNull Logger LOGGER = Logger.of(AdaptiveDelayPolicy.class);

    /**
     * Computes the rollback work of one tick in nanoseconds: a tick's share of a capture, a restore (measured or estimated) and the re-simulated
     * ticks; {@link TimelineCosts#UNKNOWN} while captures or simulation were not measured.
     */
    private static long computeWorkNanos(@NotNull TimelineCosts costs, int predictedTicks) {
        long capture = costs.getCaptureNanos();
        long restore = costs.estimateRestoreNanos();
        long simulation = costs.getSimulationNanos();
        int interval = costs.getSnapshotInterval();

        if (capture == TimelineCosts.UNKNOWN || simulation == TimelineCosts.UNKNOWN) {
            return TimelineCosts.UNKNOWN;
        }

        long resimulatedTicks = predictedTicks + interval - 1L;

        return capture / interval + restore + resimulatedTicks * simulation;
    }


    private int rollbackTarget;

    private int openingTarget;
    private long openingMillis;

    private int budgetPercent;
    private int recoveryPercent;
    private int delayEvaluations;
    private int recoveryEvaluations;

    private int warmUpCaptures;
    private int warmUpTicks;

    private boolean overBudget;
    private int evaluationCount;
    private long changeCaptureCount;
    private long changeSimulationCount;

    /**
     * Creates an {@link AdaptiveDelayPolicy} instance with the rules' rollback depth as its target, no opening, and the default budget, recovery
     * share, evaluations and warm-up.
     */
    public AdaptiveDelayPolicy() {
        this.rollbackTarget = DEPTH_TARGET;

        this.openingTarget = DEPTH_TARGET;
        this.openingMillis = 0L;

        this.budgetPercent       = DEFAULT_BUDGET_PERCENT;
        this.recoveryPercent     = DEFAULT_RECOVERY_PERCENT;
        this.delayEvaluations    = DEFAULT_DELAY_EVALUATIONS;
        this.recoveryEvaluations = DEFAULT_RECOVERY_EVALUATIONS;

        this.warmUpCaptures = DEFAULT_WARM_UP_CAPTURES;
        this.warmUpTicks    = DEFAULT_WARM_UP_TICKS;

        this.overBudget            = false;
        this.evaluationCount       = 0;
        this.changeCaptureCount    = 0L;
        this.changeSimulationCount = 0L;
    }

    /**
     * @return the most ticks this machine predicts after the opening, {@link #DEPTH_TARGET} for the rules' rollback depth
     */
    public int getRollbackTarget() {
        return this.rollbackTarget;
    }

    /**
     * Sets the most ticks this machine predicts after the opening. A target above the rules' rollback depth counts as the depth.
     *
     * @param rollbackTarget the ticks, {@code 0} or more, or {@link #DEPTH_TARGET}
     * @throws IllegalArgumentException if the target is negative
     */
    public void setRollbackTarget(int rollbackTarget) {
        if (rollbackTarget < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid rollback target: {0}", rollbackTarget);
        }

        this.rollbackTarget = rollbackTarget;
    }

    /**
     * @return the most ticks this machine predicts during the opening, {@link #DEPTH_TARGET} for the rules' rollback depth
     */
    public int getOpeningTarget() {
        return this.openingTarget;
    }

    /**
     * @return the game time of the opening in milliseconds, {@code 0} for none
     */
    public long getOpeningMillis() {
        return this.openingMillis;
    }

    /**
     * Sets the opening, the first milliseconds of game time in which the opening target replaces the rollback target. A target above the rules'
     * rollback depth counts as the depth.
     *
     * @param openingTarget the ticks, {@code 0} or more, or {@link #DEPTH_TARGET}
     * @param openingMillis the game time of the opening in milliseconds, {@code 0} for none
     * @throws IllegalArgumentException if the target or the time is negative
     */
    public void setOpening(int openingTarget, long openingMillis) {
        if (openingTarget < 0 || openingMillis < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid opening: target {0}, {1} ms", openingTarget, openingMillis);
        }

        this.openingTarget = openingTarget;
        this.openingMillis = openingMillis;
    }

    /**
     * @return the share of a tick's time that the rollback work of one tick may take, in percent
     */
    public int getBudgetPercent() {
        return this.budgetPercent;
    }

    /**
     * Sets the share of a tick's time that the rollback work of one tick may take.
     *
     * @param budgetPercent the share in percent, at least {@code 1}
     * @throws IllegalArgumentException if the share is below {@code 1}
     */
    public void setBudgetPercent(int budgetPercent) {
        if (budgetPercent < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid budget: {0} %", budgetPercent);
        }

        this.budgetPercent = budgetPercent;
    }

    /**
     * @return the share of a tick's time at or below which the rollback work of one tick lets the policy return to rollback mode, in percent
     */
    public int getRecoveryPercent() {
        return this.recoveryPercent;
    }

    /**
     * Sets the share of a tick's time at or below which the rollback work of one tick lets the policy return to rollback mode. A share above the
     * budget counts as the budget.
     *
     * @param recoveryPercent the share in percent, at least {@code 1}
     * @throws IllegalArgumentException if the share is below {@code 1}
     */
    public void setRecoveryPercent(int recoveryPercent) {
        if (recoveryPercent < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid recovery share: {0} %", recoveryPercent);
        }

        this.recoveryPercent = recoveryPercent;
    }

    /**
     * @return the evaluations in a row over the budget after which the policy switches to delay mode
     */
    public int getDelayEvaluations() {
        return this.delayEvaluations;
    }

    /**
     * Sets the evaluations in a row over the budget after which the policy switches to delay mode.
     *
     * @param delayEvaluations the evaluations, at least {@code 1}
     * @throws IllegalArgumentException if the evaluations are below {@code 1}
     */
    public void setDelayEvaluations(int delayEvaluations) {
        if (delayEvaluations < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid delay evaluations: {0}", delayEvaluations);
        }

        this.delayEvaluations = delayEvaluations;
    }

    /**
     * @return the evaluations in a row at or below the recovery share after which the policy returns to rollback mode
     */
    public int getRecoveryEvaluations() {
        return this.recoveryEvaluations;
    }

    /**
     * Sets the evaluations in a row at or below the recovery share after which the policy returns to rollback mode.
     *
     * @param recoveryEvaluations the evaluations, at least {@code 1}
     * @throws IllegalArgumentException if the evaluations are below {@code 1}
     */
    public void setRecoveryEvaluations(int recoveryEvaluations) {
        if (recoveryEvaluations < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid recovery evaluations: {0}", recoveryEvaluations);
        }

        this.recoveryEvaluations = recoveryEvaluations;
    }

    /**
     * @return the snapshot captures measured since the game started or the mode last changed before the policy compares the rollback work
     */
    public int getWarmUpCaptures() {
        return this.warmUpCaptures;
    }

    /**
     * @return the simulated ticks measured since the game started or the mode last changed before the policy compares the rollback work
     */
    public int getWarmUpTicks() {
        return this.warmUpTicks;
    }

    /**
     * Sets the measurements the policy needs since the game started or the mode last changed before it compares the rollback work.
     *
     * @param warmUpCaptures the snapshot captures, {@code 0} or more
     * @param warmUpTicks    the simulated ticks, {@code 0} or more
     * @throws IllegalArgumentException if the captures or the ticks are negative
     */
    public void setWarmUp(int warmUpCaptures, int warmUpTicks) {
        if (warmUpCaptures < 0 || warmUpTicks < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid warm-up: {0} captures, {1} ticks", warmUpCaptures, warmUpTicks);
        }

        this.warmUpCaptures = warmUpCaptures;
        this.warmUpTicks    = warmUpTicks;
    }

    /**
     * @return {@code true} if the rollback work stayed over the budget for the delay evaluations and has not recovered since, so the policy chooses delay mode, {@code false} otherwise
     */
    public boolean isOverBudget() {
        return this.overBudget;
    }


    /**
     * Chooses the delay and the mode for the local inputs from the first tick on, before anything is measured.
     * <p>
     * Chooses rollback mode with the rollback delay if the rules allow it, otherwise delay mode with the initial delay, within the rules' maximum
     * delay.
     *
     * @param rules the session's rules
     * @return the choice
     */
    @Override
    public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
        if (rules.isAllowed(InputMode.ROLLBACK)) {
            return new DelayChoice(Math.min(ROLLBACK_DELAY, rules.getMaximumDelay()), InputMode.ROLLBACK);
        }

        return new DelayChoice(Math.min(INITIAL_DELAY, rules.getMaximumDelay()), InputMode.DELAY);
    }

    /**
     * Chooses the delay and the mode for the local inputs from the context's tick on.
     * <p>
     * Chooses every {@value #EVALUATION_MILLIS} ms of game time, at a change of the tick duration and at the end of the opening, otherwise keeps
     * the current choice. A choice with rollback allowed evaluates the rollback work against the budget and the recovery share.
     *
     * @param context what the session measured, with the current choice
     * @return the choice, the current one to keep it
     */
    @Override
    public @NotNull DelayChoice choose(@NotNull DelayContext context) {
        long roundTripMillis = context.getRoundTripMillis();
        TickRate tickRate = context.getTickRate();
        SessionRules rules = context.getRules();
        DelayChoice current = context.getCurrent();
        int tick = context.getTick();
        long evaluationTicks = Math.max(1L, tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(EVALUATION_MILLIS)));
        long openingTicks = tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(this.openingMillis));
        boolean evaluated = tick % evaluationTicks == 0 || context.isTickRateChanged() || (this.openingMillis > 0 && tick == openingTicks);

        if (!evaluated || roundTripMillis == PeerTiming.UNKNOWN_ROUND_TRIP) {
            return current;
        }

        int oneWayTicks = (int) tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(roundTripMillis) / 2L);
        int maximumDelay = rules.getMaximumDelay();
        int depth = rules.getMaximumRollbackTicks();

        if (rules.isAllowed(InputMode.ROLLBACK)) {
            int target = Math.min(tick < openingTicks ? this.openingTarget : this.rollbackTarget, depth);
            int delay = Math.min(Math.max(ROLLBACK_DELAY, oneWayTicks - target), maximumDelay);
            int predictedTicks = Math.max(0, oneWayTicks - delay);

            if (predictedTicks <= depth) {
                this.evaluateWork(context, predictedTicks);

                if (!this.overBudget) {
                    return this.choose(current, delay, InputMode.ROLLBACK);
                }
            }
        }

        return this.choose(current, Math.min(oneWayTicks + DELAY_MARGIN, maximumDelay), InputMode.DELAY);
    }

    /**
     * Compares the rollback work of one tick with the budget, or while over the budget with the recovery share, once the costs are warm, and
     * switches the mode after the evaluations in a row that the mode needs.
     */
    private void evaluateWork(@NotNull DelayContext context, int predictedTicks) {
        TimelineCosts costs = context.getCosts();
        long captureCount = costs.getCaptureCount();
        long simulationCount = costs.getSimulationCount();

        if (captureCount - this.changeCaptureCount < this.warmUpCaptures || simulationCount - this.changeSimulationCount < this.warmUpTicks) {
            return;
        }

        long work = computeWorkNanos(costs, predictedTicks);

        if (work == TimelineCosts.UNKNOWN) {
            return;
        }

        long tickNanos = context.getTickRate().toNanoseconds(1L);
        long budget = tickNanos * this.budgetPercent / PERCENT;
        long recovery = tickNanos * Math.min(this.recoveryPercent, this.budgetPercent) / PERCENT;
        boolean counted = this.overBudget ? work <= recovery : work > budget;

        this.evaluationCount = counted ? this.evaluationCount + 1 : 0;

        if (this.evaluationCount < (this.overBudget ? this.recoveryEvaluations : this.delayEvaluations)) {
            return;
        }

        int evaluations = this.evaluationCount;
        long restore = costs.estimateRestoreNanos();
        String restoreSource = costs.getRestoreNanos() == TimelineCosts.UNKNOWN ? "estimated" : "measured";

        this.overBudget            = !this.overBudget;
        this.evaluationCount       = 0;
        this.changeCaptureCount    = captureCount;
        this.changeSimulationCount = simulationCount;

        if (this.overBudget) {
            LOGGER.info("ROLLBACK: rollback work of {0} ns per tick over the budget of {1} ns for {2} evaluations at tick {3}, delay mode; " +
                        "capture {4} ns, restore {5} ns ({6}), simulation {7} ns.",
                        work, budget, evaluations, context.getTick(), costs.getCaptureNanos(), restore, restoreSource, costs.getSimulationNanos());
        } else {
            LOGGER.info("ROLLBACK: rollback work of {0} ns per tick within {1} ns for {2} evaluations at tick {3}, rollback mode; " +
                        "capture {4} ns, restore {5} ns ({6}), simulation {7} ns.",
                        work, recovery, evaluations, context.getTick(), costs.getCaptureNanos(), restore, restoreSource, costs.getSimulationNanos());
        }
    }

    /**
     * Returns the current choice if it has the delay and the mode, otherwise a new choice.
     */
    private @NotNull DelayChoice choose(@NotNull DelayChoice current, int delay, @NotNull InputMode mode) {
        return current.getDelay() == delay && current.getMode() == mode ? current : new DelayChoice(delay, mode);
    }
}
