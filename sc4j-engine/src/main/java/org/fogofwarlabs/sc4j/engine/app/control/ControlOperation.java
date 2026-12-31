package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Represents one operation that a request or script code asked for and that takes client frames: an advance, a press or a picture.
 * {@link ControlOperations} starts it and tells it the end of each frame until it answered.
 */
abstract class ControlOperation {
    /**
     * The error of an operation that needs an advance while another one runs.
     */
    protected static final @NotNull String ADVANCE_RUNS_MESSAGE = "An advance already runs";
    /**
     * The error of what holds or advances a network game.
     */
    static final @NotNull String NETWORK_MESSAGE = "A network game cannot be held";

    private final @NotNull SimulationControl simulation;
    private final @NotNull ControlReply reply;

    private boolean done;

    /**
     * Creates a {@link ControlOperation} instance that did not start.
     *
     * @param simulation the control of the client's games
     * @param reply      takes the answer
     */
    protected ControlOperation(@NotNull SimulationControl simulation, @NotNull ControlReply reply) {
        this.simulation = simulation;
        this.reply      = reply;

        this.done = false;
    }

    /**
     * @return the control of the client's games
     */
    protected final @NotNull SimulationControl getSimulation() {
        return this.simulation;
    }

    /**
     * @return what takes the answer
     */
    protected final @NotNull ControlReply getReply() {
        return this.reply;
    }

    /**
     * @return {@code true} once the operation answered, {@code false} before
     */
    final boolean isDone() {
        return this.done;
    }

    /**
     * Tells whether the operation can start now. One that advances the game waits while a stopped advance is shown.
     *
     * @return {@code true} if it can start, {@code false} if it waits for the next frame
     */
    boolean isReady() {
        SimulationAdvance current = this.simulation.findAdvance();

        return current == null || current.findStop() == null;
    }

    /**
     * @return {@code true} if the operation waits for a drawn frame, {@code false} otherwise
     */
    boolean isPictureWanted() {
        return false;
    }


    /**
     * Starts the operation, on the client thread while no script code runs.
     */
    abstract void start();

    /**
     * Cancels the operation before it started.
     */
    abstract void cancel();

    /**
     * Gives the started operation up, since nobody waits for its answer. The default lets it go on.
     */
    void giveUp() {
    }

    /**
     * Continues the operation at the end of a frame.
     *
     * @param drawn whether the frame was drawn
     */
    abstract void endFrame(boolean drawn);

    /**
     * Answers with a result, which ends the operation.
     *
     * @param result the result
     */
    protected final void succeed(@NotNull Map<@NotNull String, @Nullable Object> result) {
        this.done = true;

        this.reply.succeed(result);
    }

    /**
     * Answers with an error, which ends the operation.
     *
     * @param message the message
     */
    final void fail(@NotNull String message) {
        this.done = true;

        this.reply.fail(message);
    }

    /**
     * Ends the operation after it answered through its reply.
     */
    protected final void finish() {
        this.done = true;
    }
}
