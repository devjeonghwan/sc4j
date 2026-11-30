package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.controller.ControllerCommandSource;
import org.fogofwarlabs.sc4j.engine.controller.ControllerSource;
import org.fogofwarlabs.sc4j.engine.controller.PlayerController;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the rollback timeline alone on a headless skirmish game without any transport: rewinds to many ticks, replaced commands and
 * re-simulations within a budget reach the state hashes of a straight run, a snapshot interval above one captures every interval and rewinds
 * through the nearest earlier snapshot, confirmed ticks release their snapshots, and the effects of ticks that run again are skipped as
 * duplicates or cancelled.
 */
final class RollbackTimelineTest {
    private static final int TICK_COUNT = 300;
    private static final int FIRST_ORDER_TICK = 40;
    private static final int SECOND_ORDER_TICK = 120;
    private static final int THIRD_ORDER_TICK = 210;
    private static final int REPLACED_ORDER_TICK = 125;
    private static final int REWIND_STEP = 7;
    private static final int FORWARD_REWIND_TICK = 150;
    private static final int SNAPSHOT_INTERVAL = 10;
    private static final int INTERVAL_REWIND_TICK = 137;
    private static final int INTERVAL_CONFIRMED_TICKS = 155;
    private static final int BUDGET = 5;
    private static final int CONFIRMED_TICKS = 100;
    private static final int EFFECTS_PER_TICK = 2;

    /**
     * Orders the scout at some ticks.
     */
    private final class ScoutOrders implements TickCommands {
        private final int @NotNull [] ticks;

        private ScoutOrders(int @NotNull ... ticks) {
            this.ticks = ticks.clone();
        }

        @Override
        public void submitCommands(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            for (int orderTick : this.ticks) {
                if (orderTick == tick) {
                    RollbackTimelineTest.this.lockstep.submitScoutOrder(game, sink);
                }
            }
        }
    }

    /**
     * Hands over the commands of each tick in turn, without timeline.
     */
    private static final class StraightController implements PlayerController {
        private final @NotNull TickCommands commands;
        private int tick;

        private StraightController(@NotNull TickCommands commands) {
            this.commands = commands;
            this.tick     = 0;
        }

        @Override
        public @NotNull ControllerSource getSource() {
            return ControllerSource.HUMAN;
        }

        @Override
        public void collectCommands(@NotNull Game game, @NotNull CommandSink sink) {
            this.commands.submitCommands(game, this.tick++, sink);
        }
    }

    private final @NotNull LockstepGameScenario lockstep;

    RollbackTimelineTest() {
        this.lockstep = new LockstepGameScenario();
    }

