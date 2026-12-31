package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;

/**
 * Hears the ticks and the end of the games a {@link SimulationControl} shows, on the thread that runs the frames.
 * <p>
 * A listener only reads: it does not call a method of the control that changes it, writes nothing the state hash or the state snapshot covers,
 * issues no command and throws nothing.
 */
public interface SimulationControlListener {
    /**
     * Called after each tick of the shown game, also in a game that is not held, of which one update may run several, for the ticks a replay
     * runs on a seek and for a tick that runs again after a restore.
     *
     * @param tick the number of ticks the game ran, this one included ({@link SimulationControl#getTick})
     */
    void onTick(int tick);

    /**
     * Called once for each end the control keeps ({@link SimulationControl#findEnd}): the one end of a shown game, or an end told while no game
     * is shown. {@link SimulationControl#getTick} and {@link SimulationControl#findSession} still tell the game that ended. An end told
     * while a tick runs may come before that tick's {@link #onTick}.
     *
     * @param end the end
     */
    void onEnded(@NotNull SimulationEnd end);
}
