package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Tests the times at which a {@link TickWatch} requests the end of a tick and calls its listener, on a clock of the test.
 */
final class TickWatchTest {
    private static final long LIMIT = 800L;
    private static final long PERIOD = 100L;

    /**
     * Runs ticks whose phase is an action of the test, and checks them with a watch.
     */
    private static final class WatchScenario {
        private final @NotNull Simulation simulation;
        private final @NotNull TickRunner runner;
        private final @NotNull List<@NotNull String> stalled;
        private final @NotNull TickWatch watch;

        private @Nullable TickTimeLimit limit;
        private long milliseconds;
        private @NotNull Runnable action;

        private WatchScenario() {
            TickPhase phase = game -> this.action.run();
            GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build();

            this.simulation = new Simulation(Game.create(new GameDefinition.Builder().addTickPhase(phase).build(), setup));
            this.runner     = this.simulation.getGame().getTickRunner();
            this.stalled    = new ArrayList<>();
            this.watch      = new TickWatch(() -> this.limit, () -> TimeUnit.MILLISECONDS.toNanos(this.milliseconds),
                                            (tick, elapsed) -> this.stalled.add(tick + ": " + elapsed));

            this.limit        = new TickTimeLimit(this.runner, LIMIT);
            this.milliseconds = 0L;
            this.action       = () -> {
            };
        }

        /**
         * Checks once per period.
         */
        private void check(int periods) {
            for (int period = 0; period < periods; period++) {
                this.watch.check();
                this.milliseconds += PERIOD;
            }
        }

        private void runTick(@NotNull Runnable action) {
            this.action = action;
            this.simulation.tick();
        }
    }

    @Test
    void a_tick_receives_the_request_after_its_limit_and_the_listener_one_limit_later() {
        WatchScenario scenario = new WatchScenario();

        Assertions.assertEquals(PERIOD, scenario.watch.check());

        scenario.runTick(() -> {
            scenario.check(8);

            Assertions.assertFalse(scenario.runner.isStopRequested());

            scenario.check(1);

            Assertions.assertTrue(scenario.runner.isStopRequested());

            scenario.check(7);

            Assertions.assertEquals(List.of(), scenario.stalled);

            scenario.check(20);
        });

        Assertions.assertEquals(List.of("0: " + 2 * LIMIT), scenario.stalled);
    }

    @Test
    void the_time_of_each_tick_is_measured_separately() {
        WatchScenario scenario = new WatchScenario();

        for (int tick = 0; tick < 3; tick++) {
            scenario.runTick(() -> {
                scenario.check(8);

                Assertions.assertFalse(scenario.runner.isStopRequested());
            });
        }

        scenario.check(30);

        Assertions.assertEquals(List.of(), scenario.stalled);
    }

    @Test
    void a_tick_that_runs_again_after_a_restore_receives_its_own_request() throws IOException {
        WatchScenario scenario = new WatchScenario();
        StateSnapshotBuffer start = new StateSnapshotBuffer();

        start.capture(scenario.simulation.getGame(), true);

        Assertions.assertThrows(StalledTickException.class, () -> scenario.runTick(() -> {
            scenario.check(9);

            Assertions.assertTrue(scenario.runner.isStopRequested());

            throw StalledTickException.create(scenario.runner.getRunningTick());
        }));

        scenario.simulation.restore(start, false);

        scenario.runTick(() -> {
            scenario.check(8);

            Assertions.assertFalse(scenario.runner.isStopRequested());

            scenario.check(1);

            Assertions.assertTrue(scenario.runner.isStopRequested());
        });

        Assertions.assertEquals(List.of(), scenario.stalled);
    }

    @Test
    void a_tick_without_a_limit_and_a_tick_that_refuses_requests_are_not_ended() {
        WatchScenario scenario = new WatchScenario();

        scenario.runTick(() -> {
            scenario.runner.refuseStop();
            scenario.check(30);

            Assertions.assertFalse(scenario.runner.isStopRequested());
        });

        scenario.limit = null;

        scenario.runTick(() -> {
            scenario.check(30);

            Assertions.assertFalse(scenario.runner.isStopRequested());
        });

        Assertions.assertEquals(List.of(), scenario.stalled);
    }
}
