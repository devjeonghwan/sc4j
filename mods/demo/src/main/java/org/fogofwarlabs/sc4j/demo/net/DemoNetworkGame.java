package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;

/**
 * Runs one machine's part of a demo network game once its room started: the engine's {@link NetworkGame} of the room (the game of the start's
 * setup, the engine's lockstep transport on the room's network and the network session the room's rules name), with a replay recorder of the
 * confirmed ticks on the game's simulation. Every machine records the same commands at the same ticks, so the replays of one game are equal on
 * every machine.
 * <p>
 * The computer players of the setup run on every machine (the engine computer player system); the person at this machine plays the slot of
 * its member and submits to the session's command sink.
 */
public final class DemoNetworkGame implements Closeable {
    private final @NotNull DemoLobby<?> room;
    private final @NotNull NetworkGame<?> game;
    private final @NotNull NetworkGameStart<?> start;
    private final @NotNull Game created;
    private final @NotNull GameSession session;
    private final @NotNull NetworkSession network;
    private final @NotNull ReplayRecorder recorder;

    /**
     * Creates a {@link DemoNetworkGame} instance before the game's first tick, over a room that started. The game keeps the room answering
     * while it runs, so that the start reaches every member, and closes the room with itself.
     *
     * @param room               the machine's room, whose network game started
     * @param format             the replay format of the recording
     * @param checkpointInterval the ticks between two state hash checkpoints of the recording
     * @throws IllegalStateException if the room's game has not started
     */
    public DemoNetworkGame(@NotNull DemoLobby<?> room, @NotNull EngineReplayFormat format, int checkpointInterval) {
        NetworkGame<?> started = room.getNetworkGame();
        NetworkGameStart<?> startedGame = started.getStart();
        Game startedState = started.getGame();
        GameSession startedSession = started.getSession();
        NetworkSession startedNetwork = started.getNetworkSession();

        if (startedGame == null || startedState == null || startedSession == null || startedNetwork == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started.");
        }

        this.room     = room;
        this.game     = started;
        this.start    = startedGame;
        this.created  = startedState;
        this.session  = startedSession;
        this.network  = startedNetwork;
        this.recorder = format.createRecorder(startedGame.getSetup(), checkpointInterval);

        this.session.getSimulation().setRecorder(this.recorder);
    }

    /**
     * @return the started game of the room
     */
    public @NotNull NetworkGameStart<?> getStart() {
        return this.start;
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.created;
    }

    /**
     * @return the network game session of the game
     */
    public @NotNull GameSession getSession() {
        return this.session;
    }

    /**
     * @return the network session of this machine
     */
    public @NotNull NetworkSession getNetworkSession() {
        return this.network;
    }

    /**
     * @return the player of the person at this machine, or {@code null} for an observer
     */
    public @Nullable Player getLocalPlayer() {
        return this.session.getLocalPlayer();
    }

    /**
     * @return the recorder of the game's replay
     */
    public @NotNull ReplayRecorder getRecorder() {
        return this.recorder;
    }

    /**
     * @return {@code true} if the game is decided, {@code false} otherwise
     */
    public boolean isOver() {
        return DemoGames.isOver(this.created);
    }


    /**
     * Runs the game's next tick once the other machines' turns for it arrived ({@link NetworkGame#runTick()}).
     *
     * @return {@code true} if the tick ran, {@code false} while a turn is missing or after this machine left
     */
    public boolean runTick() {
        return this.game.runTick();
    }

    /**
     * Brings the game up to date without running a new tick ({@link NetworkGame#update()}).
     *
     * @return {@code true} if every tick that ran is final, {@code false} otherwise
     */
    public boolean update() {
        return this.game.update();
    }

    /**
     * Leaves the game: the other machines take this machine's departure once they received its last turns; {@link #poll()} keeps answering
     * until they acknowledged it.
     */
    public void leave() {
        this.game.leave();
    }

    /**
     * Answers the other machines between ticks, for example after leaving.
     *
     * @throws java.io.UncheckedIOException if the network fails
     */
    public void poll() {
        try {
            this.game.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Leaves the game if this machine has not left yet and answers the other machines until the departure is complete
     * ({@link NetworkGame#finish()}).
     */
    public void finishDeparture() {
        this.game.finish();
    }

    /**
     * @return {@code true} if this machine left and every other machine acknowledged it, or the others dropped this machine, {@code false} otherwise
     */
    public boolean isDepartureComplete() {
        return this.game.isDepartureComplete();
    }

    /**
     * Closes the room with the game's network. A socket that cannot be closed is logged and ignored.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.room::close
        );
    }
}
