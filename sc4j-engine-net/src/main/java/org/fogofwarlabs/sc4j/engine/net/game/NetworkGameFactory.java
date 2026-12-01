package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.net.DatagramLink;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.jetbrains.annotations.NotNull;

/**
 * Gives a {@link NetworkGame} what the mod decides about the game its room starts: the game of the start's setup in its start state, the
 * command types of the game, and optionally the game link (for example with added latency to try a game under bad network conditions) and the
 * transport's timing.
 *
 * @param <A> the type of the network's addresses
 */
public interface NetworkGameFactory<A> {
    /**
     * Creates the game of a setup in its start state, ready for its first tick; every machine creates the same game from the same setup.
     *
     * @param setup the setup of the start
     * @return the created {@link Game} instance
     */
    @NotNull Game createGame(@NotNull GameSetup setup);

    /**
     * @return the command types of the game by id
     */
    @NotNull CommandRegistry<? extends CommandType<?>> getCommands();

    /**
     * Creates the link of the game's transport over the network's game port.
     *
     * @param port  the network's game port
     * @param start the started game
     * @return the link, by default the port itself
     */
    default @NotNull DatagramLink<A> createGameLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
        return port;
    }

    /**
     * @return the resend, overdue and drop times of the game's transport, by default {@link TransportTimeouts#DEFAULTS}
     */
    default @NotNull TransportTimeouts getTimeouts() {
        return TransportTimeouts.DEFAULTS;
    }
}
