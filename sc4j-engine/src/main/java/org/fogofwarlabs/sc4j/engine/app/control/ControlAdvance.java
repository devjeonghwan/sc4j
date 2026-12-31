package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleCondition;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Advances the held game and answers with the ticks that ran and why the advance stopped.
 */
final class ControlAdvance extends ControlOperation {
    private static final @NotNull String NOT_HELD_MESSAGE = "Only a held game advances";

    private static @NotNull String findStopName(SimulationAdvance.@NotNull Stop stop) {
        return switch (stop) {
            case TICKS -> "ticks";
            case UNTIL -> "until";
            case ENDED -> "ended";
            case TIME_LIMIT -> "timeLimit";
            case ERROR -> "error";
            case BLOCKED -> "blocked";
            case CANCELED -> "canceled";
        };
    }


    private final @NotNull SimulationAdvance advance;
    private final @Nullable ScriptConsoleCondition condition;

    private @Nullable ScriptException conditionFailure;

    /**
     * Creates a {@link ControlAdvance} instance that did not start.
     *
     * @param simulation the control of the client's games
     * @param reply      takes the answer
     * @param ticks      the most ticks, at least {@code 1}
     * @param condition  the condition that stops the advance, closed with it, or {@code null} for none
     * @param timeLimit  the most host time in milliseconds, or {@link SimulationAdvance#NO_TIME_LIMIT}
     */
    ControlAdvance(@NotNull SimulationControl simulation, @NotNull ControlReply reply, int ticks, @Nullable ScriptConsoleCondition condition,
                   long timeLimit) {
        super(simulation, reply);

        this.advance   = new SimulationAdvance.Builder(ticks).setUntil(condition != null ? () -> this.testCondition(condition) : null)
                                                             .setTimeLimit(timeLimit)
                                                             .build();
        this.condition = condition;

        this.conditionFailure = null;
    }


    private boolean testCondition(@NotNull ScriptConsoleCondition tested) {
        try {
            return tested.test();
        } catch (ScriptException exception) {
            this.conditionFailure = exception;

            throw Exceptions.newIllegalStateException(exception, "The condition failed: {0}", exception.getMessage());
        }
    }

    /**
     * Starts the operation, on the client thread while no script code runs.
     */
    @Override
    void start() {
        if (this.getSimulation().findAdvance() != null) {
            this.closeCondition();
            this.fail(ADVANCE_RUNS_MESSAGE);

            return;
        }

        try {
            this.getSimulation().advance(this.advance);
        } catch (IllegalStateException exception) {
            GameSession session = this.getSimulation().findSession();

            this.closeCondition();
            this.fail(session != null && session.getKind() == GameSession.Kind.NETWORK ? NETWORK_MESSAGE : NOT_HELD_MESSAGE);
        }
    }

    /**
     * Cancels the operation before it started.
     */
    @Override
    void cancel() {
        this.answer(SimulationAdvance.Stop.CANCELED);
    }

    /**
     * Stops the advance, which holds the game.
     */
    @Override
    void giveUp() {
        if (this.advance.findStop() == null) {
            this.getSimulation().hold();
        }
    }

    /**
     * Continues the operation at the end of a frame.
     *
     * @param drawn whether the frame was drawn
     */
    @Override
    void endFrame(boolean drawn) {
        SimulationAdvance.Stop stop = this.advance.findStop();

        if (stop != null && this.advance.isDone()) {
            this.answer(stop);
        }
    }

    private void answer(SimulationAdvance.@NotNull Stop stop) {
        Map<String, Object> result = new LinkedHashMap<>();
        RuntimeException failure = this.advance.findFailure();
        ScriptException thrown = this.conditionFailure;

        result.put("ticksRun", this.advance.getTicksRun());
        result.put("tick", this.getSimulation().getTick());
        result.put("stoppedBy", findStopName(stop));

        this.closeCondition();

        if (thrown != null) {
            this.finish();
            this.getReply().failCondition(thrown, result);
        } else if (failure != null) {
            this.fail(String.valueOf(failure.getMessage()));
        } else {
            this.succeed(result);
        }
    }

    private void closeCondition() {
        if (this.condition != null) {
            this.condition.close();
        }
    }
}
