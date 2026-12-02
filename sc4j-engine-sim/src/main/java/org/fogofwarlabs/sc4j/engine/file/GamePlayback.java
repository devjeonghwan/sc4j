package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.session.ReplayEnd;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Plays back a replay file read by its format ({@link GameFileFormat#readPlayback}): a player creates a game from {@link #getSetup()} with the
 * mod's game definition and hands it to {@link #createPlayer}, which brings it to the replay's start and creates the
 * {@link ReplayPlayer} that runs it with the replay's inputs to the replay's end. A headless task, a client and a server play a replay of any
 * format through it.
 * <p>
 * By default the playback is the replay's start ({@link #restoreStart}), its inputs ({@link #createInputs}) and its end tick ({@link #getEndTick()}).
 * A game whose playback drives itself, with inputs that also decide the end, a tick listener of its own or setup ticks before the first regular
 * tick, creates its player itself ({@link #createPlayer}).
 */
public interface GamePlayback {
    /**
     * @return the setup of the recorded game, which the replayed game is created from
     */
    @NotNull GameSetup getSetup();

    /**
     * @return the tick the recording ended at, the first tick it did not record, or {@link ReplayEnd#UNKNOWN_TICK} if the playback's own player
     *         decides its end ({@link #createPlayer})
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

    /**
     * Creates the player of the replay over a game created from {@link #getSetup()}, before its first tick, at the replay's start: the driver that
     * the engine's replay task and replay scene run.
     * <p>
     * The default brings the game to the replay's start ({@link #restoreStart}) and creates a player with the replay's inputs
     * ({@link #createInputs}) up to {@link #getEndTick()}, with a pause that runs no tick. A game whose playback drives itself creates the
     * simulation of the game ({@link Simulation}), runs its setup ticks on it ({@link Simulation#setupTick()}), adds its tick listener
     * ({@link Simulation#addTickListener}) and creates the player over the simulation with its own inputs, end and pause mode
     * ({@link ReplayPlayer#ReplayPlayer(Simulation, TickInputs, ReplayEnd, ReplayPlayer.PauseMode, int)}); inputs that compare checkpoints
     * implement {@link PlaybackInputs} ({@link ReplayPlayer#getMismatchCount()}).
     *
     * @param game             the game, created from the replay's setup, before its first tick
     * @param snapshotInterval the ticks between two snapshots of the player's timeline, at least {@code 1}
     * @return the created player
     * @throws IllegalArgumentException if the interval is below {@code 1}
     * @throws IllegalStateException    if the game ran a tick already
     * @throws IOException              if the replay's start does not fit the game
     */
    default @NotNull ReplayPlayer createPlayer(@NotNull Game game, int snapshotInterval) throws IOException {
        this.restoreStart(game);

        return new ReplayPlayer(game, this.createInputs(), this.getEndTick(), snapshotInterval);
    }
}
