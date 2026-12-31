package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Holds a key or a button down while the held game advances, or for as many client frames while no game is held, and lets it go. An advance
 * that stops early, for example at the end of the game, lets it go too.
 */
final class ControlPress extends ControlOperation {
    private final int ticks;
    private final @NotNull Runnable press;
    private final @NotNull Runnable release;

    private @Nullable SimulationAdvance advance;
    private int frames;

    /**
     * Creates a {@link ControlPress} instance that did not start.
     *
     * @param simulation the control of the client's games
     * @param reply      takes the answer
     * @param ticks      the ticks or frames between the press and the release, at least {@code 1}
     * @param press      presses the key or button
     * @param release    lets it go
     */
    ControlPress(@NotNull SimulationControl simulation, @NotNull ControlReply reply, int ticks,
                 @NotNull Runnable press, @NotNull Runnable release) {
        super(simulation, reply);

        this.ticks   = ticks;
        this.press   = press;
        this.release = release;

        this.advance = null;
        this.frames  = 0;
    }


    /**
     * Starts the operation, on the client thread while no script code runs.
     */
    @Override
    void start() {
        SimulationControl simulation = this.getSimulation();

        if (simulation.findAdvance() != null) {
            this.fail(ADVANCE_RUNS_MESSAGE);

            return;
        }

        this.press.run();

        if (simulation.getState() == SimulationControl.State.HELD) {
            SimulationAdvance started = new SimulationAdvance.Builder(this.ticks).build();

            this.advance = started;

            simulation.advance(started);
        }
    }

    /**
     * Cancels the operation before it started.
     */
    @Override
    void cancel() {
        this.succeed(Map.of());
    }

    /**
     * Continues the operation at the end of a frame.
     *
     * @param drawn whether the frame was drawn
     */
    @Override
    void endFrame(boolean drawn) {
        SimulationAdvance current = this.advance;

        this.frames++;

        if (current != null ? current.isDone() : this.frames >= this.ticks) {
            this.release.run();
            this.succeed(Map.of());
        }
    }
}
