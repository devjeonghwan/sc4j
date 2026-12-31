package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.WasmtimeTestResources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests the domains that a host adds to {@link ScriptInspector}, without a script machine: their requests, answers and events, and the end of
 * a connection and of the inspector.
 */
final class ScriptInspectorDomainTest {
    private static final @NotNull String INSPECTOR_NAME = "Test inspector";
    private static final @NotNull Duration STOP_LIMIT = Duration.ofSeconds(10);

    /**
     * A domain that keeps the requests of {@code hold} and answers the other ones at once.
     */
    private static final class ClockDomain implements ScriptInspectorDomain {
        private final @NotNull List<ScriptInspectorRequest> held;
        private @Nullable Thread thread;

        private ClockDomain() {
            this.held   = new ArrayList<>();
            this.thread = null;
        }

        /**
         * @return the name of the domain, the text before the dot of its methods and events
         */
        @Override
        public @NotNull String getName() {
            return "Clock";
        }

        /**
         * Handles a request on the thread that calls {@link ScriptInspector#runRequests()}, never within a pause of the debugger. The requests
         * of a connection come in the order it sent them; an answer may follow later and from any thread.
         *
         * @param request the request
         * @throws ScriptInspectorParameterException if a parameter of the request is missing or has the wrong type
         */
        @Override
        public void handleRequest(@NotNull ScriptInspectorRequest request) {
            this.thread = Thread.currentThread();

            switch (request.getMethod()) {
                case "add" -> request.reply(Map.of("ticks", request.getInt("ticks", 1) + 1, "label", request.getText("label")));
                case "hold" -> this.held.add(request);
                case "break" -> throw new IllegalStateException("The clock is broken.");
                default -> request.failUnknownMethod();
            }
        }
    }

    private static @NotNull Object readError(@NotNull Map<String, Object> answer) {
        Map<String, Object> error = DevToolsClientScenario.asObject(answer.get("error"));

        return List.of(error.get("code"), error.get("message"));
    }

