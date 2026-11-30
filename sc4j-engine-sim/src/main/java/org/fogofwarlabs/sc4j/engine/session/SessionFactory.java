package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.NetworkSession;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates the {@link GameSession}s of a created engine {@link Game}: a local game, a replay or a network game. The mod creates the game and
 * its inputs (a replay's, its own input stream) or its network session; the factory binds them to a simulation and its driver. A local game
 * and a simple replay run each tick when asked and confirm it at once; a network game runs as its session lets it; a replay player with its
 * own driver (a seek) runs as that driver says.
 */
public final class SessionFactory {
    /**
     * Runs a tick whenever asked and confirms it at once: the driver of a game whose ticks never run again.
     */
    private static final class ConfirmingDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        private ConfirmingDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        /**
         * @return the simulation the driver runs
         */
        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }


        /**
         * Runs the next tick of the simulation and confirms it.
         *
         * @return {@code true}: the tick ran
         */
        @Override
        public boolean runTick() {
            this.simulation.tick();
            this.simulation.confirm(this.simulation.getTick());

            return true;
        }
    }

    /**
     * Creates a {@link GameSession} instance of a local game: the local player's commands go to a {@link LocalInputs} queue, which hands them
     * over at each tick.
     *
     * @param game        the game
     * @param localPlayer the player of the person at this machine
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createLocal(@NotNull Game game, @NotNull Player localPlayer) {
        LocalInputs queue = new LocalInputs();

        return createLocal(game, localPlayer, queue, queue);
    }

    /**
     * Creates a {@link GameSession} instance of a local game with a mod's own command path: the local player's commands go to the mod's sink
     * (for example its own turn buffer), and the mod's inputs hand over every command, the local player's included.
     *
     * @param game        the game
     * @param localPlayer the player of the person at this machine
     * @param local       the sink of the local player's commands
     * @param inputs      the inputs of every tick
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createLocal(@NotNull Game game, @NotNull Player localPlayer, @NotNull CommandSink local,
                                                   @NotNull TickInputs inputs) {
        return new GameSession(GameSession.Kind.LOCAL, new ConfirmingDriver(new Simulation(game, inputs)), localPlayer, local, null);
    }

    /**
     * Creates a {@link GameSession} instance of a replay without local player that plays forward: the replay's inputs hand over the recorded
     * commands, for an engine replay its {@link org.fogofwarlabs.sc4j.engine.replay.ReplayController}.
     *
     * @param game   the game, created from the replay's setup
     * @param replay the inputs of the replay
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createReplay(@NotNull Game game, @NotNull TickInputs replay) {
        return createReplay(new ConfirmingDriver(new Simulation(game, replay)));
    }

    /**
     * Creates a {@link GameSession} instance of a replay without local player whose ticks a replay player runs, for example one that seeks
     * through a {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackTimeline}.
     *
     * @param player the driver of the replay's simulation
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createReplay(@NotNull SimulationDriver player) {
        return new GameSession(GameSession.Kind.REPLAY, player, null, null, null);
    }

    /**
     * Creates a {@link GameSession} instance of a network game over this machine's network session, which is bound to the game: the local
     * player's commands go to the session's outgoing sink, and every player's commands, the local player's included, come back through the
     * session's inputs. The computer players every machine runs act in their system's phase.
     *
     * @param session     the network session of this machine
     * @param localPlayer the player of the person at this machine, or {@code null} for an observer
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createNetwork(@NotNull NetworkSession session, @Nullable Player localPlayer) {
        return new GameSession(GameSession.Kind.NETWORK, session, localPlayer, session.getOutgoingSink(), session);
    }


    private SessionFactory() {
    }
}
