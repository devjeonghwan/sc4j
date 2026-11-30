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
 * Tests the rollback timeline alone on a headless skirmish game without any transport: rewinds to many loops, replaced commands and
 * re-simulations within a budget reach the state hashes of a straight run, a snapshot interval above one captures every interval and rewinds
 * through the nearest earlier snapshot, confirmed loops release their snapshots, and the effects of loops that run again are skipped as
 * duplicates or cancelled.
 */
final class RollbackTimelineTest {
    private static final int LOOP_COUNT = 300;
    private static final int FIRST_ORDER_LOOP = 40;
    private static final int SECOND_ORDER_LOOP = 120;
    private static final int THIRD_ORDER_LOOP = 210;
    private static final int REPLACED_ORDER_LOOP = 125;
    private static final int REWIND_STEP = 7;
    private static final int FORWARD_REWIND_LOOP = 150;
    private static final int SNAPSHOT_INTERVAL = 10;
    private static final int INTERVAL_REWIND_LOOP = 137;
    private static final int INTERVAL_CONFIRMED_LOOPS = 155;
    private static final int BUDGET = 5;
    private static final int CONFIRMED_LOOPS = 100;
    private static final int EFFECTS_PER_LOOP = 2;

    /**
     * Orders the scout at some game loops.
     */
    private final class ScoutOrders implements LoopCommands {
        private final int @NotNull [] loops;

        private ScoutOrders(int @NotNull ... loops) {
            this.loops = loops.clone();
        }

        @Override
        public void submitCommands(@NotNull Game game, int loop, @NotNull CommandSink sink) {
            for (int orderLoop : this.loops) {
                if (orderLoop == loop) {
                    RollbackTimelineTest.this.lockstep.submitScoutOrder(game, sink);
                }
            }
        }
    }

    /**
     * Hands over the commands of each game loop in turn, without timeline.
     */
    private static final class StraightController implements PlayerController {
        private final @NotNull LoopCommands commands;
        private int loop;

        private StraightController(@NotNull LoopCommands commands) {
            this.commands = commands;
            this.loop     = 0;
        }

        @Override
        public @NotNull ControllerSource getSource() {
            return ControllerSource.HUMAN;
        }

        @Override
        public void collectCommands(@NotNull Game game, @NotNull CommandSink sink) {
            this.commands.submitCommands(game, this.loop++, sink);
        }
    }

    private final @NotNull LockstepGameScenario lockstep;

    RollbackTimelineTest() {
        this.lockstep = new LockstepGameScenario();
    }

