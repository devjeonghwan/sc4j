package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Runs the operations of requests and script code over the frames of the client. Script code only adds an operation, since the client may not
 * be touched while it runs; {@link #run} starts what was added. An operation answers at the end of a frame, and the code that waits for the
 * answer may add the next one.
 */
final class ControlOperations {
    /**
     * The most operations that start in one frame.
     */
    private static final int MAXIMUM_STARTS = 1_000;

    private final @NotNull SimulationControl simulation;

    private final @NotNull List<@NotNull ControlOperation> waiting;
    private final @NotNull List<@NotNull ControlOperation> running;

    private boolean answered;

    /**
     * Creates a {@link ControlOperations} instance without operations.
     *
     * @param simulation the control of the client's games
     */
    ControlOperations(@NotNull SimulationControl simulation) {
        this.simulation = simulation;

        this.waiting = new ArrayList<>();
        this.running = new ArrayList<>();

        this.answered = false;
    }

    /**
     * Tells whether the next frame has work: an operation waits or runs, or one answered at the end of the last frame.
     *
     * @return {@code true} if the next frame has work, {@code false} otherwise
     */
    boolean isBusy() {
        return this.answered || !this.waiting.isEmpty() || !this.running.isEmpty();
    }

    /**
     * @return {@code true} if an operation waits for a drawn frame, {@code false} otherwise
     */
    boolean isPictureWanted() {
        for (ControlOperation operation : this.running) {
            if (operation.isPictureWanted()) {
                return true;
            }
        }

        return false;
    }


    /**
     * Adds an operation, which starts with the next {@link #run}.
     *
     * @param operation the operation
     */
    void add(@NotNull ControlOperation operation) {
        this.waiting.add(operation);
    }

    /**
     * Adds an operation and starts it with those that wait.
     *
     * @param operation the operation
     */
    void start(@NotNull ControlOperation operation) {
        this.add(operation);
        this.run();
    }

    /**
     * Begins a frame: gives up the operations whose connection closed.
     */
    void beginFrame() {
        this.answered = false;

        for (ControlOperation operation : List.copyOf(this.waiting)) {
            if (!operation.getReply().isConnected()) {
                this.waiting.remove(operation);
                operation.cancel();
            }
        }

        for (ControlOperation operation : this.running) {
            if (!operation.getReply().isConnected()) {
                operation.giveUp();
            }
        }
    }

    /**
     * Starts the operations that wait, in their order, also those that an answer adds meanwhile. One that is not ready stays.
     */
    void run() {
        for (int count = 0; count < MAXIMUM_STARTS; count++) {
            ControlOperation operation = this.takeReady();

            if (operation == null) {
                return;
            }

            this.running.add(operation);
            operation.start();

            if (operation.isDone()) {
                this.running.remove(operation);
                this.answered = true;
            }
        }
    }

    private @Nullable ControlOperation takeReady() {
        for (Iterator<ControlOperation> iterator = this.waiting.iterator(); iterator.hasNext(); ) {
            ControlOperation operation = iterator.next();

            if (operation.isReady()) {
                iterator.remove();

                return operation;
            }
        }

        return null;
    }

    /**
     * Stops the running advance, if one runs, and cancels the operations that wait for its end.
     */
    void cancelAdvance() {
        this.run();

        SimulationAdvance current = this.simulation.findAdvance();

        if (current != null && current.findStop() == null) {
            this.simulation.hold();
        }

        List<ControlOperation> canceled = List.copyOf(this.waiting);

        this.waiting.clear();

        for (ControlOperation operation : canceled) {
            this.answered = true;

            operation.cancel();
        }
    }

    /**
     * Continues the running operations at the end of a frame.
     *
     * @param drawn whether the frame was drawn
     */
    void endFrame(boolean drawn) {
        for (ControlOperation operation : List.copyOf(this.running)) {
            operation.endFrame(drawn);

            if (operation.isDone()) {
                this.running.remove(operation);
                this.answered = true;
            }
        }
    }

    /**
     * Answers every operation with an error.
     *
     * @param message the message
     */
    void failAll(@NotNull String message) {
        List<ControlOperation> failed = new ArrayList<>(this.running);

        failed.addAll(this.waiting);

        this.running.clear();
        this.waiting.clear();

        for (ControlOperation operation : failed) {
            operation.fail(message);
        }
    }
}
