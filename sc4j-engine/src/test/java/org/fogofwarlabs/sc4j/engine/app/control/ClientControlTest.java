package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PictureCodecs;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Tests the control of a client over its port: a game starts held and runs the asked ticks, holds and runs freely, its end is told, the client
 * time stands and follows the host, and pictures show the asked tick.
 */
final class ClientControlTest {
    private static final int TICKS = 5;
    private static final int MANY_TICKS = 100_000;
    private static final int IDLE_FRAMES = 20;
    private static final int LOADING_FRAMES = 7;

    private static final int SERVER_ERROR = -32000;
    private static final int METHOD_NOT_FOUND = -32601;
    private static final int INVALID_PARAMETERS = -32602;

    /**
     * A scene that shows its game and then fails to open; it may close itself first.
     */
    private static final class BrokenScene extends ControlledClientScenario.RecordingScene {
        private final @NotNull ControlledClientScenario.GameScene game;
        private final boolean closing;

        private BrokenScene(@NotNull ControlledClientScenario.GameScene game, boolean closing) {
            this.game    = game;
            this.closing = closing;
        }

        @Override
        public void open(@NotNull SceneClient context) throws IOException {
            this.game.open(context);

            if (this.closing) {
                this.game.close();
            }

            throw new IOException("no picture");
        }
    }

