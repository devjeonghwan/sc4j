package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsole;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleCondition;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorParameterException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Holds, advances and resumes the games of a client and tells their state. Its event {@code Game.ended} tells the end of each game.
 */
final class GameDomain implements ScriptInspectorDomain {
    private static final @NotNull String NAME = "Game";

    private static final @NotNull String NO_CONSOLE_MESSAGE = "No script machine is attached";

    /**
     * Describes an end for the event {@code Game.ended} and the state.
     *
     * @param end  the end
     * @param tick the ticks the game ran
     * @return the parameters
     */
    static @NotNull Map<@NotNull String, @Nullable Object> describeEnd(@NotNull SimulationEnd end, int tick) {
        Map<String, Object> described = new LinkedHashMap<>();

        described.put("reason", end.getReason());
        described.put("message", end.getMessage());
        described.put("tick", tick);
        described.put("details", end.getDetails());

        return described;
    }

    private static @NotNull String findStateName(SimulationControl.@NotNull State state) {
        return switch (state) {
            case LOADING -> "loading";
            case HELD -> "held";
            case ADVANCING, RUNNING -> "running";
            case ENDED -> "ended";
        };
    }

    /**
     * Reads the time limit of an advance, rounded up to whole milliseconds.
     */
    private static long readTimeLimit(@NotNull ScriptInspectorRequest request) {
        if (request.getParameters().get("timeLimit") == null) {
            return SimulationAdvance.NO_TIME_LIMIT;
        }

        double timeLimit = request.getNumber("timeLimit", 0);

        if (!(timeLimit > 0)) {
            throw new ScriptInspectorParameterException("timeLimit", "a number of milliseconds above 0");
        }

        return (long) Math.ceil(timeLimit);
    }


    private final @NotNull ClientControl control;

    /**
     * Creates a {@link GameDomain} instance.
     *
     * @param control the control of the client
     */
    GameDomain(@NotNull ClientControl control) {
        this.control = control;
    }

    /**
     * @return the name of the domain, the text before the dot of its methods and events
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Handles a request on the client thread at the start of a frame.
     *
     * @param request the request
     * @throws ScriptInspectorParameterException if a parameter of the request is missing or has a wrong type or value
     */
    @Override
    public void handleRequest(@NotNull ScriptInspectorRequest request) {
        switch (request.getMethod()) {
            case "getState" -> request.reply(this.describeState());
            case "advance" -> this.advance(request);
            case "hold" -> this.hold(request);
            case "resume" -> this.resume(request);
            case "quit" -> {
                request.reply(Map.of());
                this.control.getClient().requestQuit();
            }
            default -> request.failUnknownMethod();
        }
    }

    private @NotNull Map<@NotNull String, @Nullable Object> describeState() {
        ModContext context = this.control.getClient().getRun().getContext();
        SimulationControl simulation = this.control.getSimulation();
        GameSession session = simulation.findSession();
        SimulationEnd end = simulation.findEnd();
        Map<String, Object> state = new LinkedHashMap<>();

        state.put("state", findStateName(simulation.getState()));
        state.put("tick", simulation.getTick());

        if (session != null) {
            state.put("kind", session.getKind().name().toLowerCase(Locale.ROOT));
        }

        if (end != null) {
            state.put("end", describeEnd(end, simulation.getTick()));
        }

        state.put("engineVersion", EngineVersion.CURRENT.toString());
        state.put("modId", context.getManifest().getId());
        state.put("modVersion", context.getManifest().getVersion().toString());

        return state;
    }

    private void advance(@NotNull ScriptInspectorRequest request) {
        int ticks = request.getInt("ticks", 0);
        String until = request.findText("until");
        long timeLimit = readTimeLimit(request);
        ScriptConsoleCondition condition = null;

        if (ticks < 1) {
            throw new ScriptInspectorParameterException("ticks", "a whole number of 1 or more");
        }

        if (until != null) {
            ScriptConsole console = this.control.findConsole();

            if (console == null) {
                request.fail(NO_CONSOLE_MESSAGE);

                return;
            }

            try {
                condition = console.createCondition(until);
            } catch (ScriptException exception) {
                request.fail(String.valueOf(exception.getMessage()));

                return;
            }
        }

        ControlReply reply = new RequestReply(this.control.getInspector(), request);

        this.control.getOperations().start(new ControlAdvance(this.control.getSimulation(), reply, ticks, condition, timeLimit));
    }

    private void hold(@NotNull ScriptInspectorRequest request) {
        SimulationControl simulation = this.control.getSimulation();
        GameSession session = simulation.findSession();

        if (session != null && session.getKind() == GameSession.Kind.NETWORK) {
            request.fail(ControlOperation.NETWORK_MESSAGE);

            return;
        }

        this.control.getOperations().cancelAdvance();
        simulation.hold();

        request.reply(Map.of("tick", simulation.getTick()));
    }

    private void resume(@NotNull ScriptInspectorRequest request) {
        this.control.getOperations().cancelAdvance();
        this.control.getSimulation().release();

        request.reply(Map.of());
    }
}
