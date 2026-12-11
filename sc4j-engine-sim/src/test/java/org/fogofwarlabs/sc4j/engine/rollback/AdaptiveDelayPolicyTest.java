package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.timeline.SnapshotPartCost;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCostsScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

/**
 * Tests the delay and mode choices of {@link AdaptiveDelayPolicy} for tick rates, snapshot intervals, targets, the warm-up of the costs, the
 * budget, the recovery share and the restore estimate.
 */
final class AdaptiveDelayPolicyTest {
    private static final @NotNull TickRate NOMINAL_RATE = TickRate.ofMilliseconds(50);
    private static final @NotNull TickRate SLOW_RATE = TickRate.ofMilliseconds(100);
    /**
     * The first evaluation tick at the nominal rate: {@link AdaptiveDelayPolicy#EVALUATION_MILLIS} in ticks of 50 ms.
     */
    private static final int EVALUATION_TICK = 40;

    private static final long ROUND_TRIP_MILLIS = 168;
    private static final int INITIAL_DELAY = 2;
    private static final int NOMINAL_DELAY = 3;
    private static final int SLOW_DELAY = 2;

    private static final long CAPTURE_NANOS = 2_000_000L;
    private static final long RESTORE_NANOS = 2_000_000L;
    private static final long SIMULATION_NANOS = 4_000_000L;
    private static final int AFFORDABLE_SNAPSHOT_INTERVAL = 4;
    private static final int UNAFFORDABLE_SNAPSHOT_INTERVAL = 6;

    /**
     * A round trip of five ticks of 50 ms each way.
     */
    private static final long LONG_ROUND_TRIP_MILLIS = 500;
    private static final int ONE_WAY_TICKS = 5;
    private static final int ROLLBACK_TARGET = 2;
    private static final int OPENING_TARGET = 4;
    /**
     * An opening of 60 ticks of 50 ms, between the first two evaluation ticks.
     */
    private static final long OPENING_MILLIS = 3000L;
    private static final int OPENING_END_TICK = 60;

    private static final int GENEROUS_BUDGET_PERCENT = 400;

    /**
     * The capture times of a tick of 50 ms with one predicted tick, a restore of 2 ms and a simulation of 4 ms: over the budget of 25 ms, between
     * the budget and the recovery share of 15 ms, and a capture time far over the budget.
     */
    private static final long HEAVY_CAPTURE_NANOS = 20_000_000L;
    private static final long MIDDLE_CAPTURE_NANOS = 10_000_000L;
    private static final long SPIKE_CAPTURE_NANOS = 200_000_000L;
    /**
     * The measurements of one phase of a test, enough for the warm-up and for the running averages to reach the measured times.
     */
    private static final int PHASE_MEASUREMENTS = 128;
    /**
     * The time of a part that wrote its values once and is copied at the later captures.
     */
    private static final long PART_WRITE_NANOS = 20_000_000L;
    private static final long PART_COPY_NANOS = 100_000L;

