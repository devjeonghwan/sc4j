package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Plays back a replay file read by its format ({@link GameFileFormat#readPlayback}): a player creates a game from {@link #getSetup()} with the
 * mod's game definition, brings it to the replay's start ({@link #restoreStart}) and runs it with the replay's inputs ({@link #createInputs})
 * up to {@link #getEndTick()}, for example in a {@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer}. A headless task, a client and a
 * server play a replay of any format through it.
 */
public interface GamePlayback {
    /**
     * @return the setup of the recorded game, which the replayed game is created from
     */
    @NotNull GameSetup getSetup();

    /**
     * @return the tick the recording ended at, the first tick it did not record
     */
    int getEndTick();


    /**
     * Brings a game created from {@link #getSetup()}, before its first tick, to the replay's start, such as the state a recording of a resumed
     * game started from.
     *
     * @param game the game
     * @throws IllegalStateException if the game ran a tick already
     * @throws IOException           if the replay's start does not fit the game
     */
    void restoreStart(@NotNull Game game) throws IOException;

    /**
     * Creates the tick inputs that play the replay back in the simulation of a game brought to the replay's start, counting the state hash
     * checkpoints the replayed game does not reach.
     *
     * @return the created inputs
     */
    @NotNull PlaybackInputs createInputs();
}
