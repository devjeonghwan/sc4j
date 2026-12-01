package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.net.GameNetwork;
import org.fogofwarlabs.sc4j.engine.net.NetworkClock;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameLobby;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.NetworkTransport;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Runs one machine's part of a network game, headless: the network, the room's lobby ({@link GameLobby}), the start, the game's transport and
 * its session, in the engine's order. Before the start a poll ({@link #poll()}) carries out the network's work and the lobby's; at the start
 * the game creates this machine's game from the start's setup ({@link NetworkGameFactory}), the engine's lockstep transport on the network's
 * game port and the network session the room's rules name, bound to the game ({@link NetworkGameStart#createNetworkSession}), and from then on
 * a tick ({@link #runTick()}) first carries out the network's, the lobby's (so that the start reaches every member) and the transport's work.
 * Leaving ({@link #leave()}) hands this machine's departure to the session; the game keeps answering the others until they acknowledged it,
 * dropped this machine or the departure time passed ({@link #isFinished()}, or {@link #finish()} to wait for it).
 * <p>
 * The client and a mod use it the same way: a scene or a headless task polls it from its loop. The game owns the network and the lobby and
 * closes them. It is not thread-safe.
 *
 * @param <A> the type of the network's addresses
 */
public final class NetworkGame<A> implements Closeable {
    /**
     * The departure reason of a machine that leaves the game.
     */
    public static final int LEAVE_REASON = 1;
    /**
     * The longest time a machine that left answers the other machines until they acknowledged its departure.
     */
    public static final long DEPARTURE_MILLIS = 2000L;

    private static final long POLL_WAIT_NANOS = TimeUnit.MICROSECONDS.toNanos(200L);

    private final @NotNull GameLobby<A> lobby;
    private final @NotNull NetworkClock clock;
    private final @NotNull NetworkGameFactory<A> factory;

    private @Nullable NetworkGameStart<A> start;
    private @Nullable Game game;
    private @Nullable NetworkTransport transport;
    private @Nullable NetworkSession networkSession;
    private @Nullable GameSession session;

    private long leftMillis;
    private boolean left;
    private boolean closed;

    /**
     * Creates a {@link NetworkGame} instance in the room of a lobby.
     *
     * @param lobby   the room's lobby, a host's or a guest's, whose network and lobby the game owns and closes
     * @param clock   the clock of the transport's resends and timeouts and of the departure time
     * @param factory the mod's game factory
     */
    public NetworkGame(@NotNull GameLobby<A> lobby, @NotNull NetworkClock clock, @NotNull NetworkGameFactory<A> factory) {
        this.lobby   = lobby;
        this.clock   = clock;
        this.factory = factory;

        this.start          = null;
        this.game           = null;
        this.transport      = null;
        this.networkSession = null;
        this.session        = null;

        this.leftMillis = 0L;
        this.left       = false;
        this.closed     = false;
    }

    /**
     * @return the room's lobby
     */
    public @NotNull GameLobby<A> getLobby() {
        return this.lobby;
    }

    /**
     * @return the network of the game
     */
    public @NotNull GameNetwork<A> getNetwork() {
        return this.lobby.getNetwork();
    }

    /**
     * @return the started game of the room, or {@code null} before the start
     */
    public @Nullable NetworkGameStart<A> getStart() {
        return this.start;
    }

    /**
     * @return {@code true} once the room started and this machine created its game, {@code false} before
     */
    public boolean isStarted() {
        return this.session != null;
    }

    /**
     * @return this machine's game, or {@code null} before the start
     */
    public @Nullable Game getGame() {
        return this.game;
    }

    /**
     * @return the network game session, or {@code null} before the start
     */
    public @Nullable GameSession getSession() {
        return this.session;
    }

    /**
     * @return this machine's network session, or {@code null} before the start
     */
    public @Nullable NetworkSession getNetworkSession() {
        return this.networkSession;
    }

    /**
     * @return the game's transport, or {@code null} before the start
     */
    public @Nullable NetworkTransport getTransport() {
        return this.transport;
    }

    /**
     * @return the player of the person at this machine, or {@code null} for an observer and before the start
     */
    public @Nullable Player getLocalPlayer() {
        GameSession current = this.session;

        return current == null ? null : current.getLocalPlayer();
    }

    /**
     * @return {@code true} if this machine left the game, {@code false} otherwise
     */
    public boolean isLeft() {
        return this.left;
    }


    /**
     * Carries out the network's, the lobby's and the transport's work; at the room's start creates the game, its transport and its session.
     *
     * @throws IOException           if the network or the lobby fails
     * @throws IllegalStateException if the game is closed
     */
    public void poll() throws IOException {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The network game is closed.");
        }

        NetworkTransport current = this.transport;

        this.lobby.getNetwork().poll();
        this.lobby.poll();

        NetworkGameStart<A> started = this.lobby.getStart();

        if (started != null && this.start == null) {
            this.createGame(started);
        }

        if (current != null) {
            current.poll();
        }
    }

    /**
     * Starts the game at the host ({@link LobbyHost#start}) and creates this machine's game, its transport and its session.
     *
     * @param seed the seed of the game's random generator
     * @return the started game
     * @throws IOException              if a message cannot be written
     * @throws IllegalStateException    if this machine joined the room, the game started, or the room is not ready to start
     * @throws IllegalArgumentException if the rules' setup is not of the room's map
     */
    public @NotNull NetworkGameStart<A> start(long seed) throws IOException {
        if (!(this.lobby instanceof LobbyHost<A> host)) {
            throw Exceptions.newIllegalStateException("Only the host starts the game.");
        }

        NetworkGameStart<A> started = host.start(seed);

        this.createGame(started);

        return started;
    }

    /**
     * Creates this machine's game of a start: the game of its setup, the transport on the network's game port and the session the start's rules
     * name.
     */
    private void createGame(@NotNull NetworkGameStart<A> started) {
        GameNetwork<A> network = this.lobby.getNetwork();
        Game created = this.factory.createGame(started.getSetup());
        NetworkTransport createdTransport = started.createTransport(this.factory.createGameLink(network.openPort(GameNetwork.GAME_PORT), started),
                                                                    network.getReachability(), this.clock, this.factory.getTimeouts());
        NetworkSession createdSession = started.createNetworkSession(created, createdTransport, this.factory.getCommands(), null, null);

        this.start          = started;
        this.game           = created;
        this.transport      = createdTransport;
        this.networkSession = createdSession;
        this.session        = SessionFactory.createNetwork(createdSession, started.findLocalPlayer(created));
    }

    /**
     * Runs the game's next tick once the other machines' turns for it arrived: first carries out the network's, the lobby's and the transport's
     * work.
     *
     * @return {@code true} if the tick ran, {@code false} before the start, while a turn is missing or after this machine left
     * @throws java.io.UncheckedIOException if the network fails
     */
    public boolean runTick() {
        GameSession current = this.session;

        if (current == null || this.left) {
            return false;
        }

        this.pollUnchecked();

        return current.runTick();
    }

    /**
     * Brings the game up to date without running a new tick ({@link NetworkSession#update}): first carries out the network's work.
     *
     * @return {@code true} if every tick that ran is final ({@link NetworkSession#isSettled()}), {@code false} otherwise or before the start
     * @throws java.io.UncheckedIOException if the network fails
     */
    public boolean update() {
        NetworkSession current = this.networkSession;

        if (current == null || this.left) {
            return false;
        }

        this.pollUnchecked();

        return current.update() && current.isSettled();
    }

    /**
     * Leaves the game: the other machines take this machine's departure once they received its last turns; the polls keep answering them
     * until they acknowledged it ({@link #isFinished()}). Leaving again or before the start does nothing.
     */
    public void leave() {
        NetworkSession current = this.networkSession;

        if (current != null && !this.left) {
            this.left       = true;
            this.leftMillis = this.clock.getMillis();
            current.leave(LEAVE_REASON);
        }
    }

    /**
     * @return {@code true} if this machine left and every other machine acknowledged it, or the others dropped this machine, {@code false}
     *         otherwise
     */
    public boolean isDepartureComplete() {
        NetworkTransport current = this.transport;
        PeerDeparture departure = current == null ? null : current.getLocalDeparture();

        return current != null && this.left && (current.isDepartureComplete() || departure != null && departure.getKind() == DepartureKind.DROPPED);
    }

    /**
     * @return {@code true} if this machine left and its departure is complete or the departure time ({@value #DEPARTURE_MILLIS} ms on the
     *         game's clock) passed, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.left && (this.isDepartureComplete() || this.clock.getMillis() - this.leftMillis >= DEPARTURE_MILLIS);
    }

    /**
     * Leaves the game if this machine has not left yet, then answers the other machines until the departure is complete or
     * {@value #DEPARTURE_MILLIS} ms passed: the others so receive every turn this machine ran, and take its departure instead of dropping it.
     * Blocks the calling thread for that time at most.
     */
    public void finish() {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(DEPARTURE_MILLIS);

        this.leave();

        while (this.left && !this.isDepartureComplete() && System.nanoTime() < deadline) {
            this.pollUnchecked();
            LockSupport.parkNanos(POLL_WAIT_NANOS);
        }
    }

    private void pollUnchecked() {
        try {
            this.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Closes the game: the lobby (a guest leaves the room before the start) and the network with its ports. A port that cannot be closed is
     * logged and ignored; calling it again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        IgnoreException.execute(
                this.lobby::close,
                this.lobby.getNetwork()::close
        );
    }
}
