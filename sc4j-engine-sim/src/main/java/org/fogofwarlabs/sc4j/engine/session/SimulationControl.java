package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.TimeUnit;

/**
 * Controls the ticks of the shown game and the client time. It holds a game before its first tick, runs ticks on request ({@link #advance}),
 * ends the hold ({@link #release}) and reports how a game ended ({@link #findEnd}). It opens no window, starts no thread and reads no clock; the
 * frame loop passes the host time to it.
 * <p>
 * All methods except {@link #findTickTimeLimit()} are called on the thread that runs the frames. There are three callers:
 * <ul>
 *     <li>The code that shows a game uses the methods of the {@link GameStage}, at any point of a frame.</li>
 *     <li>The code that controls the game calls {@link #hold}, {@link #release} and {@link #advance} between two frames.</li>
 *     <li>The frame loop calls, in each frame and in this order:
 *     <ol>
 *         <li>{@link #beginFrame} once, before the client time of the frame is read;</li>
 *         <li>{@link #getTime} for each read of the client time; a {@link #show} call within the frame can change the value;</li>
 *         <li>the update of the scene, whose {@link SimulationPacer#update} runs the granted tick;</li>
 *         <li>{@link #endUpdate} once, after the update;</li>
 *         <li>{@link #isFrameDrawn}, then the drawing, which can be skipped if the result is {@code false};</li>
 *         <li>{@link #endFrame} once, also if the drawing was skipped. It marks a stopped advance as done.</li>
 *     </ol>
 *     It also calls {@link #beginOpening} before a scene opens and {@link #endOpening} or {@link #failOpening} after it.</li>
 * </ul>
 * <p>
 * <b>Client time.</b> The client time follows the host time at a constant offset, or it is held ({@link #isClockHeld}). It is held while the
 * shown game is held, or has ended and {@link #release} was not called after the end. It follows the host time again after the game is left, and
 * never decreases. {@link #show} of a held game sets it to the next multiple of ten minutes. It keeps this value until the first update of the
 * game's pacer; after that an advance adds the length of each tick in the frame that runs it, or in several frames if
 * {@link #setMaximumFrameTime} limits the time of a frame. A frame runs at most one tick of an advance. An untimed tick adds the time that
 * {@link UntimedTicks#getClientMicroseconds} returns.
 * <p>
 * <b>Ticks.</b> A tick of an advance counts as run if the scene updated the pacer and {@link Simulation#getTick()} increased; ticks of a paused
 * game count. If the number of ticks did not increase, the advance stops with {@link SimulationAdvance.Stop#BLOCKED}. During a seek of a
 * replay, which runs ticks without the pacer, no tick is granted and the client time does not change. An advance after a blocked one adds the
 * length of its first tick in full.
 * <p>
 * <b>Tick time limit.</b> The control stores the time limit of the ticks ({@link #findTickTimeLimit()}), which a {@link TickWatch} reads on its own
 * thread to request the end of a tick that exceeds it. A new limit applies from the next {@link #beginFrame} or {@link #show}.
 * <p>
 * <b>Ends.</b> Each shown game has at most one end; later ends are ignored, except that {@link #failOpening} replaces the end of a game that was
 * shown and left while its scene opened. {@link #endUpdate} and {@link #leave} detect these ends:
 * {@link SimulationEnd#ERROR_REASON} for a failed simulation, {@link SimulationEnd#STALLED_REASON} if a
 * {@link org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException} failed it, {@link SimulationEnd#OUTCOME_REASON} for a decided local game with
 * participants, {@link SimulationEnd#FINISHED_REASON} for a replay whose {@link ReplayPlayer} reached the replay's end. The outcome of a network
 * game is evaluated only in {@link #leave}. An end holds the shown game and the client time. The next shown game is held, also if {@link #release}
 * was called for the ended one. After a game that ended with {@link SimulationEnd#LEFT_REASON} is left, the state is {@link State#LOADING} and an
 * advance is pending until the next game is shown.
 * <p>
 * A network game ({@link GameSession.Kind#NETWORK}) is shown but never held: its pacer and the client time run until it is left.
 */
public final class SimulationControl implements GameStage {
    /**
     * Names the states of a {@link SimulationControl}.
     */
    public enum State {
        /**
         * No game is shown, and there is no last end or its reason is {@link SimulationEnd#LEFT_REASON}, for example in the menus and while a
         * game loads.
         */
        LOADING,
        /**
         * The shown game is held and no advance runs.
         */
        HELD,
        /**
         * The shown game is held and an advance runs.
         */
        ADVANCING,
        /**
         * The shown game is not held: it was released or is a network game.
         */
        RUNNING,
        /**
         * The shown game ended, or no game is shown and the reason of the last end is not {@link SimulationEnd#LEFT_REASON}.
         */
        ENDED
    }

