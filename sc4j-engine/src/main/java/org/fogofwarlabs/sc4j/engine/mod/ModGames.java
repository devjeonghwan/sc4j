package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerOutcome;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates a mod's games for the parts of the engine that run games without the mod's own code, such as the default headless tasks
 * ({@link org.fogofwarlabs.sc4j.engine.mod.task}): the maps the mod offers, a setup of a game of computer players on one of them, a game of
 * a setup in its start state, how a game ends, and what a network game needs (the wire form of a setup, the command types, the maps of a lobby).
 * A mod registers a {@link Factory} ({@link ModRegistration#registerGames}); the mod host creates the games once the game definition is built.
 */
public interface ModGames {
    /**
     * Creates the games of a mod from its built game definition.
     */
    @FunctionalInterface
    interface Factory {
        /**
         * Creates the games of the mod.
         *
         * @param definition the definition the mod registered for its games
         * @return the created games
         */
        @NotNull ModGames create(@NotNull GameDefinition definition);
    }

    /**
     * @return the maps the mod offers, in the order it lists them; the first is the default map
     */
    @NotNull List<@NotNull MapReference> getMaps();

    /**
     * @return the maps of this machine as a network lobby offers, sends and keeps them
     */
    @NotNull LobbyMaps getLobbyMaps();

    /**
     * @return the codec of the wire form of a game setup
     */
    @NotNull GameSetupCodec getSetupCodec();

    /**
     * @return the command types of the mod's games by id
     */
    @NotNull CommandRegistry<? extends CommandType<?>> getCommands();

    /**
     * Creates the setup of a game of computer players on a map, every playing slot of the map taken.
     *
     * @param map  the map, one of {@link #getMaps()}
     * @param seed the seed of the game's random generator
     * @return the created setup
     * @throws IllegalArgumentException if the mod has no such map
     */
    @NotNull GameSetup createSetup(@NotNull MapReference map, long seed);

    /**
     * Creates a game of a setup in its start state, ready for its first tick.
     *
     * @param setup the setup, whose map is one of the mod's
     * @return the created game
     * @throws IllegalArgumentException if the mod has no map of the setup
     */
    @NotNull Game createGame(@NotNull GameSetup setup);

    /**
     * Checks whether a game is decided.
     *
     * @param game the game
     * @return {@code true} if the game is decided and runs no further, {@code false} otherwise
     */
    boolean isOver(@NotNull Game game);

    /**
     * Returns the outcome of a player of a game.
     *
     * @param game   the game
     * @param player the player
     * @return the outcome, {@link PlayerOutcome#PLAYING} while the player plays on
     */
    @NotNull PlayerOutcome getOutcome(@NotNull Game game, @NotNull Player player);
}