    @Test
    void rewinds_to_many_loops_reach_the_state_hashes_of_a_straight_run() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_LOOP, SECOND_ORDER_LOOP, THIRD_ORDER_LOOP);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        RollbackTimeline timeline = this.createTimeline(game, RollbackTimeline.DEFAULT_SNAPSHOT_INTERVAL);

        for (int loop = 0; loop < LOOP_COUNT; loop++) {
            timeline.advance(game, orders);
            Assertions.assertEquals(reference.get(loop + 1), game.computeStateHash());
        }

        for (int loop = LOOP_COUNT; loop >= 0; loop -= REWIND_STEP) {
            timeline.rewind(game, loop);
            Assertions.assertEquals(loop, timeline.getFrame());
            Assertions.assertEquals(reference.get(loop), game.computeStateHash(), "rewind to loop " + loop);
        }

        timeline.rewind(game, FORWARD_REWIND_LOOP);
        Assertions.assertEquals(reference.get(FORWARD_REWIND_LOOP), game.computeStateHash());
        Assertions.assertTrue(timeline.resimulate(game, LOOP_COUNT));
        Assertions.assertEquals(reference.get(LOOP_COUNT), game.computeStateHash());
        Assertions.assertEquals(LOOP_COUNT, timeline.getSnapshotCount());
        Assertions.assertTrue(timeline.getRollbackCount() > 0);
    }

    @Test
    void replaced_commands_are_run_again_within_the_budget_and_reach_a_straight_run_with_them() throws IOException {
        ScoutOrders first = new ScoutOrders(FIRST_ORDER_LOOP);
        ScoutOrders replaced = new ScoutOrders(FIRST_ORDER_LOOP, SECOND_ORDER_LOOP, THIRD_ORDER_LOOP);
        List<Long> reference = this.runStraight(replaced);
        Game game = this.createGame();
        RollbackTimeline timeline = this.createTimeline(game, RollbackTimeline.DEFAULT_SNAPSHOT_INTERVAL);

        for (int loop = 0; loop < LOOP_COUNT; loop++) {
            timeline.advance(game, first);
        }

        timeline.confirm(CONFIRMED_LOOPS);
        Assertions.assertEquals(CONFIRMED_LOOPS, timeline.getOldestFrame());
        Assertions.assertEquals(LOOP_COUNT - CONFIRMED_LOOPS, timeline.getSnapshotCount());
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setCommands(CONFIRMED_LOOPS - 1, replaced));
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.rewind(game, CONFIRMED_LOOPS - 1));

        timeline.setCommands(THIRD_ORDER_LOOP, replaced);
        timeline.setCommands(SECOND_ORDER_LOOP, replaced);
        Assertions.assertTrue(timeline.isDirty());
        Assertions.assertThrows(IllegalStateException.class, () -> timeline.advance(game, replaced));

        int calls = 1;

        while (!timeline.resimulate(game, BUDGET)) {
            Assertions.assertEquals(SECOND_ORDER_LOOP + BUDGET * calls, timeline.getFrame());
            calls++;
        }

        Assertions.assertFalse(timeline.isDirty());
        Assertions.assertEquals((LOOP_COUNT - SECOND_ORDER_LOOP + BUDGET - 1) / BUDGET, calls);
        Assertions.assertEquals(LOOP_COUNT - SECOND_ORDER_LOOP, timeline.getResimulatedFrames());
        Assertions.assertEquals(1, timeline.getRollbackCount());
        Assertions.assertEquals(reference.get(LOOP_COUNT), game.computeStateHash());
    }

    @Test
    void a_snapshot_interval_captures_every_interval_and_rewinds_through_the_nearest_earlier_snapshot() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_LOOP, SECOND_ORDER_LOOP, THIRD_ORDER_LOOP);
        ScoutOrders replaced = new ScoutOrders(FIRST_ORDER_LOOP, SECOND_ORDER_LOOP, REPLACED_ORDER_LOOP, THIRD_ORDER_LOOP);
        List<Long> reference = this.runStraight(orders);
        List<Long> replacedReference = this.runStraight(replaced);
        Game game = this.createGame();
        RollbackTimeline timeline = this.createTimeline(game, SNAPSHOT_INTERVAL);

        for (int loop = 0; loop < LOOP_COUNT; loop++) {
            timeline.advance(game, orders);
        }

        for (int loop = 0; loop < LOOP_COUNT; loop++) {
            Assertions.assertEquals(loop % SNAPSHOT_INTERVAL == 0, timeline.hasSnapshot(loop), "snapshot of loop " + loop);
        }

        Assertions.assertEquals(LOOP_COUNT / SNAPSHOT_INTERVAL, timeline.getSnapshotCount());

        timeline.rewind(game, INTERVAL_REWIND_LOOP);
        Assertions.assertEquals(reference.get(INTERVAL_REWIND_LOOP), game.computeStateHash());
        Assertions.assertEquals(INTERVAL_REWIND_LOOP % SNAPSHOT_INTERVAL, timeline.getResimulatedFrames());

        int restoredLoop = REPLACED_ORDER_LOOP - REPLACED_ORDER_LOOP % SNAPSHOT_INTERVAL;

        timeline.setCommands(REPLACED_ORDER_LOOP, replaced);
        Assertions.assertTrue(timeline.resimulate(game, LOOP_COUNT));
        Assertions.assertEquals(replacedReference.get(LOOP_COUNT), game.computeStateHash());
        Assertions.assertEquals(INTERVAL_REWIND_LOOP % SNAPSHOT_INTERVAL + LOOP_COUNT - restoredLoop, timeline.getResimulatedFrames());

        timeline.confirm(INTERVAL_CONFIRMED_LOOPS);
        Assertions.assertEquals(INTERVAL_CONFIRMED_LOOPS - INTERVAL_CONFIRMED_LOOPS % SNAPSHOT_INTERVAL, timeline.getOldestFrame());
    }

    @Test
    void the_effects_of_loops_that_run_again_are_skipped_as_duplicates_or_cancelled() throws IOException {
        ScoutOrders first = new ScoutOrders();
        ScoutOrders replaced = new ScoutOrders(SECOND_ORDER_LOOP);
        Game game = this.createGame();
        RollbackTimeline timeline = this.createTimeline(game, RollbackTimeline.DEFAULT_SNAPSHOT_INTERVAL);
        FrameEffects effects = timeline.getEffects();

        timeline.setFrameListener((played, loop) -> {
            effects.submit(loop, "state", played.computeStateHash(), () -> {
            });
            effects.submit(loop, "players", played.getPlayerCount(), () -> {
            });
        });

        for (int loop = 0; loop < LOOP_COUNT; loop++) {
            timeline.advance(game, first);
        }

        timeline.confirm(CONFIRMED_LOOPS);
        timeline.setCommands(SECOND_ORDER_LOOP, replaced);
        Assertions.assertTrue(timeline.resimulate(game, LOOP_COUNT));

        Assertions.assertTrue(effects.getSkippedCount() > 0);
        Assertions.assertTrue(effects.getCancelledCount() > 0);
        Assertions.assertEquals(EFFECTS_PER_LOOP * LOOP_COUNT, effects.getPlayedCount() - effects.getCancelledCount());
        Assertions.assertEquals(EFFECTS_PER_LOOP * (LOOP_COUNT - CONFIRMED_LOOPS), effects.getPendingCount());

        timeline.confirm(LOOP_COUNT);
        Assertions.assertEquals(0, effects.getPendingCount());
        Assertions.assertEquals(0, timeline.getSnapshotCount());
    }

    private @NotNull Game createGame() throws IOException {
        return this.lockstep.createGame(this.lockstep.createSetup(LockstepGameScenario.SEED));
    }

    private @NotNull RollbackTimeline createTimeline(@NotNull Game game, int snapshotInterval) {
        RollbackTimeline timeline = new RollbackTimeline(ControllerSource.HUMAN, snapshotInterval);

        game.getFrameRunner().setCommandSource(new ControllerCommandSource(List.of(timeline.getController())));

        return timeline;
    }

    /**
     * Runs a new game straight through the commands, without timeline.
     *
     * @return the state hash before every game loop and after the last one
     */
    private @NotNull List<@NotNull Long> runStraight(@NotNull LoopCommands commands) throws IOException {
        Game game = this.createGame();
        List<Long> hashes = new ArrayList<>();

        game.getFrameRunner().setCommandSource(new ControllerCommandSource(List.of(new StraightController(commands))));
        hashes.add(game.computeStateHash());

        for (int loop = 0; loop < LOOP_COUNT; loop++) {
            game.getFrameRunner().runFrame();
            hashes.add(game.computeStateHash());
        }

        return hashes;
    }
}
