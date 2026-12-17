package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.jetbrains.annotations.NotNull;

/**
 * Gives a room the games it plays: the game of a setup with its command types ({@link GameSource}), the wire form of a setup and this machine's
 * maps as a network lobby offers, sends and keeps them.
 */
public interface RoomGames extends GameSource {
    /**
     * @return the codec of the wire form of a game setup
     */
    @NotNull GameSetupCodec getSetupCodec();

    /**
     * @return the maps of this machine as a network lobby offers, sends and keeps them
     */
    @NotNull LobbyMaps getLobbyMaps();
}
