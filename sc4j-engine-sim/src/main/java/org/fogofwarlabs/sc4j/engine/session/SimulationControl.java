package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Controls the shown game and the client's time from outside the game: it holds the game before its first tick, runs its ticks on request
 * ({@link #advance}), lets it run freely ({@link #release}) and tells how it ended ({@link #findEnd}). It opens no window, starts no thread and
 * reads no clock; the frame loop passes the host time in.
 * <p>
 * Three sides call it, all on the thread that runs the frames:
 * <ul>
 *     <li>What shows a game calls {@link #show} when the game opens, {@link #leave} when it is left and {@link #end} for an end the control does
 *     not find itself. These calls may come at any point of a frame, {@link #end} also within a tick.</li>
 *     <li>What drives the game calls {@link #hold}, {@link #release} and {@link #advance}, between two frames.</li>
 *     <li>The frame loop calls, in each frame and in this order:
 *     <ol>
 *         <li>{@link #beginFrame} once, before anything of the frame reads the client time;</li>
 *         <li>{@link #getTime} as often as it needs the client time, and again after a scene opened, since {@link #show} may move the time;</li>
 *         <li>the update of the scene, whose {@link SimulationPacer#update} runs the granted tick;</li>
 *         <li>{@link #endUpdate} once, after the update;</li>
 *         <li>{@link #isFrameDrawn}, then the drawing unless the answer is {@code false};</li>
 *         <li>{@link #endFrame} once, drawn or not. An advance that stopped is done after it.</li>
 *     </ol></li>
 * </ul>
 * <p>
 * <b>Client time.</b> The client time follows the host time at a constant offset, or it stands ({@link #isClockHeld}). It stands while a shown
 * game is held or ended, runs on once the game is left, and never goes back. {@link #show} of a held game sets it to the next multiple of
 * {@value #CLOCK_START_MILLISECONDS} ms, where it stays until the scene asked the pacer for the first time; from then on an advance moves it by
 * the length of each tick, in slices of at most {@value #MAXIMUM_SLICE_MILLISECONDS} ms per frame. The tick runs in the frame of its last
 * slice, so a frame runs at most one tick of an advance. An untimed tick takes {@value #UNTIMED_TICK_MILLISECONDS} ms.
 * <p>
 * <b>Ticks.</b> A tick of an advance ran if the update asked the pacer and {@link Simulation#getTick()} rose, ticks of a paused game included.
 * If the update did not ask the pacer or no tick ran, the advance stops with {@link SimulationAdvance.Stop#BLOCKED}. While a replay seeks,
 * which moves the game without the pacer, the advance waits and the client time stands. The next advance after a blocked one moves the client
 * time for its tick again.
 * <p>
 * <b>Ends.</b> Each shown game ends once and the first end wins. {@link #endUpdate} and {@link #leave} find these ends themselves:
 * {@link SimulationEnd#ERROR_REASON} for a failed simulation, {@link SimulationEnd#OUTCOME_REASON} for a decided local game with participants,
 * {@link SimulationEnd#FINISHED_REASON} for a replay whose {@link ReplayPlayer} reached the replay's end. A network game's outcome counts only
 * when the game is left, since late inputs may still change it. An end holds the shown game and the client time; the next shown game is held
 * again, also if the ended one ran freely. A game that was merely left ({@link SimulationEnd#LEFT_REASON}) leads back to {@link State#LOADING},
 * so an advance waits for the next game.
 * <p>
 * A network game ({@link GameSession.Kind#NETWORK}) is shown but never held: its pacer and the client time run until it is left.
 */
public final class SimulationControl {
    /**
     * The client time of a held game's start is a multiple of this time.
     */
    public static final long CLOCK_START_MILLISECONDS = 600_000L;
    /**
     * The most client time one frame of an advance takes.
     */
    public static final long MAXIMUM_SLICE_MILLISECONDS = 42L;
    /**
     * The client time an advance takes for an untimed tick ({@link SimulationPacer#setUntimedTicks}).
     */
    public static final long UNTIMED_TICK_MILLISECONDS = 16L;

    /**
     * Names what the control does with the shown game.
     */
    public enum State {
        /**
         * No game is shown and none ended but by being left, for example in the menus and while a game loads.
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
         * The shown game runs freely: it was released or is a network game.
         */
        RUNNING,
        /**
         * The shown game ended, or the last one did before it was left; until the next game is shown.
         */
        ENDED
    }

    /**
     * Holds the shown game: its session, pacer and the simulation whose ticks the control hears.
     */
    private static final class ShownGame {
        private final @NotNull TickListener tickListener;

        private @NotNull GameSession session;
        private @NotNull SimulationPacer pacer;
        private @NotNull Simulation simulation;

        private boolean pacerAsked;

        private ShownGame(@NotNull GameSession session, @NotNull SimulationPacer pacer, @NotNull TickListener tickListener) {
            this.tickListener = tickListener;

            this.session    = session;
            this.pacer      = pacer;
            this.simulation = session.getSimulation();

            this.pacerAsked = false;

            this.simulation.addTickListener(tickListener);
        }

        private boolean isNetwork() {
            return this.session.getKind() == GameSession.Kind.NETWORK;
        }

        private boolean isSeeking() {
            return this.session.getDriver() instanceof ReplayPlayer player && player.isSeeking();
        }

        /**
         * Moves the tick listener to the session's simulation if a restart replaced it.
         *
         * @return {@code true} if the simulation was replaced, {@code false} otherwise
         */
        private boolean followSimulation() {
            Simulation current = this.session.getSimulation();

            if (current == this.simulation) {
                return false;
            }

            this.simulation.removeTickListener(this.tickListener);
            current.addTickListener(this.tickListener);

            this.simulation = current;

            return true;
        }

        /**
         * Finds the end the game reached by itself.
         *
         * @param leaving {@code true} if the game is left, {@code false} if it goes on
         * @return the created {@link SimulationEnd} instance, or {@code null} if the game did not end
         */
        private @Nullable SimulationEnd findEnd(boolean leaving) {
            GameSession current = this.session;
            GameSession.Kind kind = current.getKind();

            if (this.simulation.isFailed()) {
                return new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).setMessage("A tick of the game failed.").build();
            }

            if (kind == GameSession.Kind.REPLAY) {
                boolean finished = current.getDriver() instanceof ReplayPlayer player && player.isFinished();

                return finished ? new SimulationEnd.Builder(SimulationEnd.FINISHED_REASON).setMessage("The replay is finished.").build() : null;
            }

            GameOutcome outcome = this.simulation.getGame().getOutcome();
            Player localPlayer = current.findLocalPlayer();

            if (kind == GameSession.Kind.NETWORK && !leaving || outcome.getParticipants().isEmpty() || !outcome.isGameOver()) {
                return null;
            }

            return SimulationEnd.ofOutcome(localPlayer != null ? outcome.getOutcome(localPlayer) : null);
        }

        /**
         * Lets go of the game: the control hears no further tick of it, and a held pacer runs its ticks itself again.
         */
        private void release() {
            this.simulation.removeTickListener(this.tickListener);

            if (this.pacer.isHeld()) {
                this.pacer.setHeld(false);
            }
        }
    }

    private final @NotNull List<@NotNull SimulationControlListener> listeners;
    private final @NotNull TickListener tickListener;

    private @Nullable ShownGame shown;
    private boolean holding;
    private @Nullable SimulationEnd end;
    private int lastTick;

    private long hostTime;
    private long clockOffset;
    private boolean clockHeld;
    private long clockMicroseconds;

    private @Nullable SimulationAdvance advance;
    private boolean drawSkippable;

    /**
     * The client time the next tick of the advance still takes before the tick is granted, {@code 0} between ticks.
     */
    private long owedMicroseconds;
    /**
     * Whether the client time of the next tick has passed and the tick did not run yet.
     */
    private boolean tickDue;
    private boolean tickGranted;
    private boolean tickRan;
    private int tickBefore;

    /**
     * Creates a {@link SimulationControl} instance without a game, whose client time is the host time.
     *
     * @param held {@code true} to hold the first shown game before its first tick, {@code false} to let it run; every later game is held
     */
    public SimulationControl(boolean held) {
        this.listeners    = new ArrayList<>();
        this.tickListener = (game, tick) -> this.notifyTick(game);

        this.shown    = null;
        this.holding  = held;
        this.end      = null;
        this.lastTick = 0;

        this.hostTime          = 0L;
        this.clockOffset       = 0L;
        this.clockHeld         = false;
        this.clockMicroseconds = 0L;

        this.advance       = null;
        this.drawSkippable = false;

        this.owedMicroseconds = 0L;
        this.tickDue          = false;
        this.tickGranted      = false;
        this.tickRan          = false;
        this.tickBefore       = 0;
    }

    /**
     * @return what the control does with the shown game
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
    public @Nullable GameSession findSession() {
        ShownGame game = this.shown;

        return game != null ? game.session : null;
    }

    /**
     * Returns the number of ticks the shown game ran ({@link Simulation#getTick()}). Once the game was left the number stays until the next game.
     *
     * @return the number of ticks, {@code 0} before the first game and after a game that could not start
     */
    public int getTick() {
        ShownGame game = this.shown;

        return game != null ? game.session.getSimulation().getTick() : this.lastTick;
    }

    /**
     * @return the end of the shown game, or the last end while none is shown; {@code null} if the shown game did not end or no end is known
     */
    public @Nullable SimulationEnd findEnd() {
        return this.end;
    }

    /**
     * @return the advance that is not done yet, stopped or not, or {@code null} if none is under way
     */
    public @Nullable SimulationAdvance findAdvance() {
        return this.advance;
    }

    /**
     * @return {@code true} if the client time stands and only an advance moves it, {@code false} if it follows the host time
     */
    public boolean isClockHeld() {
        return this.clockHeld;
    }

    /**
     * Returns the client time at a host time. The call changes nothing.
     *
     * @param hostTime the host time in milliseconds, the frame's ({@link #beginFrame}) or a later one
     * @return the client time in milliseconds, the same for every host time while the clock is held
     */
    public long getTime(long hostTime) {
        return this.clockHeld ? TimeUnit.MICROSECONDS.toMillis(this.clockMicroseconds) : hostTime + this.clockOffset;
    }

    /**
     * Tells whether the frame is drawn, asked between {@link #endUpdate} and {@link #endFrame}. Only the frames of an advance that goes on may
     * stay undrawn, in a shown game whose pacer was asked before the frame. The frame an advance stops in is drawn, and so is every frame
     * without an advance or while one waits for a game.
     *
     * @return {@code true} if the frame is drawn, {@code false} if the frame loop may skip the drawing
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
        this.listeners.add(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener; a listener that was not added changes nothing
     */
    public void removeListener(@NotNull SimulationControlListener listener) {
        this.listeners.remove(listener);
    }

    /**
     * Checks whether an end keeps the control from running ticks. The end of a game that was merely left does not once no game is shown.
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
     * Shows a game, before the first update of its pacer. A game shown before is left first ({@link #leave}).
     * <p>
     * A held game starts at the next multiple of {@value #CLOCK_START_MILLISECONDS} ms above the current client time, and an advance that waits
     * for a game goes on with it. A network game is not held; an advance that waits stops with {@link SimulationAdvance.Stop#BLOCKED}.
     * <p>
     * A session over the driver of the shown one ({@link GameSession#getDriver()}) shows the same game: only the session and the pacer are
     * replaced; the end, the hold, the client time and a running advance stay. A replay that a seek back restarts within its
     * {@link ReplayPlayer} needs no call.
     *
     * @param session the session of the game
     * @param pacer   the pacer that runs the game's ticks
     */
    public void show(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        ShownGame previous = this.shown;

        if (previous != null && previous.session.getDriver() == session.getDriver()) {
            this.replaceSession(previous, session, pacer);

            return;
        }

        this.leave();

        ShownGame game = new ShownGame(session, pacer, this.tickListener);

        this.shown = game;
        this.end   = null;

        if (game.isNetwork()) {
            this.stopAdvance(SimulationAdvance.Stop.BLOCKED);
        }

        if (game.isNetwork() || !this.holding) {
            this.releaseClock();

            return;
        }

        long start = (this.getTime(this.hostTime) / CLOCK_START_MILLISECONDS + 1L) * CLOCK_START_MILLISECONDS;

        this.clockHeld         = true;
        this.clockMicroseconds = TimeUnit.MILLISECONDS.toMicros(start);

        pacer.setHeld(true);
    }

    /**
     * Replaces the session and the pacer of the shown game. The new pacer takes the hold of the old one; a tick granted to the old one is
     * granted again in the next frame.
     */
    private void replaceSession(@NotNull ShownGame game, @NotNull GameSession session, @NotNull SimulationPacer pacer) {
        SimulationPacer previous = game.pacer;

        this.countTick(game);

        game.session = session;

        if (previous == pacer) {
            return;
        }

        boolean held = previous.isHeld();

        if (held) {
            previous.setHeld(false);
            pacer.setHeld(true);
        }

        game.pacer       = pacer;
        this.tickGranted = false;
    }

    /**
     * Tells that the shown game is left, before its session closes. A game without an end ends now: with the end it reached by itself, or with
     * {@link SimulationEnd#LEFT_REASON}, and an advance stops with {@link SimulationAdvance.Stop#ENDED}. The pacer is let go, the end is kept and
     * the client time follows the host time from where it stands. Does nothing while no game is shown.
     */
    public void leave() {
        ShownGame game = this.shown;

        if (game == null) {
            return;
        }

        this.countTick(game);
        game.followSimulation();

        if (this.end == null) {
            SimulationEnd found = game.findEnd(true);

            this.end(found != null ? found : new SimulationEnd.Builder(SimulationEnd.LEFT_REASON).setMessage("The game was left.").build());
        }

        this.lastTick = game.session.getSimulation().getTick();
        this.shown    = null;

        game.release();

        this.releaseClock();
    }

    /**
     * Tells an end the control does not find itself. The end of a shown game counts if the game has none yet. Without a shown game, as for a
     * game that could not start, the end replaces the kept one.
     * <p>
     * An end holds the shown game and the client time, unless it is a network game, and stops an advance with
     * {@link SimulationAdvance.Stop#ENDED}; a tick that runs meanwhile still counts. Then the listeners hear it
     * ({@link SimulationControlListener#onEnded}).
     *
     * @param end the end
     */
    public void end(@NotNull SimulationEnd end) {
        ShownGame game = this.shown;

        if (game != null && this.end != null) {
            return;
        }

        this.end     = end;
        this.holding = true;

        this.stopAdvance(SimulationAdvance.Stop.ENDED);

        if (game == null) {
            this.lastTick = 0;
        }

        if (game != null && !game.isNetwork()) {
            this.holdClock();

            if (!game.pacer.isHeld()) {
                game.pacer.setHeld(true);
            }
        }

        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onEnded(end);
        }
    }


    /**
     * Holds the game: a game that runs freely stops between two ticks and the client time stands where it is. An advance stops with
     * {@link SimulationAdvance.Stop#CANCELED}, also one that waits for a game. While the control waits for a game ({@link State#LOADING}), that
     * game will be held. A held or ended game stays as it is.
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

        if (game != null && !game.pacer.isHeld()) {
            this.holdClock();
            game.pacer.setHeld(true);
        }
    }

    /**
     * Lets the held game run freely: its pacer runs the ticks from no owed time, and the client time follows the host time from where it stands.
     * An advance stops with {@link SimulationAdvance.Stop#CANCELED}. While the control waits for a game ({@link State#LOADING}), that game will not
     * be held. For an ended game only the client time runs on; the game stays held and the next one will be held. A game that runs stays as it
     * is.
     */
    public void release() {
        ShownGame game = this.shown;

        this.stopAdvance(SimulationAdvance.Stop.CANCELED);

        if (!this.isEnded()) {
            this.holding = false;

            if (game != null && game.pacer.isHeld()) {
                game.pacer.setHeld(false);
            }
        }

        this.releaseClock();
    }

    /**
     * Runs ticks of the held game from the next frame on, until the advance stops ({@link SimulationAdvance#findStop}); the game is held again
     * then. An advance asked for while the control waits for a game ({@link State#LOADING}) waits for it. After an end ({@link State#ENDED}) the
     * advance stops at once with {@link SimulationAdvance.Stop#ENDED} and no tick. In each case the advance is done only at the end of a frame
     * ({@link #endFrame}).
     *
     * @param advance the advance, not used before
     * @throws IllegalStateException if another advance is not done yet, the advance was used before, or the game runs freely or will when shown
     */
    public void advance(@NotNull SimulationAdvance advance) {
        if (this.advance != null) {
            throw Exceptions.newIllegalStateException("An advance already runs.");
        }

        if (this.getState() == State.RUNNING || !this.holding) {
            throw Exceptions.newIllegalStateException("Only a held game advances.");
        }

        advance.take();

        this.advance = advance;

        if (this.isEnded()) {
            advance.stop(SimulationAdvance.Stop.ENDED);
        }
    }


    /**
     * Begins a frame, the first call of the control in it. An advance whose time limit passed stops here between two ticks; otherwise it moves the
     * client time by the next slice and grants the pacer the tick with the last slice. Nothing moves while the advance waits for a game, for
     * the first time the scene asks the pacer, or for the seek of a replay.
     *
     * @param hostTime the host time of the frame in milliseconds, not below that of the frame before
     * @return the client time of the frame in milliseconds, as {@link #getTime} returns it
     */
    public long beginFrame(long hostTime) {
        ShownGame game = this.shown;
        SimulationAdvance running = this.findRunningAdvance();

        this.hostTime      = hostTime;
        this.drawSkippable = false;
        this.tickGranted   = false;
        this.tickRan       = false;

        if (game != null) {
            game.followSimulation();
        }

        if (running != null && this.owedMicroseconds == 0L && running.isTimeUp(hostTime)) {
            this.stopAdvance(SimulationAdvance.Stop.TIME_LIMIT);
        } else if (running != null && game != null && game.pacerAsked && !game.isSeeking()) {
            this.moveTick(game);
        }

        return this.getTime(hostTime);
    }

    /**
     * Moves the client time by the next slice of the next tick, and grants the tick once its whole time passed.
     */
    private void moveTick(@NotNull ShownGame game) {
        if (!this.tickDue) {
            if (this.owedMicroseconds == 0L) {
                long length = game.pacer.getNextTickMicroseconds();

                this.owedMicroseconds = length > 0L ? length : TimeUnit.MILLISECONDS.toMicros(UNTIMED_TICK_MILLISECONDS);
            }

            long slice = Math.min(this.owedMicroseconds, TimeUnit.MILLISECONDS.toMicros(MAXIMUM_SLICE_MILLISECONDS));

            this.clockMicroseconds += slice;
            this.owedMicroseconds -= slice;
            this.tickDue = this.owedMicroseconds == 0L;
        }

        if (this.tickDue) {
            this.tickBefore  = game.simulation.getTick();
            this.tickGranted = true;

            game.pacer.grantTick();
        }
    }

    /**
     * Ends the update of the frame, after the scene's update returned and before the drawing. Counts the granted tick if it ran, finds the end of
     * the game, then stops the advance if a reason applies: the end, the condition of the advance, its ticks, or a tick that did not run.
     * The condition is asked here.
     */
    public void endUpdate() {
        ShownGame game = this.shown;

        if (game == null) {
            return;
        }

        HeldTick heldTick = game.pacer.getHeldTick();

        this.drawSkippable = game.pacerAsked;

        if (!game.pacer.isHeld() || heldTick != HeldTick.NONE && heldTick != HeldTick.GRANTED) {
            game.pacerAsked = true;
        }

        this.countTick(game);

        // The ticks of a replaced simulation do not compare with those before the update.
        boolean replaced = game.followSimulation();
        boolean blocked = this.tickGranted && !replaced && game.simulation.getTick() == this.tickBefore && !game.isSeeking();

        if (heldTick == HeldTick.GRANTED) {
            game.pacer.setHeld(true);
        }

        SimulationEnd found = this.end == null ? game.findEnd(false) : null;

        if (found != null) {
            this.end(found);
        }

        SimulationAdvance running = this.findRunningAdvance();

        if (running == null) {
            return;
        }

        if (this.tickRan) {
            running.checkTick();
        } else if (blocked) {
            this.stopAdvance(SimulationAdvance.Stop.BLOCKED);
        }
    }

    /**
     * Ends the frame, the last call of the control in it, drawn or not: a stopped advance is done ({@link SimulationAdvance#isDone}) and the next
     * one may be asked for.
     */
    public void endFrame() {
        SimulationAdvance current = this.advance;

        if (current != null && current.findStop() != null) {
            current.finish();

            this.advance = null;
        }
    }

    /**
     * Counts the granted tick for the advance if the pacer was asked for it and the game ran it, once per frame.
     */
    private void countTick(@NotNull ShownGame game) {
        SimulationAdvance current = this.advance;

        if (current == null || !this.tickGranted || game.pacer.getHeldTick() == HeldTick.GRANTED || game.simulation.getTick() <= this.tickBefore) {
            return;
        }

        this.tickDue     = false;
        this.tickGranted = false;
        this.tickRan     = true;

        current.countTick();
    }

    /**
     * Stops the advance if it runs, takes back a tick the pacer was not asked for yet, and drops the rest of the tick's time.
     */
    private void stopAdvance(SimulationAdvance.@NotNull Stop reason) {
        ShownGame game = this.shown;
        SimulationAdvance running = this.findRunningAdvance();

        if (running == null) {
            return;
        }

        running.stop(reason);

        this.owedMicroseconds = 0L;
        this.tickDue          = false;

        if (game != null && game.pacer.getHeldTick() == HeldTick.GRANTED) {
            this.tickGranted = false;

            game.pacer.setHeld(true);
        }
    }

    private void holdClock() {
        if (!this.clockHeld) {
            this.clockMicroseconds = TimeUnit.MILLISECONDS.toMicros(this.getTime(this.hostTime));
            this.clockHeld         = true;
        }
    }

    private void releaseClock() {
        if (this.clockHeld) {
            this.clockOffset = this.getTime(this.hostTime) - this.hostTime;
            this.clockHeld   = false;
        }
    }

    private void notifyTick(@NotNull Game game) {
        int ran = game.getClock().getTick();

        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onTick(ran);
        }
    }
}