    @Test
    void rewinds_to_many_ticks_reach_the_state_hashes_of_a_straight_run() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        RollbackTimeline timeline = this.createTimeline(game, RollbackTimeline.DEFAULT_SNAPSHOT_INTERVAL);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(game, orders);
            Assertions.assertEquals(reference.get(tick + 1), game.computeStateHash());
        }

        for (int tick = TICK_COUNT; tick >= 0; tick -= REWIND_STEP) {
            timeline.rewind(game, tick);
            Assertions.assertEquals(tick, timeline.getTick());
            Assertions.assertEquals(reference.get(tick), game.computeStateHash(), "rewind to tick " + tick);
        }

        timeline.rewind(game, FORWARD_REWIND_TICK);
        Assertions.assertEquals(reference.get(FORWARD_REWIND_TICK), game.computeStateHash());
        Assertions.assertTrue(timeline.resimulate(game, TICK_COUNT));
        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertEquals(TICK_COUNT, timeline.getSnapshotCount());
        Assertions.assertTrue(timeline.getRollbackCount() > 0);
    }

    @Test
    void replaced_commands_are_run_again_within_the_budget_and_reach_a_straight_run_with_them() throws IOException {
        ScoutOrders first = new ScoutOrders(FIRST_ORDER_TICK);
        ScoutOrders replaced = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(replaced);
        Game game = this.createGame();
        RollbackTimeline timeline = this.createTimeline(game, RollbackTimeline.DEFAULT_SNAPSHOT_INTERVAL);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(game, first);
        }

        timeline.confirm(CONFIRMED_TICKS);
        Assertions.assertEquals(CONFIRMED_TICKS, timeline.getOldestTick());
        Assertions.assertEquals(TICK_COUNT - CONFIRMED_TICKS, timeline.getSnapshotCount());
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setCommands(CONFIRMED_TICKS - 1, replaced));
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.rewind(game, CONFIRMED_TICKS - 1));

        timeline.setCommands(THIRD_ORDER_TICK, replaced);
        timeline.setCommands(SECOND_ORDER_TICK, replaced);
        Assertions.assertTrue(timeline.isDirty());
        Assertions.assertThrows(IllegalStateException.class, () -> timeline.advance(game, replaced));

        int calls = 1;

        while (!timeline.resimulate(game, BUDGET)) {
            Assertions.assertEquals(SECOND_ORDER_TICK + BUDGET * calls, timeline.getTick());
            calls++;
        }

        Assertions.assertFalse(timeline.isDirty());
        Assertions.assertEquals((TICK_COUNT - SECOND_ORDER_TICK + BUDGET - 1) / BUDGET, calls);
        Assertions.assertEquals(TICK_COUNT - SECOND_ORDER_TICK, timeline.getResimulatedTicks());
        Assertions.assertEquals(1, timeline.getRollbackCount());
        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash());
    }

    @Test
    void a_snapshot_interval_captures_every_interval_and_rewinds_through_the_nearest_earlier_snapshot() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        ScoutOrders replaced = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, REPLACED_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        List<Long> replacedReference = this.runStraight(replaced);
        Game game = this.createGame();
        RollbackTimeline timeline = this.createTimeline(game, SNAPSHOT_INTERVAL);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(game, orders);
        }

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            Assertions.assertEquals(tick % SNAPSHOT_INTERVAL == 0, timeline.hasSnapshot(tick), "snapshot of tick " + tick);
        }

        Assertions.assertEquals(TICK_COUNT / SNAPSHOT_INTERVAL, timeline.getSnapshotCount());

        timeline.rewind(game, INTERVAL_REWIND_TICK);
        Assertions.assertEquals(reference.get(INTERVAL_REWIND_TICK), game.computeStateHash());
        Assertions.assertEquals(INTERVAL_REWIND_TICK % SNAPSHOT_INTERVAL, timeline.getResimulatedTicks());

        int restoredTick = REPLACED_ORDER_TICK - REPLACED_ORDER_TICK % SNAPSHOT_INTERVAL;

        timeline.setCommands(REPLACED_ORDER_TICK, replaced);
        Assertions.assertTrue(timeline.resimulate(game, TICK_COUNT));
        Assertions.assertEquals(replacedReference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertEquals(INTERVAL_REWIND_TICK % SNAPSHOT_INTERVAL + TICK_COUNT - restoredTick, timeline.getResimulatedTicks());

        timeline.confirm(INTERVAL_CONFIRMED_TICKS);
        Assertions.assertEquals(INTERVAL_CONFIRMED_TICKS - INTERVAL_CONFIRMED_TICKS % SNAPSHOT_INTERVAL, timeline.getOldestTick());
    }

    @Test
    void the_effects_of_ticks_that_run_again_are_skipped_as_duplicates_or_cancelled() throws IOException {
        ScoutOrders first = new ScoutOrders();
        ScoutOrders replaced = new ScoutOrders(SECOND_ORDER_TICK);
        Game game = this.createGame();
        RollbackTimeline timeline = this.createTimeline(game, RollbackTimeline.DEFAULT_SNAPSHOT_INTERVAL);
        TickEffects effects = timeline.getEffects();

        timeline.setTickListener((played, tick) -> {
            effects.submit(tick, "state", played.computeStateHash(), () -> {
            });
            effects.submit(tick, "players", played.getPlayerCount(), () -> {
            });
        });

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(game, first);
        }

        timeline.confirm(CONFIRMED_TICKS);
        timeline.setCommands(SECOND_ORDER_TICK, replaced);
        Assertions.assertTrue(timeline.resimulate(game, TICK_COUNT));

        Assertions.assertTrue(effects.getSkippedCount() > 0);
        Assertions.assertTrue(effects.getCancelledCount() > 0);
        Assertions.assertEquals(EFFECTS_PER_TICK * TICK_COUNT, effects.getPlayedCount() - effects.getCancelledCount());
        Assertions.assertEquals(EFFECTS_PER_TICK * (TICK_COUNT - CONFIRMED_TICKS), effects.getPendingCount());

        timeline.confirm(TICK_COUNT);
        Assertions.assertEquals(0, effects.getPendingCount());
        Assertions.assertEquals(0, timeline.getSnapshotCount());
    }

    private @NotNull Game createGame() throws IOException {
        return this.lockstep.createGame(this.lockstep.createSetup(LockstepGameScenario.SEED));
    }

    private @NotNull RollbackTimeline createTimeline(@NotNull Game game, int snapshotInterval) {
        RollbackTimeline timeline = new RollbackTimeline(ControllerSource.HUMAN, snapshotInterval);

        game.getTickRunner().setCommandSource(new ControllerCommandSource(List.of(timeline.getController())));

        return timeline;
    }

    /**
     * Runs a new game straight through the commands, without timeline.
     *
     * @return the state hash before every tick and after the last one
     */
    private @NotNull List<@NotNull Long> runStraight(@NotNull TickCommands commands) throws IOException {
        Game game = this.createGame();
        List<Long> hashes = new ArrayList<>();

        game.getTickRunner().setCommandSource(new ControllerCommandSource(List.of(new StraightController(commands))));
        hashes.add(game.computeStateHash());

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            game.getTickRunner().runTick();
            hashes.add(game.computeStateHash());
        }

        return hashes;
    }
}
