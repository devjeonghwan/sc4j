package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Stores the session and the pacer of the game shown to a {@link SimulationControl} and the simulation the tick listener is added to.
 */
final class ShownGame {
    private final @NotNull TickListener tickListener;

    private @NotNull GameSession session;
    private @NotNull SimulationPacer pacer;
    private @NotNull Simulation simulation;

    private boolean pacerUpdated;

    /**
     * Creates a {@link ShownGame} instance and adds the tick listener to the simulation of the session.
     *
     * @param tickListener the listener of the game's ticks
     * @param session      the session of the game
     * @param pacer        the pacer of the game's ticks
     */
    ShownGame(@NotNull TickListener tickListener, @NotNull GameSession session, @NotNull SimulationPacer pacer) {
        this.tickListener = tickListener;

        this.session    = session;
        this.pacer      = pacer;
        this.simulation = session.getSimulation();

        this.pacerUpdated = false;

        this.simulation.addTickListener(tickListener);
    }

    /**
     * @return the session of the game
     */
    @NotNull GameSession getSession() {
        return this.session;
    }

    /**
     * Sets another session of the same game ({@link GameSession#isSameGame}).
     *
     * @param session the session
     */
    void setSession(@NotNull GameSession session) {
        this.session = session;
    }

    /**
     * @return the pacer of the game's ticks
     */
    @NotNull SimulationPacer getPacer() {
        return this.pacer;
    }

    /**
     * Sets another pacer of the game's ticks.
     *
     * @param pacer the pacer
     */
    void setPacer(@NotNull SimulationPacer pacer) {
        this.pacer = pacer;
    }

    /**
     * @return the simulation the tick listener is added to; after a restart that of the session once {@link #followSimulation} was called
     */
    @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return {@code true} if an update of a pacer of the game was called ({@link #checkPacerUpdate}), {@code false} otherwise
     */
    boolean isPacerUpdated() {
        return this.pacerUpdated;
    }

    /**
     * @return {@code true} if the game is a network game, which is not held, {@code false} otherwise
     */
    boolean isNetwork() {
        return this.session.getKind() == GameSession.Kind.NETWORK;
    }

    /**
     * @return {@code true} if the game is a replay that seeks and runs ticks without the pacer, {@code false} otherwise
     */
    boolean isSeeking() {
        return this.session.getDriver() instanceof ReplayPlayer player && player.isSeeking();
    }


    /**
     * Checks after an update of the scene whether the pacer was updated. An update of a pacer that is not held cannot be observed and counts as
     * called.
     */
    void checkPacerUpdate() {
        if (!this.pacer.isHeld() || this.pacer.isTickRequested()) {
            this.pacerUpdated = true;
        }
    }

    /**
     * Moves the tick listener to the session's simulation if a restart replaced it.
     *
     * @return {@code true} if the simulation was replaced, {@code false} otherwise
     */
    boolean followSimulation() {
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
     * Creates the end of the game if its simulation failed, its replay finished or its outcome is decided.
     *
     * @param leaving   {@code true} if the game is being left, {@code false} otherwise; the outcome of a network game is evaluated only then
     * @param timeLimit the time limit of the last tick, or {@code null} if it had none
     * @return the created {@link SimulationEnd} instance, or {@code null} if the game did not end
     */
    @Nullable SimulationEnd findEnd(boolean leaving, @Nullable TickTimeLimit timeLimit) {
        GameSession current = this.session;
        GameSession.Kind kind = current.getKind();

        Throwable failure = this.simulation.getGame().getTickRunner().findFailure();

        if (failure != null) {
            StalledTickException stalled = StalledTickException.find(failure);

            return stalled != null ? SimulationEnd.ofStalledTick(stalled, timeLimit) : SimulationEnd.ofFailure(failure);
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
     * Removes the tick listener from the simulation and ends the hold of the pacer.
     */
    void release() {
        this.simulation.removeTickListener(this.tickListener);
        this.pacer.setHeld(false);
    }
}
