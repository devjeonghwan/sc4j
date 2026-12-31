package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.script.RequiresWasmtime;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the object {@code control} of the script code of a controlled client on the script runtime.
 */
@RequiresWasmtime
final class ClientControlScriptTest {
    private static final int STOP_TICK = 7;

    /**
     * Evaluates an async function and returns the awaited result.
     */
    private static @NotNull Map<String, Object> run(@NotNull ControlledClientScenario scenario, @NotNull String body) {
        Map<String, Object> parameters = new LinkedHashMap<>();

        parameters.put("expression", "(async () => {" + body + "\n})()");
        parameters.put("awaitPromise", true);
        parameters.put("returnByValue", true);

        return scenario.getProgram().call("Runtime.evaluate", parameters);
    }

    /**
     * Evaluates an async function and returns the value it resolved to, failing on an exception.
     */
    private static Object runValue(@NotNull ControlledClientScenario scenario, @NotNull String body) {
        Map<String, Object> result = run(scenario, body);

        Assertions.assertNull(result.get("exceptionDetails"), result::toString);

        return DevToolsClientScenario.asObject(result.get("result")).get("value");
    }

    @Test
    void a_script_advances_presses_and_takes_a_picture_while_it_awaits(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();
            Object value = runValue(scenario, """
                    const first = await control.advance(5);
                    await control.press("Q", {modifiers: ["shift"], ticks: 3});
                    await control.click(30, 40, {button: "right"});
                    await control.screenshot("after");
                    return [first.ticksRun, first.stoppedBy, (await control.advance(1)).tick];
                    """);
            Map<String, Object> picture = scenario.getProgram().awaitEvent("Page.screenshotTaken");
            List<InputEvent> events = scene.getEvents();

            Assertions.assertEquals(List.of(5L, "ticks", 11L), value);
            Assertions.assertEquals("after", picture.get("name"));
            Assertions.assertEquals(10L, picture.get("tick"));
            Assertions.assertEquals(List.of(InputEvent.Type.KEY_PRESSED, InputEvent.Type.CHARACTER_TYPED, InputEvent.Type.KEY_RELEASED,
                                            InputEvent.Type.POINTER_MOVED, InputEvent.Type.BUTTON_PRESSED, InputEvent.Type.BUTTON_RELEASED),
                                    events.stream().map(InputEvent::getType).toList());
            Assertions.assertEquals(Key.Q, events.getFirst().getKey());
            Assertions.assertEquals('Q', events.get(1).getCodePoint());
        }
    }

    @Test
    void a_condition_of_a_request_and_of_a_script_stop_at_the_same_tick(@TempDir @NotNull Path storage) throws Exception {
        String condition = "ticks >= " + STOP_TICK;

        try (ControlledClientScenario scenario = new ControlledClientScenario(storage.resolve("request"))) {
            scenario.startGame();
            scenario.getProgram().evaluateValue("var ticks = 0; control.on('tick', tick => { ticks = tick; }); 0");

            Map<String, Object> result = scenario.getProgram().call("Game.advance", Map.of("ticks", 100, "until", condition));

            Assertions.assertEquals("until", result.get("stoppedBy"));
            Assertions.assertEquals((long) STOP_TICK, result.get("tick"));
        }

        try (ControlledClientScenario scenario = new ControlledClientScenario(storage.resolve("script"))) {
            scenario.startGame();

            Assertions.assertEquals(List.of("until", (long) STOP_TICK), runValue(scenario, """
                    let ticks = 0;
                    control.on("tick", tick => { ticks = tick; });
                    const result = await control.advance(100, () => %s);
                    return [result.stoppedBy, result.tick];
                    """.formatted(condition)));
        }
    }

    @Test
    void a_condition_that_throws_fails_the_advance(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Map<String, Object> result = scenario.getProgram().call("Game.advance", Map.of("ticks", 100, "until", "missing.name"));

            Assertions.assertEquals("error", result.get("stoppedBy"));
            Assertions.assertEquals(1L, result.get("ticksRun"));
            Assertions.assertNotNull(result.get("exceptionDetails"));

            Assertions.assertNotNull(run(scenario, "await control.advance(100, () => missing.name);").get("exceptionDetails"));
            Assertions.assertEquals(2L, scenario.call("Game.getState").get("tick"));
            Assertions.assertNotNull(scenario.callFailing("Game.advance", Map.of("ticks", 1, "until", "1 +")).get("message"));
            Assertions.assertEquals(2L, scenario.call("Game.getState").get("tick"), "a condition that does not compile runs no tick");
        }
    }

    @Test
    void a_refused_advance_keeps_no_condition(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Assertions.assertEquals(List.of("RangeError", "RangeError", "RangeError", "No condition has the id 1"), runValue(scenario, """
                    const errors = [];
                    for (const [ticks, options] of [[0, () => true], [1.5, () => true], [1, {until: () => true, timeLimit: 0}]]) {
                        await control.advance(ticks, options).catch(error => errors.push(error.name));
                    }
                    try {
                        globalThis["sc4j.testCondition"](1);
                    } catch (error) {
                        errors.push(error.message);
                    }
                    return errors;
                    """));
        }
    }

    @Test
    void a_tick_listener_runs_after_every_tick(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Assertions.assertEquals(List.of(1L, 2L, 3L), runValue(scenario, """
                    const ticks = [];
                    const stop = control.on("tick", tick => ticks.push(tick));
                    await control.advance(3);
                    stop();
                    await control.advance(2);
                    return ticks;
                    """));
        }
    }

    @Test
    void functions_declared_before_the_game_survive_its_end(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());
            scenario.getProgram().evaluateValue("""
                    var ends = [];
                    control.on("ended", end => ends.push(end.reason));
                    async function play() { return (await control.advance(3)).tick; }
                    0""");

            ControlledClientScenario.GameScene first = scenario.createGameScene();

            scenario.getClient().getScenes().switchTo(first);

            Assertions.assertEquals(3L, runValue(scenario, "return await play();"));

            first.decide();
            scenario.runFrame();
            scenario.getClient().getScenes().switchTo(scenario.createGameScene());
            scenario.runFrame();

            Assertions.assertEquals(3L, runValue(scenario, "return await play();"));
            Assertions.assertEquals(List.of("outcome"), runValue(scenario, "return ends;"));
        }
    }
}
