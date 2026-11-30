package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.net.DatagramLink;
import org.fogofwarlabs.sc4j.engine.net.GameNetwork;
import org.fogofwarlabs.sc4j.engine.net.NetworkClock;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.*;
import org.fogofwarlabs.sc4j.engine.net.discovery.LanRoom;
import org.fogofwarlabs.sc4j.engine.net.discovery.LanRoomDiscovery;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyState;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkLobby;
import org.fogofwarlabs.sc4j.engine.net.transport.DatagramLockstepTransport;
import org.fogofwarlabs.sc4j.engine.net.udp.LanNetwork;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Holds one machine's room of a demo network game before the start: the engine {@link NetworkLobby} (the demo's maps as its
 * {@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps}, the two player slots) on the room's {@link GameNetwork}. On this computer that is
 * the machine's {@link LanNetwork} on the loopback address, one socket for the lobby, the game and, for the host, the room discovery that
 * answers the joiners' room queries; over Beacon.Link it is the {@link LinkNetwork} of the machine's Beacon.Link session, whose published room
 * is the lobby. The host starts the game with a setup of the room's map and the members' factions ({@link DemoGames#createNetworkSetup}) at
 * the room's turn rate ({@link DemoNetworkSettings#createSchedule}); every machine then creates its {@link DemoNetworkGame} from the start.
 * Over Beacon.Link the host chooses the room's name, its turn rate and a password, which makes the room private; the room's advertisement
 * carries the turn rate as its mod data (one byte), so a joiner knows it before the start.
 * <p>
 * The lobby is polled on the thread that drives it and never blocks.
 *
 * @param <A> the type of the network's addresses
 */
public final class DemoLobby<A> implements Closeable {
    /**
     * The length of a room advertisement's mod data: the room's turn rate.
     */
    private static final int MOD_DATA_LENGTH = 1;
    private static final int UNSIGNED_BYTE = 0xFF;

    /**
     * Creates the default name of a host's room.
     *
     * @param name the host's name without tag
     * @return the room name, for example {@code Morgan's game}
     */
    public static @NotNull String createRoomName(@NotNull String name) {
        return name + "'s game";
    }

    /**
     * Hosts a room on the loopback address: opens the network at the settings' host port, the lobby and the room discovery.
     *
     * @param settings the network settings
     * @param identity the host's mod identity
     * @param codec    the codec of the game setup
     * @param maps     the demo's maps
     * @param name     the host's name in the room, with its tag
     * @param roomName the room's name
     * @param map      the room's map, one of the demo's maps
     * @param clock    the clock of the lobby and the discovery
     * @return the created {@link DemoLobby} instance
     * @throws IOException if the network cannot be bound, for example because its fixed port is taken
     */
    public static @NotNull DemoLobby<InetSocketAddress> host(@NotNull DemoNetworkSettings settings, @NotNull ModIdentity identity,
                                                             @NotNull GameSetupCodec codec, @NotNull DemoMaps maps, @NotNull String name,
                                                             @NotNull String roomName, @NotNull MapReference map,
                                                             @NotNull NetworkClock clock) throws IOException {
        LanNetwork network = LanNetwork.open(settings.getHostAddress());

        try {
            LanRoomDiscovery discovery = new LanRoomDiscovery(network.openPort(GameNetwork.DISCOVERY_PORT), clock, identity);
            NetworkLobby<InetSocketAddress> lobby = NetworkLobby.host(network, clock, name, identity, codec, maps, map,
                                                                      new int[]{DemoGames.FIRST_SLOT, DemoGames.SECOND_SLOT},
                                                                      DemoNetworkSettings.ROOM_CAPACITY);

            return new DemoLobby<>(lobby, network, identity, name, roomName, DemoNetworkSettings.ROOM_CAPACITY, DemoNetworkSettings.DEFAULT_TURN_RATE,
                                   discovery, null);
        } catch (RuntimeException exception) {
            network.close();

            throw exception;
        }
    }

    /**
     * Hosts a room over Beacon.Link: publishes the room at the session's nodes, private with a password, and opens the lobby on the session's
     * network. The room takes the session; closing the room closes it.
     *
     * @param session  the Beacon.Link session, registered at its nodes or registering
     * @param identity the host's mod identity
     * @param codec    the codec of the game setup
     * @param maps     the demo's maps
     * @param name     the host's name in the room, with its tag
     * @param roomName the room's name
     * @param map      the room's map, one of the demo's maps
     * @param capacity the members the room takes: the two players, and observers above them
     * @param turnRate the room's turn rate, one of {@link DemoNetworkSettings#TURN_RATES}
     * @param password the password a joiner must give, empty for a public room
     * @param clock    the clock of the lobby messages' resends
     * @return the created {@link DemoLobby} instance
     * @throws IllegalArgumentException if a name is longer than a room advertisement allows, the capacity is out of range or the turn rate is not one of the demo's
     */
    public static @NotNull DemoLobby<LinkParticipant> host(@NotNull BeaconLinkSession session, @NotNull ModIdentity identity,
                                                           @NotNull GameSetupCodec codec, @NotNull DemoMaps maps, @NotNull String name,
                                                           @NotNull String roomName, @NotNull MapReference map, int capacity, int turnRate,
                                                           @NotNull String password, @NotNull NetworkClock clock) {
        if (!DemoNetworkSettings.TURN_RATES.contains(turnRate)) {
            throw Exceptions.newIllegalArgumentException("Invalid turn rate {0}; the rates are {1}.", turnRate, DemoNetworkSettings.TURN_RATES);
        }

        HostedRoom room = session.publishRoom(new RoomSettings(roomName, map.getName(), 1, capacity, new byte[]{(byte) turnRate}), password);
        LinkNetwork network = new LinkNetwork(session);

        try {
            NetworkLobby<LinkParticipant> lobby = NetworkLobby.host(room, network, clock, name, identity, codec, maps, map,
                                                                    new int[]{DemoGames.FIRST_SLOT, DemoGames.SECOND_SLOT}, capacity);

            return new DemoLobby<>(lobby, network, identity, name, roomName, capacity, turnRate, null, room);
        } catch (RuntimeException exception) {
            room.withdraw();

            throw exception;
        }
    }

    /**
     * Joins a room on the loopback address: opens the network at any free port and joins the host's lobby there.
     *
     * @param settings    the network settings
     * @param identity    this machine's mod identity
     * @param codec       the codec of the game setup
     * @param maps        the demo's maps, which keep a map the host sends
     * @param name        this member's name
     * @param hostAddress the address of the host's network
     * @param clock       the clock of the lobby messages' resends and timeouts
     * @return the created {@link DemoLobby} instance
     * @throws IOException if the network cannot be bound
     */
    public static @NotNull DemoLobby<InetSocketAddress> join(@NotNull DemoNetworkSettings settings, @NotNull ModIdentity identity,
                                                             @NotNull GameSetupCodec codec, @NotNull DemoMaps maps, @NotNull String name,
                                                             @NotNull InetSocketAddress hostAddress, @NotNull NetworkClock clock) throws IOException {
        LanNetwork network = LanNetwork.open(settings.getJoinAddress());

        try {
            NetworkLobby<InetSocketAddress> lobby = NetworkLobby.join(network, hostAddress, clock, name, identity, codec, maps);

            return new DemoLobby<>(lobby, network, identity, name, "", DemoNetworkSettings.ROOM_CAPACITY, DemoNetworkSettings.DEFAULT_TURN_RATE,
                                   null, null);
        } catch (RuntimeException exception) {
            network.close();

            throw exception;
        }
    }

    /**
     * Joins a room over Beacon.Link: asks the room's host to let this machine join, with the password of a private room, and opens the lobby
     * on the session's network; the room's turn rate comes from its advertisement. The room takes the session; closing the room closes it. A
     * wrong password ends the lobby refused ({@link org.fogofwarlabs.sc4j.engine.net.lobby.JoinRefusal#WRONG_PASSWORD}).
     *
     * @param session  the Beacon.Link session that found the room
     * @param room     the room, found by a search of the session
     * @param identity this machine's mod identity
     * @param codec    the codec of the game setup
     * @param maps     the demo's maps, which keep a map the host sends
     * @param name     this member's name, with its tag
     * @param password the password of a private room, ignored for a public room
     * @param clock    the clock of the lobby messages' resends
     * @return the created {@link DemoLobby} instance
     * @throws IllegalArgumentException if the room is the session's own
     * @throws IllegalStateException    if the session has a channel to the host already
     */
    public static @NotNull DemoLobby<LinkParticipant> join(@NotNull BeaconLinkSession session, @NotNull FoundRoom room,
                                                           @NotNull ModIdentity identity, @NotNull GameSetupCodec codec, @NotNull DemoMaps maps,
                                                           @NotNull String name, @NotNull String password, @NotNull NetworkClock clock) {
        LinkNetwork network = new LinkNetwork(session);
        NetworkLobby<LinkParticipant> lobby = NetworkLobby.join(session.joinRoom(room, password), network, clock, name, identity, codec, maps);
        RoomSettings settings = room.getSettings();

        return new DemoLobby<>(lobby, network, identity, name, settings.getRoomName(), settings.getCapacity(), readTurnRate(settings), null, null);
    }

    /**
     * Reads the turn rate of a room from its advertisement's mod data.
     *
     * @param settings the room's settings
     * @return the room's turn rate, or {@link DemoNetworkSettings#DEFAULT_TURN_RATE} if its mod data names none of the demo's
     */
    public static int readTurnRate(@NotNull RoomSettings settings) {
        byte[] data = settings.getModData();
        int turnRate = data.length == MOD_DATA_LENGTH ? data[0] & UNSIGNED_BYTE : 0;

        return DemoNetworkSettings.TURN_RATES.contains(turnRate) ? turnRate : DemoNetworkSettings.DEFAULT_TURN_RATE;
    }

    /**
     * Parses the address of a host's network, as a person types it or the runtime's {@code --join} passes it.
     *
     * @param text the address, {@code host:port}, or a port alone for the loopback address
     * @return the address
     * @throws IllegalArgumentException if the text names no port
     */
    public static @NotNull InetSocketAddress parseAddress(@NotNull String text) {
        String trimmed = text.trim();
        int separator = trimmed.lastIndexOf(':');
        String host = separator < 0 ? DemoNetworkSettings.LOOPBACK : trimmed.substring(0, separator);

        try {
            return new InetSocketAddress(host.isEmpty() ? DemoNetworkSettings.LOOPBACK : host, Integer.parseInt(trimmed.substring(separator + 1)));
        } catch (NumberFormatException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "The address {0} names no port.", text);
        }
    }


    private final @NotNull NetworkLobby<A> lobby;
    private final @NotNull GameNetwork<A> network;
    private final @NotNull ModIdentity identity;
    private final @NotNull String name;
    private final @NotNull String roomName;
    private final int capacity;
    private final int turnRate;

    private final @Nullable LanRoomDiscovery discovery;
    private final @Nullable HostedRoom room;
    private int publishedMembers;
    private boolean transportCreated;
    private @Nullable SessionRules sessionRules;

    private boolean closed;

    private DemoLobby(@NotNull NetworkLobby<A> lobby, @NotNull GameNetwork<A> network, @NotNull ModIdentity identity, @NotNull String name,
                      @NotNull String roomName, int capacity, int turnRate, @Nullable LanRoomDiscovery discovery, @Nullable HostedRoom room) {
        this.lobby    = lobby;
        this.network  = network;
        this.identity = identity;
        this.name     = name;
        this.roomName = roomName;
        this.capacity = capacity;
        this.turnRate = turnRate;

        this.discovery        = discovery;
        this.room             = room;
        this.publishedMembers = 1;
        this.transportCreated = false;
        this.sessionRules     = null;

        this.closed = false;
    }

    /**
     * @return the session rules the host starts the game with, or {@code null} for the turn-based rules of the room's turn rate
     */
    public @Nullable SessionRules getSessionRules() {
        return this.sessionRules;
    }

    /**
     * Sets the session rules the host starts the game with, for example tick-stamped rules; a joiner takes the host's rules with the start.
     *
     * @param sessionRules the rules, or {@code null} for the turn-based rules of the room's turn rate
     */
    public void setSessionRules(@Nullable SessionRules sessionRules) {
        this.sessionRules = sessionRules;
    }

    /**
     * @return the engine lobby of the room
     */
    public @NotNull NetworkLobby<A> getLobby() {
        return this.lobby;
    }

    /**
     * @return the room's network
     */
    public @NotNull GameNetwork<A> getNetwork() {
        return this.network;
    }

    /**
     * @return the room's turn rate in turns per second
     */
    public int getTurnRate() {
        return this.turnRate;
    }

    /**
     * @return {@code true} if the room runs over Beacon.Link, {@code false} if it runs on this computer
     */
    public boolean isOverBeaconLink() {
        return this.network instanceof LinkNetwork;
    }


    /**
     * Handles the network and the lobby's messages: the host keeps the published room's player count up to date and withdraws it at the
     * start over Beacon.Link, and answers the room queries with the room as it is now on this computer.
     *
     * @throws IOException if the network fails
     */
    public void poll() throws IOException {
        this.network.poll();
        this.lobby.poll();

        LanRoomDiscovery hostDiscovery = this.discovery;
        HostedRoom hostedRoom = this.room;
        int members = this.lobby.getMembers().size();

        if (hostDiscovery != null) {
            hostDiscovery.setRoom(new LanRoom(this.roomName, this.name, members, DemoNetworkSettings.ROOM_CAPACITY,
                                              this.lobby.getLobbyState() == LobbyState.OPEN, this.identity));
            hostDiscovery.poll();
        }

        if (hostedRoom != null && this.lobby.getLobbyState() != LobbyState.OPEN) {
            hostedRoom.withdraw();
        } else if (hostedRoom != null && members != this.publishedMembers && members <= this.capacity) {
            RoomSettings published = hostedRoom.getSettings();

            hostedRoom.update(new RoomSettings(published.getRoomName(), published.getMapName(), members, published.getCapacity(),
                                               published.getModData()));
            this.publishedMembers = members;
        }
    }

    /**
     * Carries out the network's own work between the game's ticks and keeps the lobby answering, so that the start reaches every member: polls
     * the Beacon.Link session (its channels carry the game; a local network has no work of its own) and the lobby.
     *
     * @throws java.io.UncheckedIOException if the network fails
     */
    public void pollNetwork() {
        try {
            this.network.poll();
            this.lobby.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Starts the game at the host: a setup of the room's map with the members' slots and factions, at the room's turn rate.
     *
     * @param games the demo's games, which make the setup
     * @param kind  the controller kind of the members' slots
     * @param seed  the seed of the game
     * @return the started game
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine joined, the room has no map, a member is not ready or misses the map
     */
    public @NotNull NetworkGameStart<A> start(@NotNull DemoGames games, @NotNull ControllerKind kind, long seed) throws IOException {
        MapReference map = this.lobby.getMap();

        if (map == null) {
            throw Exceptions.newIllegalStateException("The room has no map.");
        }

        SessionRules rules = this.sessionRules;

        if (rules == null) {
            rules = SessionRules.turnBased(DemoNetworkSettings.createSchedule(this.turnRate));
        }

        return this.lobby.start(games.createNetworkSetup(map, this.lobby.getMembers(), kind, seed), rules);
    }

    /**
     * Creates the started game's transport on the network's game port, with the latency, jitter and loss of the settings' game link. The
     * network closes the port.
     *
     * @param start    the started game of the room
     * @param clock    the clock of the transport's resends and timeouts
     * @param settings the network settings with the transport's timing and the game link
     * @return the created transport
     * @throws IllegalStateException if the room created a transport already or is closed
     */
    public @NotNull DatagramLockstepTransport<A> createTransport(@NotNull NetworkGameStart<A> start, @NotNull NetworkClock clock,
                                                                 @NotNull DemoNetworkSettings settings) {
        if (this.transportCreated || this.closed) {
            throw Exceptions.newIllegalStateException("The room created its game's transport already or is closed.");
        }

        this.transportCreated = true;

        DatagramLink<A> link = settings.createGameLink(this.network.openPort(GameNetwork.GAME_PORT), clock,
                                                       start.getSessionId() + start.getLocalPeer().getNumber());

        return start.createTransport(link, this.network.getReachability(), clock, settings.getTimeouts());
    }

    /**
     * Closes the room: the lobby (a joiner leaves the room) and the network with its ports, over Beacon.Link the session (which withdraws a
     * published room). A socket that cannot be closed is logged and ignored; closing a closed room does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        IgnoreException.execute(
                this.lobby::close,
                this.network::close
        );
    }
}