    private static void awaitClosed(@NotNull ScriptInspectorRequest request) {
        long deadline = System.nanoTime() + STOP_LIMIT.toNanos();

        while (request.isConnected() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
    }


    private final @NotNull ScriptInspector inspector;
    private final @NotNull ClockDomain clock;

    ScriptInspectorDomainTest() {
        this.inspector = new ScriptInspector(INSPECTOR_NAME, WasmtimeTestResources.getWork());
        this.clock     = new ClockDomain();

        this.inspector.addDomain(this.clock);
    }

    private @NotNull DevToolsClientScenario connect() throws IOException, InterruptedException {
        return DevToolsClientScenario.connect(this.inspector.start(0), this.inspector::runRequests);
    }


    @Test
    void a_domain_answers_requests_on_the_thread_that_runs_them() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            Assertions.assertEquals(Map.of("ticks", 6L, "label", "a"), client.call("Clock.add", Map.of("ticks", 5, "label", "a")));
            Assertions.assertEquals(Map.of("ticks", 2L, "label", "b"), client.call("Clock.add", Map.of("label", "b")));
            Assertions.assertSame(Thread.currentThread(), this.clock.thread);
        } finally {
            this.inspector.stop();
        }
    }

    @Test
    void a_domain_may_answer_later_and_from_another_thread() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            long held = client.post("Clock.hold", Map.of());

            client.call("Clock.add", Map.of("label", "after"));

            Assertions.assertFalse(client.isAnswered(held));

            ScriptInspectorRequest request = this.clock.held.getFirst();
            Thread answering = Thread.ofVirtual().start(() -> request.reply(Map.of("time", 7)));

            Assertions.assertEquals(Map.of("time", 7L), client.awaitAnswer(held).get("result"));

            answering.join();
            request.fail("The second answer does nothing.");

            Assertions.assertTrue(request.isAnswered());
            Assertions.assertTrue(client.call("Clock.add", Map.of("label", "still open")).containsKey("ticks"));
        } finally {
            this.inspector.stop();
        }
    }

    @Test
    void an_unknown_method_of_an_added_domain_is_an_error() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            Assertions.assertEquals(List.of(-32601L, "'Clock.rewind' wasn't found"), readError(client.send("Clock.rewind", Map.of())));
            Assertions.assertEquals(Map.of(), client.call("Profiler.enable", Map.of()));
        } finally {
            this.inspector.stop();
        }
    }

    @Test
    void a_wrong_parameter_is_an_error_that_names_it() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            for (Object ticks : List.of("5", 1.5, 1e12)) {
                Assertions.assertEquals(List.of(-32602L, "'ticks' must be a whole number"),
                                        readError(client.send("Clock.add", Map.of("ticks", ticks, "label", "a"))));
            }

            Assertions.assertEquals(List.of(-32602L, "'label' must be a string"), readError(client.send("Clock.add", Map.of("ticks", 5))));
        } finally {
            this.inspector.stop();
        }
    }

    @Test
    void events_reach_only_connections_that_enabled_the_domain() throws Exception {
        try (DevToolsClientScenario listening = this.connect();
             DevToolsClientScenario other = this.connect()) {
            listening.call("Clock.enable", Map.of());
            other.call("Clock.enable", Map.of());
            other.call("Clock.disable", Map.of());

            this.inspector.sendEvent(this.clock, "struck", Map.of("hour", 3));

            Assertions.assertEquals(Map.of("hour", 3L), listening.awaitEvent("Clock.struck"));

            other.call("Clock.enable", Map.of());
            this.inspector.sendEvent(this.clock, "struck", Map.of("hour", 4));

            Assertions.assertEquals(Map.of("hour", 4L), other.awaitEvent("Clock.struck"));
        } finally {
            this.inspector.stop();
        }
    }

    @Test
    void a_failing_domain_answers_an_error_and_the_next_request_runs() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            long broken = client.post("Clock.break", Map.of());

            Assertions.assertEquals(2L, client.call("Clock.add", Map.of("label", "a")).get("ticks"));
            Assertions.assertEquals(List.of(-32000L, "The clock is broken."), readError(client.awaitAnswer(broken)));
        } finally {
            this.inspector.stop();
        }
    }

    @Test
    void requests_of_a_closed_connection_say_so() throws Exception {
        try (DevToolsClientScenario client = this.connect()) {
            client.post("Clock.hold", Map.of());
            client.call("Clock.add", Map.of("label", "after"));

            Assertions.assertTrue(this.clock.held.getFirst().isConnected());
        }

        ScriptInspectorRequest request = this.clock.held.getFirst();

        awaitClosed(request);

        Assertions.assertFalse(request.isConnected());
        Assertions.assertFalse(request.isAnswered());

        request.reply(Map.of());
        this.inspector.stop();
    }

    @Test
    void the_messages_before_the_stop_arrive() throws Exception {
        int count = 2_000;

        try (DevToolsClientScenario client = this.connect()) {
            client.call("Clock.enable", Map.of());

            long held = client.post("Clock.hold", Map.of());

            client.call("Clock.add", Map.of("label", "after"));

            for (int hour = 0; hour < count; hour++) {
                this.inspector.sendEvent(this.clock, "struck", Map.of("hour", hour));
            }

            this.inspector.stop();

            for (int hour = 0; hour < count; hour++) {
                Assertions.assertEquals(Map.of("hour", (long) hour), client.awaitEvent("Clock.struck"));
            }

            Assertions.assertEquals(List.of(-32000L, "The inspector stopped."), readError(client.awaitAnswer(held)));
            Assertions.assertTrue(this.clock.held.getFirst().isAnswered());
        }
    }

    @Test
    void a_connection_that_does_not_read_holds_up_the_stop_for_a_limited_time() throws Exception {
        this.inspector.start(0);

        // The listener asks for no message, so the client reads nothing.
        WebSocket silent = HttpClient.newHttpClient().newWebSocketBuilder()
                                     .buildAsync(URI.create(this.inspector.findSocketUrl()), new WebSocket.Listener() {
                                         @Override
                                         public void onOpen(WebSocket webSocket) {
                                         }
                                     })
                                     .join();

        silent.sendText("{\"id\": 1, \"method\": \"Clock.enable\"}", true).join();
        silent.sendText("{\"id\": 2, \"method\": \"Clock.hold\"}", true).join();

        long deadline = System.nanoTime() + STOP_LIMIT.toNanos();

        while (this.clock.held.isEmpty() && System.nanoTime() < deadline) {
            this.inspector.runRequests();
        }

        String text = "x".repeat(100_000);

        for (int index = 0; index < 500; index++) {
            this.inspector.sendEvent(this.clock, "struck", Map.of("text", text));
        }

        Assertions.assertTimeout(STOP_LIMIT, this.inspector::stop);
        Assertions.assertFalse(this.clock.held.getFirst().isConnected());

        silent.abort();
    }

    @Test
    void the_own_domains_and_taken_names_are_refused() {
        ScriptInspectorDomain runtime = new ScriptInspectorDomain() {
            @Override
            public @NotNull String getName() {
                return "Runtime";
            }

            @Override
            public void handleRequest(@NotNull ScriptInspectorRequest request) {
            }
        };

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.inspector.addDomain(runtime));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.inspector.addDomain(new ClockDomain()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.inspector.sendEvent(new ClockDomain(), "struck", Map.of()));
    }
}
