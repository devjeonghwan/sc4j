package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.engine.net.game.StartBarrier;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameLobby;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyGuest;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.rollback.SnapshotIntervalSetting;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.DelayedDatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.BooleanSupplier;

/**
 * Holds one machine's room of a network game: the engine's {@link NetworkGame} over the room's lobby, a {@link LobbyHost} or a
 * {@link LobbyGuest} on any {@link GameNetwork}, such as a local network or a Beacon.Link session's network. The network game's links, transport
 * timing and snapshot interval come from the {@link NetworkGameSettings}; with a replay format, the machine records the confirmed ticks of the
 * started game ({@link #getRecording()}), the same on every machine.
 * <p>
 * The first tick waits until every machine reported it is ready ({@link #reportReady()}, the stage {@value #READY_STAGE} of the game's
 * {@link StartBarrier}). A machine that leaves does not hold it, and a machine that has not reported within the transport's drop time of a
 * disconnected participant after this machine did is removed from the game's messages ({@link PeerMessages#removePeer}). The game's chat runs
 * over the game's messages ({@link #createChat()}).
 * <p>
 * The room is polled on the thread that drives it and never blocks. It owns the lobby and its network and closes them.
 *
 * @param <A> the type of the network's addresses
 */
public final class RoomSession<A> implements Closeable {
    /**
     * The ticks between two state hash checkpoints of the started game's recording.
     */
    public static final int CHECKPOINT_INTERVAL = 100;
    /**
     * The stage of the game's start barrier every machine reports once it is ready to play.
     */
    public static final @NotNull String READY_STAGE = "ready";

    /**
     * Gives the network game the links with the settings' link conditions, the settings' transport timing and snapshot interval, and the
     * recording of the game in the replay format.
     *
     * @param <A> the type of the network's addresses
     */
    private static final class SettingsFactory<A> implements NetworkGameFactory<A> {
        private final @NotNull NetworkGameSettings settings;
        private final @NotNull NetworkClock clock;
        private final @Nullable GameFileFormat<?> format;

        private @Nullable GameRecording recording;

        private SettingsFactory(@NotNull NetworkGameSettings settings, @NotNull NetworkClock clock, @Nullable GameFileFormat<?> format) {
            this.settings = settings;
            this.clock    = clock;
            this.format   = format;

            this.recording = null;
        }

        /**
         * Creates the link of the game's transport over the network's game port.
         * <p>
         * Creates the game link with the latency, jitter and loss of the settings, if they add any.
         *
         * @param port  the network's game port
         * @param start the started game
         * @return the link
         */
        @Override
        public @NotNull DatagramLink<A> createGameLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
            return this.createLink(port, start.getSessionId() + start.getLocalPeer().getNumber());
        }

