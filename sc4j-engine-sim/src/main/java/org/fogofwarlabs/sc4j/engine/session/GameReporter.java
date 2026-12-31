package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Calls the listeners of a {@link SimulationControl}: for each tick of the shown game and exactly once for each end. For a game that was shown and
 * left while a scene opened, the call for the end is delayed until the result of the opening is known.
 */
final class GameReporter implements TickListener {
    private final @NotNull List<@NotNull SimulationControlListener> listeners;

    private boolean opening;
    /**
     * Whether the shown game, or the last one, was shown during the current opening.
     */
    private boolean shownInOpening;
    /**
     * The end of a game that was shown and left during the current opening, while the listeners were not called for it.
     */
    private @Nullable SimulationEnd delayedEnd;

    /**
     * Creates a {@link GameReporter} instance without listeners and without an opening.
     */
    GameReporter() {
        this.listeners = new ArrayList<>();

        this.opening        = false;
        this.shownInOpening = false;
        this.delayedEnd     = null;
    }

    /**
     * @return {@code true} if the shown game, or the last one, was shown during the current opening, {@code false} otherwise
     */
    boolean isShownInOpening() {
        return this.shownInOpening;
    }

    /**
     * Adds a listener after the others.
     *
     * @param listener the listener
     */
    void addListener(@NotNull SimulationControlListener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener; a listener that was not added changes nothing
     */
    void removeListener(@NotNull SimulationControlListener listener) {
        this.listeners.remove(listener);
    }


    /**
     * Begins the opening of a scene. An opening that has not ended is ended first ({@link #endOpening}).
     */
    void beginOpening() {
        this.endOpening();

        this.opening = true;
    }

    /**
     * Ends the opening of a scene and reports the delayed end. Does nothing without an opening.
     */
    void endOpening() {
        this.opening        = false;
        this.shownInOpening = false;

        this.reportDelayedEnd();
    }

    /**
     * Begins the reports of the next shown game: reports the delayed end of the previous one and stores whether a scene is opening.
     */
    void beginGame() {
        this.reportDelayedEnd();

        this.shownInOpening = this.opening;
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        int ran = game.getClock().getTick();

        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onTick(ran);
        }
    }

    /**
     * Calls the listeners for an end.
     *
     * @param end the end
     */
    void reportEnd(@NotNull SimulationEnd end) {
        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onEnded(end);
        }
    }

    /**
     * Reports the end of a game that is left without another end. If the game was shown during the current opening, the end is delayed.
     *
     * @param end the end with {@link SimulationEnd#LEFT_REASON}
     */
    void reportLeftGame(@NotNull SimulationEnd end) {
        if (this.shownInOpening) {
            this.delayedEnd = end;
        } else {
            this.reportEnd(end);
        }
    }

    /**
     * Calls the listeners for the delayed end. Does nothing if no end is delayed.
     */
    void reportDelayedEnd() {
        SimulationEnd delayed = this.delayedEnd;

        if (delayed != null) {
            this.delayedEnd = null;

            this.reportEnd(delayed);
        }
    }

    /**
     * Removes the delayed end without a call of the listeners.
     *
     * @return {@code true} if an end was delayed, {@code false} otherwise
     */
    boolean discardDelayedEnd() {
        boolean delayed = this.delayedEnd != null;

        this.delayedEnd = null;

        return delayed;
    }
}