    /**
     * Runs a game and returns its state hash after two advances.
     */
    private static long runGame(@NotNull Path storage, int idleFrames, int loadingFrames) throws IOException, ModException, InterruptedException {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene game = scenario.createGameScene();

            scenario.start(new ControlledClientScenario.RecordingScene());
            scenario.runFrames(loadingFrames);
            scenario.getClient().getScenes().switchTo(game);

            scenario.advance(TICKS);
            scenario.runFrames(idleFrames);
            scenario.advance(TICKS);

            return game.getGame().computeStateHash();
        }
    }

    /**
     * Runs the first tick after a number of loading frames and returns its client time.
     */
    private static long findFirstTickTime(@NotNull Path storage, int loadingFrames) throws IOException, ModException, InterruptedException {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene game = scenario.createGameScene();

            scenario.start(new ControlledClientScenario.RecordingScene());
            scenario.runFrames(loadingFrames);
            scenario.getClient().getScenes().switchTo(game);
            scenario.advance(1);

            return game.getTickTimes().getFirst();
        }
    }

    @Test
    void a_controlled_game_starts_held_and_runs_the_asked_ticks(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.runFrames(IDLE_FRAMES);

            Map<String, Object> state = scenario.call("Game.getState");

            Assertions.assertEquals("held", state.get("state"));
            Assertions.assertEquals("local", state.get("kind"));
            Assertions.assertEquals("scenes", state.get("modId"));
            Assertions.assertEquals(0L, state.get("tick"));
            Assertions.assertEquals(Map.of("ticksRun", (long) TICKS, "tick", (long) TICKS, "stoppedBy", "ticks"), scenario.advance(TICKS));

            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertEquals(TICKS, scene.getTickTimes().size());
            Assertions.assertEquals("held", scenario.call("Game.getState").get("state"));
        }
    }

    @Test
    void an_advance_during_the_load_starts_with_the_game(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));

            for (int frame = 0; frame < LOADING_FRAMES; frame++) {
                Assertions.assertFalse(scenario.getProgram().isAnswered(advance));
            }

            Assertions.assertEquals("loading", scenario.call("Game.getState").get("state"));

            scenario.getClient().getScenes().switchTo(scenario.createGameScene());

            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));

            Assertions.assertEquals((long) TICKS, result.get("tick"));
            Assertions.assertEquals("ticks", result.get("stoppedBy"));
        }
    }

    @Test
    void hold_cancels_an_advance_and_resume_lets_the_game_run(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();
            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", MANY_TICKS));

            scenario.runUntil(() -> scene.getTickTimes().size() >= TICKS);

            Assertions.assertEquals("An advance already runs", scenario.callFailing("Game.advance", Map.of("ticks", 1)).get("message"));
            Assertions.assertEquals("running", scenario.call("Game.getState").get("state"));

            long heldTick = (Long) scenario.call("Game.hold").get("tick");
            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));

            Assertions.assertEquals("canceled", result.get("stoppedBy"));
            Assertions.assertEquals(heldTick, result.get("tick"));

            scenario.call("Game.resume");

            long started = scenario.getHostTime();
            int ticksBefore = scene.getTickTimes().size();

            scenario.runFrames(IDLE_FRAMES);

            long expected = (scenario.getHostTime() - started) / ControlledClientScenario.TICK_MILLISECONDS;

            Assertions.assertEquals(expected, scene.getTickTimes().size() - ticksBefore, 1, "the ticks follow the host time");
            Assertions.assertEquals("Only a held game advances", scenario.callFailing("Game.advance", Map.of("ticks", 1)).get("message"));
        }
    }

    @Test
    void the_end_of_the_game_is_an_event_before_the_answer(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.advance(TICKS);
            scene.decide();

            Map<String, Object> result = scenario.advance(MANY_TICKS);
            int framesAtAnswer = scene.getTimes().size();
            Map<String, Object> end = scenario.getProgram().awaitEvent("Game.ended");

            Assertions.assertEquals(framesAtAnswer, scene.getTimes().size(), "the event came before the answer");
            Assertions.assertEquals("ended", result.get("stoppedBy"));
            Assertions.assertEquals("outcome", end.get("reason"));
            Assertions.assertEquals(result.get("tick"), end.get("tick"));

            Map<String, Object> state = scenario.call("Game.getState");

            Assertions.assertEquals("ended", state.get("state"));
            Assertions.assertEquals(end, state.get("end"));
            Assertions.assertEquals(0L, scenario.advance(1).get("ticksRun"));
        }
    }

    @Test
    void a_scene_that_fails_to_open_ends_with_an_error(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));

            Assertions.assertFalse(scenario.getProgram().isAnswered(advance));

            scenario.getClient().getScenes().switchTo(new ControlledClientScenario.RecordingScene() {
                @Override
                public void open(@NotNull SceneClient context) throws IOException {
                    throw new IOException("no map");
                }
            });

            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));
            Map<String, Object> end = scenario.getProgram().awaitEvent("Game.ended");

            Assertions.assertEquals("ended", result.get("stoppedBy"));
            Assertions.assertEquals("error", end.get("reason"));
            Assertions.assertEquals("no map", end.get("message"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void a_scene_that_fails_after_it_showed_its_game_ends_once_with_an_error(boolean closing, @TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene menu = new ControlledClientScenario.RecordingScene();
            ControlledClientScenario.GameScene game = scenario.createGameScene();

            scenario.start(menu);

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));

            scenario.runUntil(() -> scenario.getControl().isGameAwaited());
            scenario.getClient().getScenes().switchTo(new BrokenScene(game, closing));

            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));

            Assertions.assertEquals("ended", result.get("stoppedBy"));
            Assertions.assertEquals("ended", scenario.call("Game.getState").get("state"));
            Assertions.assertEquals(1, scenario.getProgram().countEvents("Game.ended"));

            Map<String, Object> end = scenario.getProgram().awaitEvent("Game.ended");

            Assertions.assertEquals("error", end.get("reason"));
            Assertions.assertEquals("no picture", end.get("message"));
            Assertions.assertSame(menu, scenario.getClient().getScenes().findScene());
            Assertions.assertTrue(scenario.getControl().isPersonHeard(), "the menu takes the person's input again");

            if (!closing) {
                game.close();
            }
        }
    }

    @Test
    void a_scene_that_fails_to_open_leaves_the_game_that_still_shows(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();
            scenario.advance(TICKS);
            scenario.getClient().getScenes().switchTo(new ControlledClientScenario.RecordingScene() {
                @Override
                public void open(@NotNull SceneClient context) throws IOException {
                    throw new IOException("no map");
                }
            });

            Assertions.assertEquals("held", scenario.call("Game.getState").get("state"));
            Assertions.assertEquals(2L * TICKS, scenario.advance(TICKS).get("tick"));
            Assertions.assertEquals(0, scenario.getProgram().countEvents("Game.ended"));
        }
    }

    @Test
    void an_advance_waits_for_a_game_only_until_one_shows(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());

            Assertions.assertFalse(scenario.getControl().isGameAwaited());

            scenario.getProgram().post("Game.advance", Map.of("ticks", MANY_TICKS));
            scenario.runUntil(() -> scenario.getControl().isGameAwaited());
            scenario.getClient().getScenes().switchTo(scenario.createGameScene());

            Assertions.assertFalse(scenario.getControl().isGameAwaited());
            Assertions.assertTrue(scenario.getControl().isBusy());
        }
    }

    @Test
    void a_key_pressed_by_a_request_of_a_closed_connection_is_released(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.getProgram().post("Input.dispatchKeyEvent", Map.of("type", "keyDown", "code", "KeyQ"));
            scenario.getProgram().close();

            // No frame runs before the connection is gone, so the request runs after it.
            scenario.awaitDisconnected();
            scenario.runUntil(() -> scene.getEvents().size() >= 2);

            Assertions.assertEquals(List.of(InputEvent.Type.KEY_PRESSED, InputEvent.Type.KEY_RELEASED),
                                    scene.getEvents().stream().map(InputEvent::getType).toList());
            Assertions.assertFalse(scenario.getClient().isKeyDown(Key.Q));
        }
    }

    @Test
    void a_closed_connection_leaves_the_game_held(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();
            scenario.getProgram().post("Game.advance", Map.of("ticks", MANY_TICKS));
            scenario.getProgram().call("Input.dispatchKeyEvent", Map.of("type", "keyDown", "code", "KeyQ"));

            Assertions.assertTrue(scenario.getClient().isKeyDown(Key.Q));

            scenario.getProgram().close();

            SimulationControl simulation = scenario.getControl().getSimulation();

            scenario.runUntil(() -> simulation.getState() != SimulationControl.State.ADVANCING && !scenario.getClient().isKeyDown(Key.Q));

            Assertions.assertEquals(SimulationControl.State.HELD, simulation.getState());
            Assertions.assertFalse(scenario.getClient().isQuitRequested(), "the client goes on");

            try (DevToolsClientScenario second = scenario.connect()) {
                Assertions.assertEquals("held", second.call("Game.getState", Map.of()).get("state"));
            }
        }
    }

    @Test
    void a_time_limit_stops_between_ticks(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Map<String, Object> result = scenario.getProgram().call("Game.advance", Map.of("ticks", MANY_TICKS, "timeLimit", 200));

            Assertions.assertEquals("timeLimit", result.get("stoppedBy"));
            Assertions.assertTrue((Long) result.get("ticksRun") > 0);
            Assertions.assertEquals(result.get("tick"), scenario.call("Game.getState").get("tick"));
        }
    }

    @Test
    void a_picture_shows_the_tick_after_the_advance(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));
            Map<String, Object> picture = scenario.call("Page.captureScreenshot");
            byte[] data = Base64.getDecoder().decode((String) picture.get("data"));
            PixelStorage pixels = PictureCodecs.STANDARD.read(data);

            scenario.getProgram().awaitAnswer(advance);

            Assertions.assertEquals((long) TICKS, picture.get("tick"));
            Assertions.assertEquals((long) ClientLaunchScenario.WIDTH, picture.get("width"));
            Assertions.assertEquals((long) ClientLaunchScenario.HEIGHT, picture.get("height"));
            Assertions.assertEquals(ClientLaunchScenario.WIDTH, pixels.getWidth());
            Assertions.assertEquals(ClientLaunchScenario.HEIGHT, pixels.getHeight());

            scenario.setMinimized(true);

            Assertions.assertEquals("The window is minimized", scenario.callFailing("Page.captureScreenshot", Map.of()).get("message"));
            Assertions.assertEquals((long) INVALID_PARAMETERS,
                                    scenario.callFailing("Page.captureScreenshot", Map.of("format", "jpeg")).get("code"));
        }
    }

    @Test
    void wrong_requests_are_errors_before_a_tick_runs(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            Assertions.assertEquals((long) INVALID_PARAMETERS, scenario.callFailing("Game.advance", Map.of()).get("code"));
            Assertions.assertEquals((long) INVALID_PARAMETERS, scenario.callFailing("Game.advance", Map.of("ticks", 1, "timeLimit", 0)).get("code"));
            Assertions.assertEquals((long) METHOD_NOT_FOUND, scenario.callFailing("Game.restart", Map.of()).get("code"));
            Assertions.assertTrue(scene.getTickTimes().isEmpty());
        }
    }

    @Test
    void a_client_without_the_script_runtime_keeps_its_domains(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Map<String, Object> error = scenario.callFailing("Game.advance", Map.of("ticks", TICKS, "until", "true"));

            Assertions.assertEquals((long) SERVER_ERROR, error.get("code"));
            Assertions.assertEquals("No script machine is attached", error.get("message"));
            Assertions.assertEquals((long) TICKS, scenario.advance(TICKS).get("tick"));

            scenario.getControl().sendScriptEvent("event", 1);

            Assertions.assertThrows(IllegalStateException.class, () -> scenario.getControl().addConsoleApi(definition -> {
            }));
        }
    }

    @Test
    void quit_is_answered(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", MANY_TICKS));

            Assertions.assertEquals(Map.of(), scenario.call("Game.quit"));
            Assertions.assertTrue(scenario.getClient().isQuitRequested());

            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));

            Assertions.assertEquals("canceled", result.get("stoppedBy"));
        }
    }

    @Test
    void a_client_without_a_control_port_has_no_control(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            Assertions.assertNull(client.findControl());
        }
    }

    @Test
    void a_port_in_use_should_fail_the_start_with_its_number(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
             ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, new LaunchRequest.Builder().setControlPort(taken.getLocalPort()).build(),
                                                                    canvas)) {
            IOException failure = Assertions.assertThrows(IOException.class, () -> client.start(started -> {
                throw new IllegalStateException("the scene is not created");
            }));

            Assertions.assertTrue(failure.getMessage().contains("control port " + taken.getLocalPort()), failure::getMessage);
        }
    }

    @Test
    void the_client_should_start_held_before_the_first_tick(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.createGameScene();

            scenario.start(scene);
            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertTrue(scene.getTickTimes().isEmpty());
            Assertions.assertEquals(1, scene.getTimes().stream().distinct().count(), "the client time stands");
        }
    }

    @Test
    void an_advance_should_draw_only_its_last_frame(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.runFrame();

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));

            SimulationControl simulation = scenario.getControl().getSimulation();

            scenario.runUntil(() -> simulation.getState() == SimulationControl.State.ADVANCING);

            int before = scene.getDrawnFrames();

            scenario.runUntil(() -> simulation.findAdvance() == null);

            Assertions.assertEquals(1, scene.getDrawnFrames() - before);
            Assertions.assertNull(scenario.getProgram().awaitAnswer(advance).get("error"));
        }
    }

    @Test
    void an_advance_should_be_done_without_drawing_when_minimised(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.setMinimized(true);

            int before = scene.getDrawnFrames();

            Assertions.assertEquals((long) TICKS, scenario.advance(TICKS).get("tick"));
            Assertions.assertEquals(before, scene.getDrawnFrames());
        }
    }

    @Test
    void the_menu_time_should_run_while_no_game_is_shown(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene menu = new ControlledClientScenario.RecordingScene();
            ControlledClientScenario.RecordingScene next = new ControlledClientScenario.RecordingScene();

            scenario.start(menu);
            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertEquals(scenario.getHostTime(), menu.getTimes().getLast());

            scenario.getClient().getScenes().switchTo(scenario.createGameScene());
            scenario.advance(TICKS);
            scenario.getClient().getScenes().switchTo(next);
            scenario.runFrames(IDLE_FRAMES);

            long elapsed = next.getTimes().getLast() - next.getTimes().getFirst();

            Assertions.assertEquals((IDLE_FRAMES - 1) * ControlledClientScenario.FRAME_MILLISECONDS, elapsed, "a left game lets the time run");
            Assertions.assertEquals("loading", scenario.call("Game.getState").get("state"));
        }
    }

    @Test
    void the_first_update_of_a_scene_should_not_see_the_clock_start_as_elapsed_time(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.createGameScene();

            scenario.start(new ControlledClientScenario.RecordingScene());
            scenario.runFrames(LOADING_FRAMES);
            scenario.getClient().getScenes().switchTo(scene);
            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertTrue(scene.getElapsedTimes().stream().allMatch(elapsed -> elapsed == 0), () -> scene.getElapsedTimes().toString());
        }
    }

    @Test
    void the_first_tick_should_have_the_same_time_after_any_number_of_loading_frames(@TempDir @NotNull Path storage) throws Exception {
        Assertions.assertEquals(findFirstTickTime(storage.resolve("short"), 0), findFirstTickTime(storage.resolve("long"), LOADING_FRAMES));
    }

    @Test
    void the_same_advances_should_give_the_same_state_hash(@TempDir @NotNull Path storage) throws Exception {
        Assertions.assertEquals(runGame(storage.resolve("first"), 0, 0), runGame(storage.resolve("second"), IDLE_FRAMES, LOADING_FRAMES));
    }

    @Test
    void the_input_of_the_window_should_reach_the_client_only_while_its_time_follows_the_host(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Assertions.assertFalse(scenario.getControl().isPersonHeard());

            scenario.call("Game.resume");

            Assertions.assertTrue(scenario.getControl().isPersonHeard());

            scenario.call("Game.hold");

            Assertions.assertFalse(scenario.getControl().isPersonHeard());
            Assertions.assertTrue(scenario.getControl().isIdle());
        }
    }
}