    private final @NotNull GameReporter reporter;

    private final @NotNull ClientClock clock;
    private final @NotNull TickStep step;
    private long maximumFrameMicroseconds;

    private @Nullable ShownGame shown;
    private boolean holding;
    private @Nullable SimulationEnd end;
    private int lastTick;

    private @Nullable SimulationAdvance advance;
    private boolean drawSkippable;

    private volatile @Nullable TickTimeLimit tickTimeLimit;

    /**
     * Creates a {@link SimulationControl} instance without a game, whose client time is the host time. Each shown game is held unless
     * {@link #release} is called while no game is shown.
     */
    public SimulationControl() {
        this.reporter = new GameReporter();

        this.clock                    = new ClientClock();
        this.step                     = new TickStep();
        this.maximumFrameMicroseconds = Long.MAX_VALUE;

        this.shown    = null;
        this.holding  = true;
        this.end      = null;
        this.lastTick = 0;

        this.advance       = null;
        this.drawSkippable = false;

        this.tickTimeLimit = null;
    }

    /**
     * @return the current state
     */
    public @NotNull State getState() {
        ShownGame game = this.shown;

        if (this.isEnded()) {
            return State.ENDED;
        }

        if (game == null) {
            return State.LOADING;
        }

        if (game.isNetwork() || !this.holding) {
            return State.RUNNING;
        }

        return this.findRunningAdvance() != null ? State.ADVANCING : State.HELD;
    }

    /**
     * @return the session of the shown game, also after its end, or {@code null} while none is shown
     */
    @Override
    public @Nullable GameSession findSession() {
        ShownGame game = this.shown;

        return game != null ? game.getSession() : null;
    }

    /**
     * Returns the number of ticks the shown game ran ({@link Simulation#getTick()}). After {@link #leave} the last number is returned until the
     * next game is shown.
     *
     * @return the number of ticks, {@code 0} before the first game and after a game that could not start
     */
    public int getTick() {
        ShownGame game = this.shown;

        return game != null ? game.getSession().getSimulation().getTick() : this.lastTick;
    }

    /**
     * @return the end of the shown game, or the last end while none is shown; {@code null} if the shown game did not end or no end is known
     */
    public @Nullable SimulationEnd findEnd() {
        return this.end;
    }

    /**
     * @return the advance that is not done yet, also if it already stopped, or {@code null} if there is none
     */
    public @Nullable SimulationAdvance findAdvance() {
        return this.advance;
    }

    /**
     * Returns the client time at a host time. The call changes nothing.
     *
     * @param hostTime the host time in milliseconds, that of the frame ({@link #beginFrame}) or a later one
     * @return the client time in milliseconds, the same for every host time while the client time is held
     */
    @Override
    public long getTime(long hostTime) {
        return this.clock.getTime(hostTime);
    }

    /**
     * @return {@code true} if the client time is held and changes only through an advance, {@code false} otherwise
     */
    @Override
    public boolean isClockHeld() {
        return this.clock.isHeld();
    }

    /**
     * Returns the time limit of the ticks that run now. The limit is that of the running advance ({@link SimulationAdvance#getTickTimeLimit()}),
     * otherwise {@link SimulationAdvance#DEFAULT_TICK_TIME_LIMIT}. The control does not measure the time and does not end a tick.
     * <p>
     * Can be called on any thread.
     *
     * @return the limit, or {@code null} while no game is shown, for a network game and if the advance has no limit for its ticks
     */
    @Override
    public @Nullable TickTimeLimit findTickTimeLimit() {
        return this.tickTimeLimit;
    }

    /**
     * Sets the maximum client time that one frame of an advance adds. The length of a longer tick is added in several frames, and the tick runs in
     * the last of them. Without a limit, which is the default, the length of a tick is added in the frame that runs it. The value applies to the
     * shown game and to all later ones.
     *
     * @param milliseconds the time in milliseconds, or {@link #NO_FRAME_TIME_LIMIT}
     * @throws IllegalArgumentException if the time is negative
     */
    @Override
    public void setMaximumFrameTime(long milliseconds) {
        if (milliseconds < 0L) {
            throw Exceptions.newIllegalArgumentException("Invalid maximum time of a frame: {0}", milliseconds);
        }

        this.maximumFrameMicroseconds = milliseconds == NO_FRAME_TIME_LIMIT ? Long.MAX_VALUE : TimeUnit.MILLISECONDS.toMicros(milliseconds);
    }