        /**
         * Creates the link of the game's messages ({@link PeerMessages}) over the network's message port.
         * <p>
         * Creates the message link with the latency, jitter and loss of the settings, if they add any.
         *
         * @param port  the network's message port
         * @param start the started game
         * @return the link
         */
        @Override
        public @NotNull DatagramLink<A> createMessageLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
            return this.createLink(port, start.getSessionId() + start.getLocalPeer().getNumber() + GameNetwork.MESSAGE_PORT);
        }

        /**
         * @return the resend time and the waiting times of the game's transport: the settings' transport timing
         */
        @Override
        public @NotNull TransportTimeouts getTimeouts() {
            return this.settings.getTimeouts();
        }

        /**
         * Returns how a tick-stamped session's timeline on this machine takes the ticks between two snapshots
         * ({@link RollbackSession#setSnapshotIntervalSetting}); each machine chooses its own, and a turn-based session takes none.
         * <p>
         * Returns the snapshot interval setting of the settings.
         *
         * @return the setting
         */
        @Override
        public @NotNull SnapshotIntervalSetting getSnapshotIntervalSetting() {
            return this.settings.getSnapshotIntervalSetting();
        }

        /**
         * Creates the recorder of this machine's game, which hears every tick and command from the first tick on, for example a replay recorder
         * ({@link GameFileFormat#createRecording}). The start holds the members of the room in peer number order with their names and players,
         * and the session's rules ({@link NetworkGameStart#createRecordingStart}).
         * <p>
         * Creates the recording of the game in the replay format, which records the confirmed ticks.
         *
         * @param start the start of this machine's game, created from the start's setup, before its first tick
         * @return the created recording, or {@code null} without a replay format or if the format records no games
         */
        @Override
        public @Nullable GameRecording createRecorder(@NotNull RecordingStart start) {
            GameRecording created = this.format == null ? null : this.format.createRecording(start, CHECKPOINT_INTERVAL);

            this.recording = created;

            return created;
        }

        /**
         * Wraps a link with the latency, jitter and loss of the settings, if they add any.
         */
        private @NotNull DatagramLink<A> createLink(@NotNull DatagramLink<A> port, long seed) {
            LinkConditions conditions = this.settings.getLinkConditions();

            if (!conditions.isDelayed() && conditions.getLossPercent() == 0) {
                return port;
            }

            return new DelayedDatagramLink<>(port, this.clock, seed, conditions);
        }
    }


    private final @NotNull GameLobby<A> lobby;
    private final @NotNull SettingsFactory<A> factory;
    private final @NotNull NetworkGame<A> game;

    private boolean closed;

    /**
     * Creates a {@link RoomSession} instance over a room's lobby. A {@link RoomSessionFactory} opens the lobby and creates the room.
     *
     * @param work     the parent of the game session's work scope, such as the client's scope
     * @param lobby    the room's lobby of a host or a guest, whose network and lobby the room owns and closes
     * @param clock    the clock of the transport's resends and timeouts, the link conditions and the ready stage
     * @param games    the source of the game of the start's setup and its command types, such as the mod's games
     * @param settings the settings of the game's links, transport timing and snapshot interval
     * @param format   the replay format of the started game's recording, or {@code null} to record none
     */
    public RoomSession(@NotNull WorkScope work, @NotNull GameLobby<A> lobby, @NotNull NetworkClock clock, @NotNull GameSource games,
                       @NotNull NetworkGameSettings settings, @Nullable GameFileFormat<?> format) {
        this.lobby   = lobby;
        this.factory = new SettingsFactory<>(settings, clock, format);
        this.game    = new NetworkGame<>(work, lobby, clock, games, this.factory);

        this.closed = false;
    }

    /**
     * @return the room's lobby
     */
    public @NotNull GameLobby<A> getLobby() {
        return this.lobby;
    }

    /**
     * @return the room's network game
     */
    public @NotNull NetworkGame<A> getNetworkGame() {
        return this.game;
    }

    /**
     * @return the room's network
     */
    public @NotNull GameNetwork<A> getNetwork() {
        return this.lobby.getNetwork();
    }

    /**
     * @return the settings of the game's links, transport timing and snapshot interval
     */
    public @NotNull NetworkGameSettings getSettings() {
        return this.factory.settings;
    }

    /**
     * @return the recording of the started game, or {@code null} before the start or without a replay format that records games
     */
    public @Nullable GameRecording getRecording() {
        return this.factory.recording;
    }

    /**
     * @return {@code true} if this machine hosts the room and its game can start ({@link LobbyHost#isReadyToStart()}), {@code false} otherwise
     */
    public boolean isReadyToStart() {
        return this.lobby instanceof LobbyHost<A> host && host.isReadyToStart();
    }

    /**
     * @return {@code true} once every machine that did not leave the started game reported it is ready, this machine included, {@code false}
     *         otherwise
     */
    public boolean isEveryoneReady() {
        StartBarrier barrier = this.game.getStartBarrier();

        return barrier != null && barrier.isPassed(READY_STAGE);
    }


    /**
     * Handles the network, the lobby and, after the start, the game's transport and messages.
     *
     * @throws IOException if the network fails
     */
    public void poll() throws IOException {
        this.game.poll();
    }

    /**
     * Starts the game at the host: the setup the room's rules create, under the room's session rules.
     *
     * @param seed the seed of the game's random generator
     * @return the started game
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine joined, or the room is not ready to start
     */
    public @NotNull NetworkGameStart<A> start(long seed) throws IOException {
        return this.game.start(seed);
    }

    /**
     * Reports to every machine of the started game that this machine is ready to play. Reporting again does nothing.
     *
     * @throws IllegalStateException if the game has not started or this machine left it
     */
    public void reportReady() {
        StartBarrier barrier = this.game.getStartBarrier();

        if (barrier == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started.");
        }

        barrier.report(READY_STAGE);
    }

    /**
     * Creates the chat of the started game over its messages.
     *
     * @return the created {@link GameChat} instance
     * @throws IllegalStateException if the game has not started
     */
    public @NotNull GameChat createChat() {
        PeerMessages<A> messages = this.game.getMessages();
        NetworkGameStart<A> start = this.game.getStart();

        if (messages == null || start == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started.");
        }

        return new GameChat(messages, start.getRoom());
    }

    /**
     * Runs the game's next tick once every machine is ready ({@link #isEveryoneReady()}) and the other machines' turns for it arrived
     * ({@link NetworkGame#runTick()}). Before every machine is ready it only carries out the network's work and removes the machines that have
     * not reported they are ready the transport's drop time of a disconnected participant after this machine did.
     *
     * @return {@code true} if the tick ran, {@code false} otherwise
     * @throws UncheckedIOException if the network fails
     */
    public boolean runTick() {
        if (this.awaitReady()) {
            return false;
        }

        return this.game.runTick();
    }

    /**
     * Runs the new ticks due after an elapsed time through the game's pacer ({@link NetworkGame#runDueTicks(long, BooleanSupplier)}) once every
     * machine is ready, until the game is over. Before every machine is ready it only carries out the network's work and removes the machines
     * that have not reported they are ready the transport's drop time of a disconnected participant after this machine did.
     *
     * @param elapsedMilliseconds the time since the last call in milliseconds, a negative time counts as none
     * @return the new ticks that ran
     * @throws UncheckedIOException if the network fails
     */
    public int runDueTicks(long elapsedMilliseconds) {
        if (this.awaitReady()) {
            return 0;
        }

        return this.game.runDueTicks(elapsedMilliseconds, this::runUndecidedTick);
    }

    /**
     * Brings the started game up to date once it is over ({@link NetworkGame#update()}) and tells whether its outcome is final. The game is
     * decided only if it is still over once every tick that ran is final, since a rollback can take the outcome back.
     *
     * @return {@code true} if the game is over and every tick that ran is final, {@code false} otherwise, also before the game is created
     * @throws UncheckedIOException if the network fails
     */
    public boolean isDecided() {
        Game current = this.game.getGame();

        return current != null && current.getOutcome().isGameOver() && this.game.update() && current.getOutcome().isGameOver();
    }

    private boolean runUndecidedTick() {
        Game current = this.game.getGame();

        return current != null && !current.getOutcome().isGameOver() && this.game.runTick();
    }

    /**
     * Carries out the network's work and removes the machines that hold the ready stage too long, while not every machine is ready.
     *
     * @return {@code true} while not every machine is ready, {@code false} once every machine is ready
     */
    private boolean awaitReady() {
        if (this.isEveryoneReady()) {
            return false;
        }

        try {
            this.game.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.removeUnreadyPeers();

        return true;
    }

    private void removeUnreadyPeers() {
        StartBarrier barrier = this.game.getStartBarrier();
        PeerMessages<A> messages = this.game.getMessages();

        if (barrier == null || messages == null || messages.isLeft() ||
            barrier.getWaitingMillis(READY_STAGE) < this.factory.getTimeouts().getWaitingTimes().getDropMillis(ConnectionState.DISCONNECTED)) {
            return;
        }

        for (LockstepPeer peer : barrier.getAwaitedPeers(READY_STAGE)) {
            if (peer != messages.getLocalPeer()) {
                messages.removePeer(peer);
            }
        }
    }

    /**
     * Closes the room: the network game with the lobby (a guest leaves the room) and the network with its ports. A socket that cannot be closed is
     * logged and ignored; closing a closed room does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        IgnoreException.execute(
                this.game::close
        );
    }
}
