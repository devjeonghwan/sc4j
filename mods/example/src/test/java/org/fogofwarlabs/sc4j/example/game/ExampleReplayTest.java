package org.fogofwarlabs.sc4j.example.game;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplay;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.example.order.ExampleOrders;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests that an example game of two computer players with a person's worker orders is recorded, written and read in the engine replay format,
 * and that its playback has every checkpoint, the same state hash after every tick and the same outcome.
 */
final class ExampleReplayTest {
    private static final long SEED = 0x5C4A_2026_1218L;

    private static final int CHECKPOINT_INTERVAL = 100;

    private static final int @NotNull [] ORDER_TICKS = {200, 201, 900};
    private static final int @NotNull [] TARGETS = {600, 380, 300, 600, 460, 460};

    /**
     * Orders the first worker of the first player to move at the {@link #ORDER_TICKS}, as a person would; the second order is queued.
     */
    private static final class WorkerOrders implements TickInputs {
        private final @NotNull ExampleOrders orders;

        private int next;

        private WorkerOrders(@NotNull ExampleOrders orders) {
            this.orders = orders;

            this.next = 0;
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            Player player = game.getPlayers().getFirst();
            Unit worker = ExampleGameScenario.findUnit(game, player, "north-worker");

            if (this.next >= ORDER_TICKS.length || tick != ORDER_TICKS[this.next] || worker == null) {
                return;
            }

            IssueOrderCommandType command = this.orders.getStandardCommands().getOrderCommand();
            OrderTarget target = OrderTarget.ofPoint(TARGETS[this.next * 2], TARGETS[this.next * 2 + 1]);

            sink.submit(player, command, command.create(game, worker, this.orders.getStandardOrders().getMove(), target, this.next == 1));

            this.next++;
        }
    }

    @Test
    void a_recorded_game_plays_back_through_the_engine_replay_format_with_the_same_state_every_tick() throws IOException, ManifestException {
        try (ExampleGameScenario scenario = new ExampleGameScenario()) {
            ExampleOrders orders = scenario.getContent().getOrders();
            EngineReplayFormat format = new EngineReplayFormat(ExampleGameScenario.createIdentity(), orders.getCommands(),
                                                               scenario.getContent().createSetupCodec());
            Game game = scenario.getGames().createGame(scenario.createSetup(SEED));
            GameRecording recording = format.createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL);
            ExampleGameScenario.Outcome live = scenario.play(game, List.of(new WorkerOrders(orders)), recording);
            byte[] contents = recording.write();
            EngineReplay replay = format.read(contents);
            ExampleGameScenario.Outcome playedBack = scenario.playBack(format.readPlayback(contents));

            Assertions.assertEquals(ORDER_TICKS.length, replay.getCommandCount());
            Assertions.assertEquals(live.getTicks(), replay.getEndTick());
            Assertions.assertEquals((live.getTicks() - 1) / CHECKPOINT_INTERVAL, replay.getCheckpointCount());
            Assertions.assertArrayEquals(contents, format.write(replay));
            ExampleGameAssert.assertSameGame(live, playedBack);
        }
    }
}