    /**
     * Checks whether the frame must be drawn. The result is valid between {@link #endUpdate} and {@link #endFrame}. The drawing can be skipped
     * only if an advance is still running after the update and the pacer of the shown game was updated in an earlier frame.
     *
     * @return {@code true} if the frame must be drawn, {@code false} otherwise
     */
    public boolean isFrameDrawn() {
        return !this.drawSkippable || this.findRunningAdvance() == null;
    }

    /**
     * Adds a listener after the others.
     *
     * @param listener the listener
     */
    public void addListener(@NotNull SimulationControlListener listener) {
        this.reporter.addListener(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener; a listener that was not added changes nothing
     */
    public void removeListener(@NotNull SimulationControlListener listener) {
        this.reporter.removeListener(listener);
    }

    /**
     * Checks whether the state is {@link State#ENDED}. An end with {@link SimulationEnd#LEFT_REASON} counts only while a game is shown.
     */
    private boolean isEnded() {
        SimulationEnd known = this.end;

        return known != null && (this.shown != null || !known.getReason().equals(SimulationEnd.LEFT_REASON));
    }

    private @Nullable SimulationAdvance findRunningAdvance() {
        SimulationAdvance current = this.advance;

        return current != null && current.findStop() == null ? current : null;
    }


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
    @Override
    public void show(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        ShownGame previous = this.shown;

        if (previous != null && previous.getSession().isSameGame(session)) {
            this.replaceSession(previous, session, pacer);
            this.updateTickTimeLimit();

            return;
        }

        this.leave();
        this.reporter.beginGame();

        ShownGame game = new ShownGame(this.reporter, session, pacer);

        this.shown = game;
        this.end   = null;

        if (game.isNetwork()) {
            this.stopAdvance(SimulationAdvance.Stop.BLOCKED);
        }

        this.updateTickTimeLimit();

        if (game.isNetwork() || !this.holding) {
            this.clock.release();

            return;
        }

        this.clock.holdAtNextStart();

        pacer.setHeld(true);
    }

    /**
     * Replaces the session and the pacer of the shown game. The new pacer is held if the previous one was; a tick that was granted to the previous
     * pacer and did not run is granted again in the next frame.
     */
    private void replaceSession(@NotNull ShownGame game, @NotNull GameSession session, @NotNull SimulationPacer pacer) {
        SimulationPacer previous = game.getPacer();

        this.countTick(game);

        game.setSession(session);

        if (previous == pacer) {
            return;
        }

        if (previous.isHeld()) {
            previous.setHeld(false);
            pacer.setHeld(true);
        }

        game.setPacer(pacer);

        this.step.dropGrant();
    }

    /**
     * Removes the shown game. Must be called before its session is closed. If the game has no end, its end is set: the detected one, or one with
     * {@link SimulationEnd#LEFT_REASON}; a running advance then stops with {@link SimulationAdvance.Stop#ENDED}. The pacer is no longer held, the
     * end is kept, and the client time follows the host time from its current value. Does nothing while no game is shown.
     */
    @Override
    public void leave() {
        ShownGame game = this.shown;

        if (game == null) {
            return;
        }

        this.countTick(game);
        game.followSimulation();

        if (this.end == null) {
            SimulationEnd found = game.findEnd(true, this.tickTimeLimit);

            if (found != null) {
                this.end(found);
            } else {
                SimulationEnd left = new SimulationEnd.Builder(SimulationEnd.LEFT_REASON).setMessage("The game was left.").build();

                this.setEnd(game, left);
                this.reporter.reportLeftGame(left);
            }
        }

        this.lastTick = game.getSession().getSimulation().getTick();
        this.shown    = null;

        this.updateTickTimeLimit();

        game.release();

        this.clock.release();
    }

    /**
     * Sets an end that the control does not detect. If the shown game already has an end, the call does nothing. While no game is shown, for
     * example after a game could not start, the end replaces the stored one.
     * <p>
     * An end holds the shown game and the client time, except for a network game, and stops an advance with
     * {@link SimulationAdvance.Stop#ENDED}. A tick that is running during the call is counted for the advance. The listeners are called last
     * ({@link SimulationControlListener#onEnded}).
     *
     * @param end the end
     */
    @Override
    public void end(@NotNull SimulationEnd end) {
        ShownGame game = this.shown;

        if (game != null && this.end != null) {
            return;
        }

        this.reporter.reportDelayedEnd();
        this.setEnd(game, end);

        if (game == null) {
            this.lastTick = 0;
        }

        this.reporter.reportEnd(end);
    }

    private void setEnd(@Nullable ShownGame game, @NotNull SimulationEnd end) {
        this.end     = end;
        this.holding = true;

        this.stopAdvance(SimulationAdvance.Stop.ENDED);

        if (game != null && !game.isNetwork()) {
            this.clock.hold();
            game.getPacer().setHeld(true);
        }
    }


    /**
     * Begins the opening of a scene, or of other code that can show a game and fail. An opening that has not ended is ended first
     * ({@link #endOpening}).
     * <p>
     * If a game is shown and left during the opening and its end has the reason {@link SimulationEnd#LEFT_REASON}, the listeners are not called for
     * this end until the result of the opening is known: {@link #endOpening} reports it and {@link #failOpening} replaces it. {@link #findEnd}
     * returns it immediately.
     */
    public void beginOpening() {
        this.reporter.beginOpening();
    }

    /**
     * Ends the opening of a scene that did not fail. Calls the listeners for the end of a game that was shown and left during the opening, if they
     * were not called yet. Does nothing without an opening.
     */
    public void endOpening() {
        this.reporter.endOpening();
    }

    /**
     * Ends the opening of a scene that failed. The game of the scene gets the supplied end:
     * <ul>
     *     <li>a game that was shown during the opening and is still shown ends and is left;</li>
     *     <li>for a game that was shown and left during the opening the end replaces the one with {@link SimulationEnd#LEFT_REASON};</li>
     *     <li>if no game is shown and none was shown during the opening, the end is set as for a game that could not start ({@link #end}).</li>
     * </ul>
     * A game of the scene that ended for another reason keeps its end, and a game that was shown before the opening is not changed.
     *
     * @param end the end, for example of a failure ({@link SimulationEnd#ofFailure})
     */
    public void failOpening(@NotNull SimulationEnd end) {
        boolean sceneGame = this.reporter.isShownInOpening();
        boolean replaced = this.reporter.discardDelayedEnd();

        this.reporter.endOpening();

        if (replaced) {
            this.setEnd(null, end);
            this.reporter.reportEnd(end);
        } else if (sceneGame == (this.shown != null)) {
            this.end(end);
            this.leave();
        }
    }


    /**
     * Holds the shown game between two ticks and holds the client time at its current value. An advance stops with
     * {@link SimulationAdvance.Stop#CANCELED}, also if it is pending. In {@link State#LOADING} the next shown game is held. In
     * {@link State#ENDED} the call does nothing.
     *
     * @throws IllegalStateException if the shown game is a network game that did not end
     */
    public void hold() {
        ShownGame game = this.shown;

        if (this.isEnded()) {
            return;
        }

        if (game != null && game.isNetwork()) {
            throw Exceptions.newIllegalStateException("A network game cannot be held.");
        }

        this.holding = true;

        this.stopAdvance(SimulationAdvance.Stop.CANCELED);

        if (game != null) {
            this.clock.hold();
            game.getPacer().setHeld(true);
        }
    }

    /**
     * Ends the hold of the shown game: its pacer runs the ticks, starting without owed time, and the client time follows the host time from its
     * current value. An advance stops with {@link SimulationAdvance.Stop#CANCELED}. In {@link State#LOADING} the next shown game is not held. In
     * {@link State#ENDED} only the client time is released; the game stays held and the next shown game is held.
     */
    public void release() {
        ShownGame game = this.shown;

        this.stopAdvance(SimulationAdvance.Stop.CANCELED);

        if (!this.isEnded()) {
            this.holding = false;

            if (game != null) {
                game.getPacer().setHeld(false);
            }
        }

        this.clock.release();
    }

    /**
     * Runs ticks of the held game from the next frame on until the advance stops ({@link SimulationAdvance#findStop}); the game stays held
     * between and after the ticks. In {@link State#LOADING} the advance is pending until the next game is shown. In {@link State#ENDED} it stops
     * immediately with {@link SimulationAdvance.Stop#ENDED} and runs no tick. In every case {@link #endFrame} marks the advance as done.
     *
     * @param advance the advance, not used before
     * @throws IllegalStateException if another advance is not done yet, the advance was used before, or the shown or next game is not held
     */
    public void advance(@NotNull SimulationAdvance advance) {
        if (this.advance != null) {
            throw Exceptions.newIllegalStateException("Another advance is not done yet.");
        }

        if (this.getState() == State.RUNNING || !this.holding) {
            throw Exceptions.newIllegalStateException("The game is not held.");
        }

        advance.markUsed();

        this.advance = advance;

        if (this.isEnded()) {
            advance.stop(SimulationAdvance.Stop.ENDED);
        }
    }


    /**
     * Begins a frame. Must be the first call of the frame. An advance whose time limit elapsed stops here, unless only a part of the length of its
     * next tick was added; that tick still runs. If the advance does not stop, the length of the next tick, or the next part of it, is added to the
     * client time, and the pacer is granted the tick once its full length was added. No time is added and no tick is granted while no game is
     * shown, before the first update of the pacer and during a seek of a replay.
     *
     * @param hostTime the host time of the frame in milliseconds, not less than that of the previous frame
     * @return the client time of the frame in milliseconds, as {@link #getTime} returns it
     */
    public long beginFrame(long hostTime) {
        ShownGame game = this.shown;
        SimulationAdvance running = this.findRunningAdvance();

        this.drawSkippable = false;

        this.clock.setHostTime(hostTime);
        this.step.beginFrame();

        if (game != null) {
            game.followSimulation();
        }

        if (running != null && !this.step.isTimeOwed() && running.isTimeUp(hostTime)) {
            this.stopAdvance(SimulationAdvance.Stop.TIME_LIMIT);
        } else if (running != null && game != null && game.isPacerUpdated() && !game.isSeeking()) {
            this.step.advance(game, this.clock, this.maximumFrameMicroseconds);
        }

        this.updateTickTimeLimit();

        return this.getTime(hostTime);
    }

    /**
     * Ends the update of the frame. Must be called after the scene's update returned and before the drawing. Counts the granted tick if it ran,
     * detects the end of the game, evaluates the condition of the advance and stops the advance if a stop reason applies.
     */
    public void endUpdate() {
        ShownGame game = this.shown;

        if (game == null) {
            return;
        }

        this.drawSkippable = game.isPacerUpdated();

        game.checkPacerUpdate();

        this.countTick(game);

        // A replaced simulation has its own tick count; it is not compared with the count before the update.
        boolean blocked = !game.followSimulation() && this.step.isBlocked(game);

        game.getPacer().revokeTick();

        SimulationEnd found = this.end == null ? game.findEnd(false, this.tickTimeLimit) : null;

        if (found != null) {
            this.end(found);
        }

        SimulationAdvance running = this.findRunningAdvance();

        if (running == null) {
            return;
        }

        if (this.step.isRun()) {
            running.checkTick();
        } else if (blocked) {
            this.stopAdvance(SimulationAdvance.Stop.BLOCKED);
        }
    }

    /**
     * Ends the frame. Must be the last call of the frame, also if the drawing was skipped. Marks a stopped advance as done
     * ({@link SimulationAdvance#isDone}); after that {@link #advance} accepts the next one.
     */
    public void endFrame() {
        SimulationAdvance current = this.advance;

        if (current != null && current.findStop() != null) {
            current.finish();

            this.advance = null;
        }
    }

    /**
     * Sets the time limit of the ticks that run until the next call.
     */
    private void updateTickTimeLimit() {
        ShownGame game = this.shown;
        SimulationAdvance running = this.findRunningAdvance();
        long milliseconds = running != null ? running.getTickTimeLimit() : SimulationAdvance.DEFAULT_TICK_TIME_LIMIT;

        if (game == null || game.isNetwork() || milliseconds == SimulationAdvance.NO_TIME_LIMIT) {
            this.tickTimeLimit = null;

            return;
        }

        TickRunner tickRunner = game.getSession().getSimulation().getGame().getTickRunner();
        TickTimeLimit current = this.tickTimeLimit;

        if (current == null || current.getTickRunner() != tickRunner || current.getMilliseconds() != milliseconds) {
            this.tickTimeLimit = new TickTimeLimit(tickRunner, milliseconds);
        }
    }

    /**
     * Counts the granted tick for the advance if the pacer was updated and the game ran the tick. Counts at most one tick per frame.
     */
    private void countTick(@NotNull ShownGame game) {
        SimulationAdvance current = this.advance;

        if (current != null && this.step.countRun(game)) {
            current.countTick();
        }
    }

    /**
     * Stops the advance if it runs, revokes a granted tick for which no update was called, and discards the remaining client time of the tick.
     */
    private void stopAdvance(SimulationAdvance.@NotNull Stop reason) {
        SimulationAdvance running = this.findRunningAdvance();

        if (running != null) {
            running.stop(reason);

            this.step.cancel(this.shown);
        }
    }
}
