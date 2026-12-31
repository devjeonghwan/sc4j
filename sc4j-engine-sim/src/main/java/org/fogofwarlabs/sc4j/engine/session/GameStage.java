package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Receives the games that a client shows. The code that runs a game calls {@link #show} when the game opens, {@link #leave} when it is left and
 * {@link #end} for an end that the stage does not detect. A {@link SimulationControl} is the stage that holds the shown game and the client time.
 * <p>
 * All methods are called on the thread that runs the frames, at any point of a frame. {@link #end} can also be called during a tick.
 */
public interface GameStage {
    /**
     * The value of {@link #setMaximumFrameTime} for no limit.
     */
    long NO_FRAME_TIME_LIMIT = 0L;

    /**
     * @return the session of the shown game, also after its end, or {@code null} while none is shown
     */
    @Nullable GameSession findSession();

    /**
     * Returns the client time at a host time. The call changes nothing.
     *
     * @param hostTime the host time in milliseconds, that of the frame or a later one
     * @return the client time in milliseconds, the same for every host time while the client time is held
     */
    long getTime(long hostTime);

    /**
     * @return {@code true} if the client time is held and changes only through an advance, {@code false} otherwise
     */
    boolean isClockHeld();

    /**
     * Returns the time limit of the ticks that run now. The limit is that of the running advance ({@link SimulationAdvance#getTickTimeLimit()}),
     * otherwise {@link SimulationAdvance#DEFAULT_TICK_TIME_LIMIT}. The stage does not measure the time and does not end a tick.
     *
     * @return the limit, or {@code null} while no game is shown, for a network game and if the advance has no limit for its ticks
     */
    @Nullable TickTimeLimit findTickTimeLimit();

    /**
     * Sets the maximum client time that one frame of an advance adds. The length of a longer tick is added in several frames, and the tick runs in
     * the last of them. Without a limit, which is the default, the length of a tick is added in the frame that runs it. The value applies to the
     * shown game and to all later ones.
     *
     * @param milliseconds the time in milliseconds, or {@link #NO_FRAME_TIME_LIMIT}
     * @throws IllegalArgumentException if the time is negative
     */
    void setMaximumFrameTime(long milliseconds);


    /**
     * Sets the shown game. Must be called before the first update of the pacer. A previously shown game is left first ({@link #leave}).
     * <p>
     * For a held game the client time is set to the next multiple of ten minutes above the current one, and a pending advance runs its ticks in
     * this game. A network game is not held; a pending advance stops with {@link SimulationAdvance.Stop#BLOCKED}.
     * <p>
     * If the session plays the same game as the shown one ({@link GameSession#isSameGame}), only the session and the pacer are replaced; the end,
     * the hold, the client time and a running advance are kept. A replay that a seek back restarts within its {@link ReplayPlayer} needs no call.
     *
     * @param session the session of the game
     * @param pacer   the pacer that runs the game's ticks
     */
    void show(@NotNull GameSession session, @NotNull SimulationPacer pacer);

    /**
     * Removes the shown game. Must be called before its session is closed. If the game has no end, its end is set: the detected one, or one with
     * {@link SimulationEnd#LEFT_REASON}; a running advance then stops with {@link SimulationAdvance.Stop#ENDED}. The pacer is no longer held, the
     * end is kept, and the client time follows the host time from its current value. Does nothing while no game is shown.
     */
    void leave();

    /**
     * Sets an end that the stage does not detect. If the shown game already has an end, the call does nothing. While no game is shown, for example
     * after a game could not start, the end replaces the stored one.
     * <p>
     * An end holds the shown game and the client time, except for a network game, and stops an advance with
     * {@link SimulationAdvance.Stop#ENDED}. A tick that is running during the call is counted for the advance. The listeners are called last
     * ({@link SimulationControlListener#onEnded}).
     *
     * @param end the end
     */
    void end(@NotNull SimulationEnd end);
}
