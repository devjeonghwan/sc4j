package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;

/**
 * Observes the ticks and the ends of the games shown to a {@link SimulationControl}. The methods are called on the thread that runs the frames.
 * <p>
 * A listener must not call a method that changes the control, write state that the state hash or the state snapshot covers, issue a command or
 * throw an exception.
 */
public interface SimulationControlListener {
    /**
     * Called after each tick of the shown game, including the ticks of a game that is not held, the ticks of a replay's seek and ticks that run
     * again after a restore. One update of a game that is not held can run several ticks.
     *
     * @param tick the number of ticks the game ran, this one included ({@link SimulationControl#getTick})
     */
    void onTick(int tick);

    /**
     * Called exactly once for each game that ended: for the first end of a shown game, or for an end passed to {@link SimulationControl#end} while
     * no game is shown. During the call {@link SimulationControl#findEnd} returns the end and {@link SimulationControl#getTick} the number of ticks
     * of that game. {@link SimulationControl#findSession} returns its session if the game is still shown.
     * <p>
     * If {@link SimulationControl#end} is called during a tick, this call can precede the {@link #onTick} call of that tick. For a game that was
     * shown and left while a scene opened, the call follows when the result of the opening is known ({@link SimulationControl#beginOpening}).
     *
     * @param end the end
     */
    void onEnded(@NotNull SimulationEnd end);
}