    /**
     * Writes and reads nothing; a part of the measured captures.
     */
    private static final class EmptyPart implements SnapshotContributor {
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) {
        }
    }

    /**
     * Chooses at an evaluation tick of the nominal rate with the round trip and the measured costs of a timeline with a snapshot interval.
     */
    private static @NotNull InputMode chooseMode(@NotNull AdaptiveDelayPolicy policy, @NotNull SessionRules rules, int snapshotInterval) {
        DelayChoice initial = policy.chooseInitial(rules);
        Timeline timeline = new Timeline(createGame(), snapshotInterval);
        TimelineCosts costs = TimelineCostsScenario.createCosts(timeline, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS);
        DelayContext context = new DelayContext(rules, costs, NOMINAL_RATE, initial);

        context.update(EVALUATION_TICK, NOMINAL_RATE, ROUND_TRIP_MILLIS, initial);

        return policy.choose(context).getMode();
    }

    /**
     * Chooses at an evaluation tick of the nominal rate with the round trip, from a current choice.
     */
    private static @NotNull DelayChoice evaluate(@NotNull AdaptiveDelayPolicy policy, @NotNull DelayContext context, @NotNull DelayChoice current,
                                                 int evaluation) {
        context.update(EVALUATION_TICK * evaluation, NOMINAL_RATE, ROUND_TRIP_MILLIS, current);

        return policy.choose(context);
    }

    /**
     * Creates the measured costs of a timeline with a snapshot before every tick.
     */
    private static @NotNull TimelineCosts createCosts() {
        return new Timeline(createGame()).getCosts();
    }

    private static @NotNull SessionRules createRollbackRules() {
        return SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.allOf(InputMode.class),
                                        SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().setTickRate(NOMINAL_RATE).build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", new byte[0])).build());
    }

    @Test
    void a_tick_rate_change_chooses_again_at_the_new_tick_rate_between_evaluation_ticks() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.of(InputMode.DELAY),
                                                      SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);
        DelayChoice choice = new DelayChoice(INITIAL_DELAY, InputMode.DELAY);
        DelayContext context = new DelayContext(rules, new Timeline(createGame()).getCosts(), NOMINAL_RATE, choice);
        int tick = EVALUATION_TICK;

        context.update(tick - 1, NOMINAL_RATE, ROUND_TRIP_MILLIS, choice);

        Assertions.assertFalse(context.isTickRateChanged());
        Assertions.assertSame(choice, policy.choose(context), "between evaluation ticks the choice stays");

        context.update(tick, NOMINAL_RATE, ROUND_TRIP_MILLIS, choice);
        choice = policy.choose(context);

        Assertions.assertEquals(NOMINAL_DELAY, choice.getDelay(), "the one-way time in ticks of the nominal rate and the margin");

        context.update(tick + 1, SLOW_RATE, ROUND_TRIP_MILLIS, choice);

        Assertions.assertTrue(context.isTickRateChanged());
        Assertions.assertEquals(SLOW_RATE, context.getTickRate());

        choice = policy.choose(context);

        Assertions.assertEquals(SLOW_DELAY, choice.getDelay(), "the same round trip is fewer ticks of the slower rate");
        Assertions.assertSame(InputMode.DELAY, choice.getMode());

        context.update(tick + 2, SLOW_RATE, ROUND_TRIP_MILLIS, choice);

        Assertions.assertFalse(context.isTickRateChanged(), "the change counts at its tick only");
        Assertions.assertSame(choice, policy.choose(context));
    }

    @Test
    void a_longer_snapshot_interval_counts_the_longer_re_simulation_of_a_rollback() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.allOf(InputMode.class),
                                                      SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);

        policy.setWarmUp(1, 1);
        policy.setDelayEvaluations(1);

        // A tick of 50 ms affords 25 ms; one predicted tick costs 8 ms with a snapshot before every tick, 18.5 ms every 4 ticks, 26.3 ms every 6.
        Assertions.assertSame(InputMode.ROLLBACK, chooseMode(policy, rules, Timeline.DEFAULT_SNAPSHOT_INTERVAL));
        Assertions.assertSame(InputMode.ROLLBACK, chooseMode(policy, rules, AFFORDABLE_SNAPSHOT_INTERVAL));
        Assertions.assertSame(InputMode.DELAY, chooseMode(policy, rules, UNAFFORDABLE_SNAPSHOT_INTERVAL));
    }

    @Test
    void the_one_way_ticks_beyond_the_rollback_target_become_delay() {
        AdaptiveDelayPolicy depthPolicy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy targetPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        DelayContext context = new DelayContext(rules, new Timeline(createGame()).getCosts(), NOMINAL_RATE, depthPolicy.chooseInitial(rules));

        targetPolicy.setRollbackTarget(ROLLBACK_TARGET);
        context.update(EVALUATION_TICK, NOMINAL_RATE, LONG_ROUND_TRIP_MILLIS, context.getCurrent());

        Assertions.assertEquals(new DelayChoice(AdaptiveDelayPolicy.ROLLBACK_DELAY, InputMode.ROLLBACK), depthPolicy.choose(context),
                                "the rules' rollback depth predicts every one-way tick");
        Assertions.assertEquals(new DelayChoice(ONE_WAY_TICKS - ROLLBACK_TARGET, InputMode.ROLLBACK), targetPolicy.choose(context));
        Assertions.assertThrows(IllegalArgumentException.class, () -> targetPolicy.setRollbackTarget(-1));
    }

    @Test
    void the_opening_target_holds_until_the_opening_ends() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        DelayContext context = new DelayContext(rules, new Timeline(createGame()).getCosts(), NOMINAL_RATE, policy.chooseInitial(rules));

        policy.setRollbackTarget(ROLLBACK_TARGET);
        policy.setOpening(OPENING_TARGET, OPENING_MILLIS);
        context.update(EVALUATION_TICK, NOMINAL_RATE, LONG_ROUND_TRIP_MILLIS, context.getCurrent());

        DelayChoice opening = policy.choose(context);

        Assertions.assertEquals(new DelayChoice(ONE_WAY_TICKS - OPENING_TARGET, InputMode.ROLLBACK), opening);

        context.update(OPENING_END_TICK - 1, NOMINAL_RATE, LONG_ROUND_TRIP_MILLIS, opening);

        Assertions.assertSame(opening, policy.choose(context), "between evaluation ticks the choice stays");

        context.update(OPENING_END_TICK, NOMINAL_RATE, LONG_ROUND_TRIP_MILLIS, opening);

        Assertions.assertEquals(new DelayChoice(ONE_WAY_TICKS - ROLLBACK_TARGET, InputMode.ROLLBACK), policy.choose(context),
                                "the end of the opening chooses again with the rollback target");
    }

    @Test
    void a_warm_up_spike_and_a_single_spike_keep_rollback_mode() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts costs = createCosts();
        DelayChoice choice = policy.chooseInitial(rules);
        DelayContext context = new DelayContext(rules, costs, NOMINAL_RATE, choice);
        int evaluation = 1;

        TimelineCostsScenario.addMeasurements(costs, SPIKE_CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS,
                                              AdaptiveDelayPolicy.DEFAULT_WARM_UP_CAPTURES - 1);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "the costs before the warm-up decide nothing");
        }

        TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "the warm costs within the budget keep rollback mode");
        }

        TimelineCostsScenario.addMeasurements(costs, SPIKE_CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);
        choice = evaluate(policy, context, choice, evaluation++);

        Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "one evaluation over the budget switches nothing");

        TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);
        choice = evaluate(policy, context, choice, evaluation++);
        TimelineCostsScenario.addMeasurements(costs, SPIKE_CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 1; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "an evaluation within the budget starts the count again");
        }

        Assertions.assertFalse(policy.isOverBudget());
    }

    @Test
    void a_sustained_work_over_the_budget_switches_to_delay_mode_after_the_delay_evaluations() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy generousPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts costs = createCosts();
        DelayChoice initial = policy.chooseInitial(rules);
        DelayChoice choice = initial;
        DelayContext context = new DelayContext(rules, costs, NOMINAL_RATE, initial);
        int evaluation = 1;

        TimelineCostsScenario.addMeasurements(costs, HEAVY_CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);
        generousPolicy.setBudgetPercent(GENEROUS_BUDGET_PERCENT);

        for (int index = 1; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode());
            Assertions.assertFalse(policy.isOverBudget());
        }

        choice = evaluate(policy, context, choice, evaluation++);

        Assertions.assertEquals(new DelayChoice(NOMINAL_DELAY, InputMode.DELAY), choice, "the one-way ticks and the margin");
        Assertions.assertTrue(policy.isOverBudget());

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_RECOVERY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.DELAY, choice.getMode(), "the costs measured before the change decide nothing");
        }

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            Assertions.assertSame(InputMode.ROLLBACK, evaluate(generousPolicy, context, initial, evaluation++).getMode(),
                                  "a larger budget affords the work");
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setBudgetPercent(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setDelayEvaluations(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setWarmUp(-1, 0));
    }

    @Test
    void a_work_at_or_below_the_recovery_share_returns_to_rollback_mode_after_the_recovery_evaluations() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts costs = createCosts();
        DelayChoice choice = policy.chooseInitial(rules);
        DelayContext context = new DelayContext(rules, costs, NOMINAL_RATE, choice);
        int evaluation = 1;

        TimelineCostsScenario.addMeasurements(costs, HEAVY_CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);
        }

        Assertions.assertSame(InputMode.DELAY, choice.getMode());

        TimelineCostsScenario.addMeasurements(costs, MIDDLE_CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_RECOVERY_EVALUATIONS * 2; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.DELAY, choice.getMode(), "a work within the budget above the recovery share keeps delay mode");
        }

        TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 1; index < AdaptiveDelayPolicy.DEFAULT_RECOVERY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.DELAY, choice.getMode());
        }

        choice = evaluate(policy, context, choice, evaluation++);

        Assertions.assertEquals(new DelayChoice(AdaptiveDelayPolicy.ROLLBACK_DELAY, InputMode.ROLLBACK), choice);
        Assertions.assertFalse(policy.isOverBudget());

        TimelineCostsScenario.addMeasurements(costs, MIDDLE_CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS * 2; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "a work within the budget keeps rollback mode");
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setRecoveryPercent(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setRecoveryEvaluations(0));
    }

    @Test
    void an_unmeasured_restore_is_estimated_as_a_capture_in_which_every_part_writes() {
        AdaptiveDelayPolicy estimatedPolicy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy measuredPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts estimated = createCosts();
        TimelineCosts measured = createCosts();
        TimelineCosts written = createCosts();
        SnapshotContributor part = new EmptyPart();
        DelayChoice initial = estimatedPolicy.chooseInitial(rules);
        DelayChoice estimatedChoice = initial;
        DelayChoice measuredChoice = initial;
        DelayContext estimatedContext = new DelayContext(rules, estimated, NOMINAL_RATE, initial);
        DelayContext measuredContext = new DelayContext(rules, measured, NOMINAL_RATE, initial);

        Assertions.assertEquals(TimelineCosts.UNKNOWN, estimated.estimateRestoreNanos(), "nothing to estimate before a capture");

        for (TimelineCosts costs : new TimelineCosts[]{estimated, measured}) {
            TimelineCostsScenario.addPart(costs, part, PART_WRITE_NANOS, false);

            for (int index = 1; index < PHASE_MEASUREMENTS; index++) {
                TimelineCostsScenario.addPart(costs, part, PART_COPY_NANOS, true);
            }
        }

        for (int index = 0; index < PHASE_MEASUREMENTS; index++) {
            TimelineCostsScenario.addPart(written, part, PART_COPY_NANOS, false);
        }

        TimelineCostsScenario.addMeasurements(estimated, CAPTURE_NANOS, TimelineCosts.UNKNOWN, SIMULATION_NANOS, PHASE_MEASUREMENTS);
        TimelineCostsScenario.addMeasurements(measured, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);
        TimelineCostsScenario.addMeasurements(written, CAPTURE_NANOS, TimelineCosts.UNKNOWN, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        SnapshotPartCost partCost = estimated.getPartCosts().getFirst();

        Assertions.assertEquals(PART_WRITE_NANOS, partCost.getWriteNanos());
        Assertions.assertEquals(estimated.getCaptureNanos() + partCost.getWriteNanos() - partCost.getCaptureNanos(), estimated.estimateRestoreNanos(),
                                "the capture with the copied part written");
        Assertions.assertEquals(RESTORE_NANOS, measured.estimateRestoreNanos(), "a measured restore replaces the estimate");
        Assertions.assertEquals(written.getCaptureNanos(), written.estimateRestoreNanos(), "the capture of parts that always write");

        // The estimated restore of 21.9 ms makes the work of one predicted tick 27.9 ms, over the budget of 25 ms.
        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            estimatedChoice = evaluate(estimatedPolicy, estimatedContext, estimatedChoice, index + 1);
            measuredChoice  = evaluate(measuredPolicy, measuredContext, measuredChoice, index + 1);
        }

        Assertions.assertSame(InputMode.DELAY, estimatedChoice.getMode());
        Assertions.assertSame(InputMode.ROLLBACK, measuredChoice.getMode());
    }
}
