package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the shared services of the engine default scenes on an offscreen client: games without maps and a look of one font.
 */
final class StandardClientScenario {
    /**
     * Offers no maps and creates no games.
     */
    private static final class MaplessGames implements ModGames {
        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return List.of();
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            throw Exceptions.newUnsupportedOperationException("The test games have no lobby maps.");
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            throw Exceptions.newUnsupportedOperationException("The test games have no setup codec.");
        }

        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            throw Exceptions.newUnsupportedOperationException("The test games create no game.");
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            throw Exceptions.newUnsupportedOperationException("The test games have no commands.");
        }

        @Override
        public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
            throw Exceptions.newUnsupportedOperationException("The test games create no setup.");
        }
    }

    /**
     * Looks like the default scenes with one font.
     */
    private static final class FontLook implements ClientLook {
        private final @NotNull Font font;

        private FontLook(@NotNull Font font) {
            this.font = font;
        }

        @Override
        public @NotNull Font getFont() {
            return this.font;
        }

        @Override
        public void close() {
            // The test closes the font.
        }
    }

    /**
     * Creates the shared services of the default scenes on a client, with games without maps and a look of one font.
     *
     * @param client the client
     * @param font   the font of the look, closed by the caller
     * @return the created {@link StandardClient} instance, closed by the caller
     */
    static @NotNull StandardClient createMapless(@NotNull SceneClient client, @NotNull Font font) {
        return new StandardClient(client, new MaplessGames(), new FontLook(font));
    }


    private StandardClientScenario() {
    }
}
