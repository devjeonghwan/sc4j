package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.content.faction.Faction;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.*;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.HostedRoom;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkParticipant;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.ParticipantChannel;
import org.fogofwarlabs.sc4j.engine.net.reliable.ReliablePort;
import org.fogofwarlabs.sc4j.engine.net.reliable.ReliableStream;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.security.SecureRandom;
import java.util.*;

/**
 * Runs the engine's network lobby of one game room on a {@link GameNetwork}: the host accepts joiners, checks each joiner's lobby protocol and
 * {@link SessionIdentity} and refuses it with its {@link JoinRefusal} reason, gives every member a participant number and a player slot
 * (members may ask for another), and starts the game by sending every member the session id, the session rules, the participants' network
 * addresses and the {@link GameSetup} with its seed ({@link NetworkGameStart}). Each machine then creates its game from the setup and its
 * transport and session from the start.
 * <p>
 * One lobby routine runs on every network. The messages go reliably ({@link ReliableStream}) over the network's lobby port
 * ({@link GameNetwork#LOBBY_PORT}), and a member's network address is the address its lobby messages come from. On a local network the host
 * accepts a joiner whose first message arrives; over Beacon.Link the room the host publishes ({@link HostedRoom}) is the lobby, and a joiner
 * joins it through the nodes (the host's channel checks the engine version and the session identity first). The host tells every member the
 * addresses of the others and each member connects them ({@link PeerReachability#connect}), so the members can reach each other (a full mesh)
 * before the start; a member reports the members it reaches, and the host starts only a room whose every pair of members reach each other. A
 * member that cannot reach an earlier member leaves the room ({@link #getFailure()}). After the start the game owns the connections to the
 * peers: the lobby keeps answering while it is polled (so the start reaches every member) and disconnects no peer any more.
 * <p>
 * The room has a map ({@link #getMap()}), named by its {@link MapReference}: every joiner checks whether it has the map of that name and
 * digest ({@link LobbyMaps}) and tells the host; the host sends the map's contents to a joiner that misses it, and the joiner keeps them once
 * their digest matches. Every member chooses the faction of its slot and says when it is ready; a change of its slot or faction clears its ready
 * flag, a change of the room's map clears every member's. The host starts only a room whose members all have the map and are ready
 * ({@link #isReadyToStart()}), with a setup of the room's map and the members' factions.
 * <p>
 * Wire format: every message is framed on the stream ({@link org.fogofwarlabs.sc4j.engine.net.reliable.MessageFraming}), big-endian, starting
 * with the message type (one byte); maps and factions are in the wire forms of the {@link GameSetupCodec} ({@link GameSetupCodec#writeMap},
 * {@link GameSetupCodec#writeFaction}), addresses in the network's ({@link AddressCodec}):
 * <ul>
 *     <li>greeting (1, joiner): the lobby protocol version (two bytes), the joiner's {@link SessionIdentity} in its wire form and its name
 *     (modified UTF-8);</li>
 *     <li>welcome (2, host): the joiner's peer number (two bytes);</li>
 *     <li>refusal (3, host): the {@link JoinRefusal} code (one byte) and the host's {@link SessionIdentity} in its wire form; the host closes
 *     the connection;</li>
 *     <li>members (4, host): the member count (one byte), then per member its peer number (two bytes), its name (modified UTF-8), its slot
 *     index (two bytes, {@link #OBSERVER_SLOT} for an observer), its faction, its ready flag (one byte) and its {@link LobbyMapState} code
 *     (one byte, {@link LobbyMapState#getCode()});</li>
 *     <li>slot request (5, joiner): the requested slot index (two bytes);</li>
 *     <li>start (6, host): the session id (four bytes), the session rules, the participant count (one byte) and per participant its peer number
 *     (two bytes) and its address, then the setup's length (four bytes) and the setup in the wire form of the {@link GameSetupCodec};</li>
 *     <li>room (7, host): the room's map;</li>
 *     <li>map state (8, joiner): the map it answers for and whether it has it (one byte);</li>
 *     <li>map contents (9, host): the map, the contents' length (four bytes) and the contents;</li>
 *     <li>faction request (10, joiner): the faction;</li>
 *     <li>ready (11, joiner): the ready flag (one byte);</li>
 *     <li>participants (12, host): the member count (one byte), then per member its peer number (two bytes) and its address;</li>
 *     <li>channels (13, joiner): the count (one byte) and the peer numbers (two bytes each) of the members it reaches.</li>
 * </ul>
 * A joiner reaches the host at the address it joined, whatever address the host names for itself.
 * <p>
 * The lobby is not thread-safe and never blocks; the caller polls it ({@link #poll()}) and polls the network.
 *
 * @param <A> the type of the network's addresses
 */
public final class NetworkLobby<A> implements GameLobby, Closeable {
    /**
     * The lobby protocol version a joiner greets with.
     */
    public static final int PROTOCOL_VERSION = 1;
    /**
     * The longest map contents the host sends, below the longest lobby message.
     */
    public static final int MAXIMUM_MAP_LENGTH = 1 << 22;
    /**
     * The slot index of a member without player slot, an observer.
     */
    public static final int OBSERVER_SLOT = -1;

    private static final @NotNull Logger LOGGER = Logger.of(NetworkLobby.class);
    private static final int HOST_PEER_NUMBER = 0;
    private static final int MAXIMUM_MEMBERS = 0xFF;
    private static final int MAXIMUM_WIRE_NUMBER = 0xFFFF;
    /**
     * The largest value of each session rule, which the start message encodes in two bytes.
     */
    private static final int MAXIMUM_RULE_VALUE = 0xFFFF;
    /**
     * The code of the rules of a turn-based game in the start message.
     */
    private static final int TURN_BASED_RULES = 0;
    /**
     * The code of the rules of a tick-stamped game in the start message.
     */
    private static final int TICK_STAMPED_RULES = 1;

    /**
     * Names the lobby messages by their type byte.
     */
    private enum MessageType {
        GREETING(1),
        WELCOME(2),
        REFUSAL(3),
        MEMBERS(4),
        SLOT_REQUEST(5),
        START(6),
        ROOM(7),
        MAP_STATE(8),
        MAP_CONTENTS(9),
        FACTION_REQUEST(10),
        READY(11),
        PARTICIPANTS(12),
        CHANNELS(13);

        private static @Nullable MessageType find(int code) {
            for (MessageType type : values()) {
                if (type.code == code) {
                    return type;
                }
            }

            return null;
        }


        private final int code;

        MessageType(int code) {
            this.code = code;
        }
    }

    /**
     * Holds the host's side of one joiner connection: the joiner's participant once it was welcomed and the members it reaches.
     */
    private static final class Joiner<A> {
        private final @NotNull LobbyConnection<A> connection;
        private @Nullable LockstepPeer peer;
        private @NotNull Set<@NotNull LockstepPeer> connectedPeers;

        private Joiner(@NotNull LobbyConnection<A> connection) {
            this.connection     = connection;
            this.peer           = null;
            this.connectedPeers = Set.of();
        }
    }

    /**
     * Writes the body of one message.
     */
    @FunctionalInterface
    private interface MessageWriter {
        void write(@NotNull DataOutputStream output) throws IOException;
    }

    /**
     * Creates a {@link NetworkLobby} instance that hosts a room on a network: a joiner whose first lobby message arrives is accepted. The host is
     * peer {@code 0} and takes the first open slot.
     *
     * @param <A>       the type of the network's addresses
     * @param network   the network, whose lobby port the lobby opens; the caller polls and closes it
     * @param clock     the clock of the lobby messages' resends and timeouts
     * @param hostName  the host's name
     * @param identity  the host's session identity, which every joiner must share
     * @param codec     the codec of the game setup
     * @param maps      the maps of this machine
     * @param map       the room's first map, one of this machine's maps
     * @param openSlots the player slot indexes members may take; copied
     * @param capacity  the members the room takes at most, the host included
     * @return the created {@link NetworkLobby} instance
     * @throws IllegalArgumentException if the capacity is below {@code 1} or above {@code 255}, or this machine does not have the map
     * @throws IllegalStateException    if the network's lobby port is open already
     */
    public static <A> @NotNull NetworkLobby<A> host(@NotNull GameNetwork<A> network, @NotNull NetworkClock clock,
                                                    @NotNull String hostName, @NotNull SessionIdentity identity, @NotNull GameSetupCodec codec,
                                                    @NotNull LobbyMaps maps, @NotNull MapReference map, int @NotNull [] openSlots, int capacity) {
        requireRoom(maps, map, capacity);

        NetworkLobby<A> lobby = new NetworkLobby<>(network, new ReliablePort<>(network.openPort(GameNetwork.LOBBY_PORT), clock, true),
                                                   identity, codec, maps, hostName, openSlots.clone(), capacity, true, null, null, null);

        lobby.openRoom(hostName, map);

        return lobby;
    }

    /**
     * Creates a {@link NetworkLobby} instance that hosts a room over Beacon.Link: the room the session publishes is the lobby, joiners come
     * through its accepted channels. The host is peer {@code 0} and takes the first open slot.
     *
     * @param room      the published room, whose accepted channels are the joiners
     * @param network   the network of the room's session, whose lobby port the lobby opens; the caller polls and closes it
     * @param clock     the clock of the lobby messages' resends and timeouts
     * @param hostName  the host's name
     * @param identity  the host's session identity, which every joiner must share
     * @param codec     the codec of the game setup
     * @param maps      the maps of this machine
     * @param map       the room's first map, one of this machine's maps
     * @param openSlots the player slot indexes members may take; copied
     * @param capacity  the members the room takes at most, the host included
     * @return the created {@link NetworkLobby} instance
     * @throws IllegalArgumentException if the capacity is below {@code 1} or above {@code 255}, or this machine does not have the map
     * @throws IllegalStateException    if the network's lobby port is open already
     */
    public static @NotNull NetworkLobby<LinkParticipant> host(@NotNull HostedRoom room, @NotNull GameNetwork<LinkParticipant> network,
                                                              @NotNull NetworkClock clock, @NotNull String hostName, @NotNull SessionIdentity identity,
                                                              @NotNull GameSetupCodec codec, @NotNull LobbyMaps maps, @NotNull MapReference map,
                                                              int @NotNull [] openSlots, int capacity) {
        requireRoom(maps, map, capacity);

        NetworkLobby<LinkParticipant> lobby = new NetworkLobby<>(network, new ReliablePort<>(network.openPort(GameNetwork.LOBBY_PORT), clock, false),
                                                                 identity, codec, maps, hostName, openSlots.clone(), capacity, true, room, null,
                                                                 null);

        lobby.openRoom(hostName, map);

        return lobby;
    }

    /**
     * Creates a {@link NetworkLobby} instance that joins a room at a host's network address: greets the host once the host is reachable
     * ({@link #poll()}).
     *
     * @param <A>         the type of the network's addresses
     * @param network     the network, whose lobby port the lobby opens; the caller polls and closes it
     * @param hostAddress the host's network address, from the room discovery
     * @param clock       the clock of the lobby messages' resends and timeouts
     * @param name        this member's name
     * @param identity    this machine's session identity
     * @param codec       the codec of the game setup
     * @param maps        the maps of this machine, which keep a map the host sends
     * @return the created {@link NetworkLobby} instance
     * @throws IllegalStateException if the network's lobby port is open already or the network cannot connect the host
     */
    public static <A> @NotNull NetworkLobby<A> join(@NotNull GameNetwork<A> network, @NotNull A hostAddress, @NotNull NetworkClock clock,
                                                    @NotNull String name, @NotNull SessionIdentity identity, @NotNull GameSetupCodec codec,
                                                    @NotNull LobbyMaps maps) {
        network.getReachability().connect(hostAddress);

        return new NetworkLobby<>(network, new ReliablePort<>(network.openPort(GameNetwork.LOBBY_PORT), clock, false), identity, codec, maps, name,
                                  new int[0], MAXIMUM_MEMBERS, false, null, hostAddress, null);
    }

    /**
     * Creates a {@link NetworkLobby} instance that joins a room over Beacon.Link: takes the channel of the join to the room's host
     * ({@link org.fogofwarlabs.sc4j.engine.net.beaconlink.BeaconLinkSession#joinRoom}) and greets the host once the channel is open
     * ({@link #poll()}). A join the host's channel refuses ends with its {@link JoinRefusal}, a channel that fails as unreachable.
     *
     * @param hostChannel the channel of the join to the room's host
     * @param network     the network of the channel's session, whose lobby port the lobby opens; the caller polls and closes it
     * @param clock       the clock of the lobby messages' resends and timeouts
     * @param name        this member's name
     * @param identity    this machine's session identity
     * @param codec       the codec of the game setup
     * @param maps        the maps of this machine, which keep a map the host sends
     * @return the created {@link NetworkLobby} instance
     * @throws IllegalStateException if the network's lobby port is open already or the network cannot connect the host
     */
    public static @NotNull NetworkLobby<LinkParticipant> join(@NotNull ParticipantChannel hostChannel, @NotNull GameNetwork<LinkParticipant> network,
                                                              @NotNull NetworkClock clock, @NotNull String name, @NotNull SessionIdentity identity,
                                                              @NotNull GameSetupCodec codec, @NotNull LobbyMaps maps) {
        network.getReachability().connect(hostChannel.getPeer());

        return new NetworkLobby<>(network, new ReliablePort<>(network.openPort(GameNetwork.LOBBY_PORT), clock, false), identity, codec, maps, name,
                                  new int[0], MAXIMUM_MEMBERS, false, null, hostChannel.getPeer(), hostChannel);
    }

    private static void requireRoom(@NotNull LobbyMaps maps, @NotNull MapReference map, int capacity) {
        if (capacity < 1 || capacity > MAXIMUM_MEMBERS) {
            throw Exceptions.newIllegalArgumentException("Invalid lobby capacity: {0}", capacity);
        }

        if (!maps.hasMap(map)) {
            throw Exceptions.newIllegalArgumentException("The host does not have the map {0}.", map.getName());
        }
    }

    /**
     * Checks that every value of session rules fits two bytes of the start message.
     */
    private static void requireWireRules(@NotNull SessionRules rules) {
        TurnSchedule schedule = rules.getTurnSchedule();
        boolean fits = schedule != null ? schedule.getTicksPerTurn() <= MAXIMUM_RULE_VALUE && schedule.getLatencyTurns() <= MAXIMUM_RULE_VALUE
                                        : rules.getMaximumDelay() <= MAXIMUM_RULE_VALUE && rules.getMaximumRollbackTicks() <= MAXIMUM_RULE_VALUE &&
                                          rules.getHashInterval() <= MAXIMUM_RULE_VALUE;

        if (!fits) {
            throw Exceptions.newIllegalArgumentException("The rules {0} do not fit the start message.", rules);
        }
    }

    /**
     * Writes session rules into the start message: their kind, then the turn timing of a turn-based game, or the maximum delay, the allowed
     * modes (a flag per mode), the rollback depth and the hash interval of a tick-stamped game.
     */
    private static void writeRules(@NotNull SessionRules rules, @NotNull DataOutputStream output) throws IOException {
        TurnSchedule schedule = rules.getTurnSchedule();

        if (schedule != null) {
            output.writeByte(TURN_BASED_RULES);
            output.writeShort(schedule.getTicksPerTurn());
            output.writeShort(schedule.getLatencyTurns());

            return;
        }

        int modes = 0;

        for (InputMode mode : rules.getAllowedModes()) {
            modes |= 1 << mode.ordinal();
        }

        output.writeByte(TICK_STAMPED_RULES);
        output.writeShort(rules.getMaximumDelay());
        output.writeByte(modes);
        output.writeShort(rules.getMaximumRollbackTicks());
        output.writeShort(rules.getHashInterval());
    }

    /**
     * Reads session rules from the start message as {@link #writeRules} wrote them.
     */
    private static @NotNull SessionRules readRules(@NotNull DataInputStream input) throws IOException {
        int kind = input.readUnsignedByte();

        try {
            if (kind == TURN_BASED_RULES) {
                return SessionRules.turnBased(new TurnSchedule(input.readUnsignedShort(), input.readUnsignedShort()));
            }

            if (kind != TICK_STAMPED_RULES) {
                throw Exceptions.newIOException("Unknown session rules {0} in the start.", kind);
            }

            int maximumDelay = input.readUnsignedShort();
            int modes = input.readUnsignedByte();
            int maximumRollbackTicks = input.readUnsignedShort();
            int hashInterval = input.readUnsignedShort();
            Set<InputMode> allowed = EnumSet.noneOf(InputMode.class);

            for (InputMode mode : InputMode.values()) {
                if ((modes & 1 << mode.ordinal()) != 0) {
                    allowed.add(mode);
                }
            }

            return SessionRules.tickStamped(maximumDelay, allowed, maximumRollbackTicks, hashInterval);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid session rules {0} in the start.", kind);
        }
    }


    private final @NotNull GameNetwork<A> network;
    private final @NotNull ReliablePort<A> lobbyPort;
    private final @NotNull SessionIdentity identity;
    private final @NotNull GameSetupCodec codec;
    private final @NotNull LobbyMaps maps;
    private final @NotNull String localName;
    private final int @NotNull [] openSlots;
    private final int capacity;
    private final boolean host;

    private final @Nullable HostedRoom room;
    private final @NotNull List<@NotNull Joiner<A>> joiners;

    private final @Nullable A hostAddress;
    private final @Nullable ParticipantChannel hostChannel;
    private @Nullable LobbyConnection<A> hostConnection;
    private final @NotNull Map<@NotNull LockstepPeer, A> meshAddresses;
    private @NotNull Set<@NotNull LockstepPeer> reportedChannels;
    private boolean channelsReported;

    private final @NotNull List<@NotNull LockstepPeer> peers;
    private final @NotNull List<@NotNull LobbyMember> members;
    private @Nullable LockstepPeer localPeer;
    private @Nullable MapReference map;
    private @NotNull LobbyState state;
    private @Nullable LobbyFailure failure;
    private @Nullable NetworkGameStart<A> start;
    private int nextPeerNumber;

    private NetworkLobby(@NotNull GameNetwork<A> network, @NotNull ReliablePort<A> lobbyPort, @NotNull SessionIdentity identity,
                         @NotNull GameSetupCodec codec, @NotNull LobbyMaps maps, @NotNull String localName, int @NotNull [] openSlots, int capacity,
                         boolean host, @Nullable HostedRoom room, @Nullable A hostAddress, @Nullable ParticipantChannel hostChannel) {
        this.network   = network;
        this.lobbyPort = lobbyPort;
        this.identity  = identity;
        this.codec     = codec;
        this.maps      = maps;
        this.localName = localName;
        this.openSlots = openSlots;
        this.capacity  = capacity;
        this.host      = host;

        this.room    = room;
        this.joiners = new ArrayList<>();

        this.hostAddress      = hostAddress;
        this.hostChannel      = hostChannel;
        this.hostConnection   = null;
        this.meshAddresses    = new LinkedHashMap<>();
        this.reportedChannels = Set.of();
        this.channelsReported = false;

        this.peers          = new ArrayList<>();
        this.members        = new ArrayList<>();
        this.localPeer      = null;
        this.map            = null;
        this.state          = LobbyState.JOINING;
        this.failure        = null;
        this.start          = null;
        this.nextPeerNumber = HOST_PEER_NUMBER + 1;
    }

    /**
     * @return {@code true} if this machine hosts the room, {@code false} otherwise (it joined)
     */
    @Override
    public boolean isHost() {
        return this.host;
    }

    /**
     * @return the room's state at this machine
     */
    @Override
    public @NotNull LobbyState getLobbyState() {
        return this.state;
    }

    /**
     * @return the network of the lobby
     */
    public @NotNull GameNetwork<A> getNetwork() {
        return this.network;
    }

    /**
     * @return the room's members in the room's order, each with its slot index or {@link NetworkLobby#OBSERVER_SLOT}
     * @implSpec The members as the host announced them last, in peer number order.
     */
    @Override
    public @NotNull List<@NotNull LobbyMember> getMembers() {
        return List.copyOf(this.members);
    }

    /**
     * @return this machine's member, or {@code null} while this machine holds no place in the room
     * @implSpec A joiner holds none until the host welcomed it.
     */
    @Override
    public @Nullable LobbyMember getLocalMember() {
        for (LobbyMember member : this.members) {
            if (member.getPeer() == this.localPeer) {
                return member;
            }
        }

        return null;
    }

    /**
     * @return the room's map, or {@code null} while a joiner has not heard it from the host
     */
    public @Nullable MapReference getMap() {
        return this.map;
    }

    /**
     * Tells whether the game can start: this machine hosts the open room, every member has the room's map and is ready, and every joiner reaches
     * every other member.
     *
     * @return {@code true} if the game can start, {@code false} otherwise
     */
    public boolean isReadyToStart() {
        if (!this.host || this.state != LobbyState.OPEN) {
            return false;
        }

        for (LobbyMember member : this.members) {
            if (!member.isReady() || member.getMapState() != LobbyMapState.PRESENT) {
                return false;
            }
        }

        for (Joiner<A> joiner : this.joiners) {
            for (LobbyMember member : this.members) {
                LockstepPeer peer = member.getPeer();

                if (joiner.peer != null && peer != joiner.peer && !joiner.connectedPeers.contains(peer)) {
                    return false;
                }
            }
        }

        return true;
    }

    /**
     * @return why the host refused this joiner, or {@code null} if it did not
     */
    public @Nullable JoinRefusal getRefusal() {
        LobbyFailure ended = this.failure;

        return ended == null ? null : ended.getRefusal();
    }

    /**
     * @return why the lobby ended for this joiner before the start, or {@code null} while it did not
     */
    public @Nullable LobbyFailure getFailure() {
        return this.failure;
    }

    /**
     * @return the started game, or {@code null} before the start
     */
    public @Nullable NetworkGameStart<A> getStart() {
        return this.start;
    }


    /**
     * Handles the waiting connections and messages: the host accepts joiners and answers their greetings and slot requests; a joiner greets
     * once the host is reachable and takes the host's welcome, refusal, member list and start.
     *
     * @throws IOException if the lobby port fails
     */
    public void poll() throws IOException {
        if (this.host) {
            this.pollHost();
        } else {
            this.pollJoiner();
        }
    }

    /**
     * Requests a player slot for this joiner; the host grants it if the slot is open and free.
     *
     * @param slotIndex the slot index, or {@link #OBSERVER_SLOT}
     * @throws IOException           if the message cannot be written
     * @throws IllegalStateException if this machine hosts the room or is not in it
     */
    public void requestSlot(int slotIndex) throws IOException {
        LobbyConnection<A> connection = this.hostConnection;

        if (connection == null || this.state != LobbyState.OPEN) {
            throw Exceptions.newIllegalStateException("Only a joiner in the room requests a slot.");
        }

        connection.send(this.createMessage(MessageType.SLOT_REQUEST, output -> output.writeShort(slotIndex)));
    }

    /**
     * Gives a member another player slot if the slot is open and free, and announces the members.
     *
     * @param peer      the member's participant
     * @param slotIndex the slot index, or {@link #OBSERVER_SLOT}
     * @return {@code true} if the member takes the slot, {@code false} otherwise
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine joined the room or the game started
     */
    public boolean assignSlot(@NotNull LockstepPeer peer, int slotIndex) throws IOException {
        if (!this.host || this.state != LobbyState.OPEN) {
            throw Exceptions.newIllegalStateException("Only the host of an open room assigns slots.");
        }

        boolean assigned = this.moveToSlot(peer, slotIndex);

        if (assigned) {
            this.sendMembers();
        }

        return assigned;
    }

    /**
     * Changes the room's map: every member's ready flag clears, every joiner checks the new map, and the members are announced.
     *
     * @param map the map, one of this machine's maps
     * @throws IOException              if a message cannot be written
     * @throws IllegalStateException    if this machine joined the room or the game started
     * @throws IllegalArgumentException if this machine does not have the map
     */
    public void setMap(@NotNull MapReference map) throws IOException {
        if (!this.host || this.state != LobbyState.OPEN) {
            throw Exceptions.newIllegalStateException("Only the host of an open room changes the map.");
        }

        if (!this.maps.hasMap(map)) {
            throw Exceptions.newIllegalArgumentException("The host does not have the map {0}.", map.getName());
        }

        this.map = map;

        for (int index = 0; index < this.members.size(); index++) {
            LobbyMember member = this.members.get(index);
            LobbyMapState mapState = member.getPeer() == this.localPeer ? LobbyMapState.PRESENT : LobbyMapState.UNKNOWN;

            this.members.set(index, new LobbyMember(member.getPeer(), member.getName(), member.getSlotIndex(), member.getFaction(), false, mapState));
        }

        for (Joiner<A> joiner : this.joiners) {
            if (joiner.peer != null) {
                this.sendRoom(joiner);
            }
        }

        this.sendMembers();
    }

    /**
     * Chooses the faction of this machine's slot: the host takes it, a joiner asks the host. The member's ready flag clears.
     *
     * @param faction the faction, one of the codec's factions, or {@code null} for none
     * @throws IOException              if a message cannot be written
     * @throws IllegalStateException    if this machine is not in an open room
     * @throws IllegalArgumentException if the codec does not know the faction
     */
    public void setFaction(@Nullable Faction faction) throws IOException {
        LobbyMember local = this.requireOpenLocalMember();
        LobbyConnection<A> connection = this.hostConnection;
        byte[] request = this.createMessage(MessageType.FACTION_REQUEST, output -> this.codec.writeFaction(faction, output));

        if (connection != null) {
            connection.send(request);

            return;
        }

        this.updateMember(local.getPeer(), local.getSlotIndex(), faction, false, local.getMapState());
        this.sendMembers();
    }

    /**
     * Says whether this machine's member is ready to start: the host takes it, a joiner tells the host, which takes it only once the joiner
     * has the room's map.
     *
     * @param ready {@code true} if the member is ready, {@code false} otherwise
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine is not in an open room
     */
    public void setReady(boolean ready) throws IOException {
        LobbyMember local = this.requireOpenLocalMember();
        LobbyConnection<A> connection = this.hostConnection;

        if (connection != null) {
            connection.send(this.createMessage(MessageType.READY, output -> output.writeBoolean(ready)));

            return;
        }

        this.updateMember(local.getPeer(), local.getSlotIndex(), local.getFaction(), ready, local.getMapState());
        this.sendMembers();
    }

    /**
     * Starts a turn-based game ({@link LockstepSession}) under the rules of a turn timing ({@link #start(GameSetup, SessionRules)}).
     *
     * @param setup    the game setup with its seed
     * @param schedule the turn timing
     * @return the started game at this machine
     * @throws IOException              if a message cannot be written
     * @throws IllegalStateException    if this machine joined the room, the game started, or a member is not ready or misses the map
     * @throws IllegalArgumentException if the setup or the timing breaks these rules
     */
    public @NotNull NetworkGameStart<A> start(@NotNull GameSetup setup, @NotNull TurnSchedule schedule) throws IOException {
        return this.start(setup, SessionRules.turnBased(schedule));
    }

    /**
     * Starts the game: sends every member the session id, the session rules, the participants' network addresses and the setup. Every machine
     * plays the game in the session the rules name, under these rules, which nobody changes during the game.
     * <p>
     * The setup must be of the room's map and have a wire form; every member's slot must be one of its player slots, with the member's faction
     * if it chose one. Every value of the rules must fit two bytes of the start message.
     *
     * @param setup the game setup with its seed
     * @param rules the rules of the game's session
     * @return the started game at this machine
     * @throws IOException              if a message cannot be written
     * @throws IllegalStateException    if this machine joined the room, the game started, or a member is not ready or misses the map
     * @throws IllegalArgumentException if the setup or the rules break these rules
     */
    public @NotNull NetworkGameStart<A> start(@NotNull GameSetup setup, @NotNull SessionRules rules) throws IOException {
        MapReference roomMap = this.map;

        if (!this.host || roomMap == null || this.state != LobbyState.OPEN) {
            throw Exceptions.newIllegalStateException("Only the host of an open room starts the game.");
        }

        if (!this.isReadyToStart()) {
            throw Exceptions.newIllegalStateException("A member of the room is not ready or misses the map {0}.", roomMap.getName());
        }

        requireWireRules(rules);

        if (!setup.getMap().isSameMap(roomMap)) {
            throw Exceptions.newIllegalArgumentException("The setup is of the map {0}, not of the room's map {1}.",
                                                         setup.getMap().getName(), roomMap.getName());
        }

        for (LobbyMember member : this.members) {
            PlayerSlot slot = member.isObserver() ? null : this.findPlayerSlot(setup, member.getSlotIndex());

            if (!member.isObserver() && slot == null) {
                throw Exceptions.newIllegalArgumentException("{0} takes no player slot of the setup.", member);
            }

            if (slot != null && member.getFaction() != null && slot.getFaction() != member.getFaction()) {
                throw Exceptions.newIllegalArgumentException("{0} chose the faction {1}, the setup gives it {2}.",
                                                             member, member.getFaction(), slot.getFaction());
            }
        }

        List<PeerRoute<A>> routes = this.createRoutes();
        ByteArrayOutputStream setupBytes = new ByteArrayOutputStream();

        this.codec.write(setup, new DataOutputStream(setupBytes));

        int sessionId = new SecureRandom().nextInt();
        byte[] message = this.createMessage(MessageType.START, output -> {
            output.writeInt(sessionId);
            writeRules(rules, output);
            output.writeByte(routes.size());

            for (PeerRoute<A> route : routes) {
                output.writeShort(route.getPeer().getNumber());
                this.network.getAddressCodec().write(route.getAddress(), output);
            }

            output.writeInt(setupBytes.size());
            output.write(setupBytes.toByteArray());
        });

        for (Joiner<A> joiner : this.joiners) {
            if (joiner.peer != null) {
                joiner.connection.send(message);
            }
        }

        NetworkGameStart<A> started = new NetworkGameStart<>(sessionId, rules, setup, this.members, routes, this.getPeer(HOST_PEER_NUMBER));

        this.start = started;
        this.state = LobbyState.STARTED;

        return started;
    }

    /**
     * Creates the members' network addresses at the host in the members' order: the host's own address, and every joiner's at the address its
     * lobby messages come from.
     */
    private @NotNull List<@NotNull PeerRoute<A>> createRoutes() {
        List<PeerRoute<A>> routes = new ArrayList<>(this.members.size());

        for (LobbyMember member : this.members) {
            Joiner<A> joiner = this.findJoiner(member.getPeer());

            routes.add(new PeerRoute<>(member.getPeer(), joiner == null ? this.network.getLocalAddress() : joiner.connection.getRemote()));
        }

        return routes;
    }

    /**
     * Opens the host's room: the host is peer {@code 0} in the first open slot, with the room's map.
     */
    private void openRoom(@NotNull String hostName, @NotNull MapReference roomMap) {
        LockstepPeer hostPeer = this.getPeer(HOST_PEER_NUMBER);

        this.members.add(new LobbyMember(hostPeer, hostName, this.findFreeSlot(), null, false, LobbyMapState.PRESENT));
        this.localPeer = hostPeer;
        this.map       = roomMap;
        this.state     = LobbyState.OPEN;
    }

    private byte @NotNull [] createMessage(@NotNull MessageType type, @NotNull MessageWriter writer) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);

        output.writeByte(type.code);
        writer.write(output);

        return bytes.toByteArray();
    }

    private @NotNull LockstepPeer getPeer(int number) {
        for (LockstepPeer peer : this.peers) {
            if (peer.getNumber() == number) {
                return peer;
            }
        }

        LockstepPeer peer = new LockstepPeer(number);

        this.peers.add(peer);

        return peer;
    }

    private @Nullable PlayerSlot findPlayerSlot(@NotNull GameSetup setup, int slotIndex) {
        for (PlayerSlot slot : setup.getPlayers()) {
            if (slot.getSlotIndex() == slotIndex) {
                return slot;
            }
        }

        return null;
    }

    private @NotNull LobbyMember requireOpenLocalMember() {
        LobbyMember local = this.getLocalMember();

        if (local == null || this.state != LobbyState.OPEN) {
            throw Exceptions.newIllegalStateException("This machine is not in an open room.");
        }

        return local;
    }

    /**
     * Replaces a member's slot, faction, ready flag and map state.
     *
     * @return {@code true} if the room has the member, {@code false} otherwise
     */
    private boolean updateMember(@NotNull LockstepPeer peer, int slotIndex, @Nullable Faction faction, boolean ready, @NotNull LobbyMapState mapState) {
        for (int index = 0; index < this.members.size(); index++) {
            LobbyMember member = this.members.get(index);

            if (member.getPeer() == peer) {
                this.members.set(index, new LobbyMember(peer, member.getName(), slotIndex, faction, ready, mapState));

                return true;
            }
        }

        return false;
    }

    private void sendRoom(@NotNull Joiner<A> joiner) throws IOException {
        MapReference roomMap = this.map;

        if (roomMap != null) {
            joiner.connection.send(this.createMessage(MessageType.ROOM, output -> this.codec.writeMap(roomMap, output)));
        }
    }

    private @Nullable Joiner<A> findJoiner(@NotNull LockstepPeer peer) {
        for (Joiner<A> joiner : this.joiners) {
            if (joiner.peer == peer) {
                return joiner;
            }
        }

        return null;
    }

    private int findFreeSlot() {
        for (int slot : this.openSlots) {
            if (this.isSlotFree(slot)) {
                return slot;
            }
        }

        return OBSERVER_SLOT;
    }

    private boolean isSlotFree(int slotIndex) {
        for (LobbyMember member : this.members) {
            if (member.getSlotIndex() == slotIndex) {
                return false;
            }
        }

        return true;
    }

    private boolean moveToSlot(@NotNull LockstepPeer peer, int slotIndex) {
        boolean open = slotIndex == OBSERVER_SLOT;

        for (int slot : this.openSlots) {
            open |= slot == slotIndex && this.isSlotFree(slotIndex);
        }

        for (int index = 0; index < this.members.size() && open; index++) {
            LobbyMember member = this.members.get(index);

            if (member.getPeer() == peer) {
                this.members.set(index, new LobbyMember(peer, member.getName(), slotIndex, member.getFaction(), false, member.getMapState()));

                return true;
            }
        }

        return false;
    }

    /**
     * Tests whether a connection ended: closed by either end, failed, or its other end is unreachable on the network.
     */
    private boolean isEnded(@NotNull LobbyConnection<A> connection) {
        return connection.isClosed() || this.network.getReachability().getReachability(connection.getRemote()) == Reachability.UNREACHABLE;
    }

    private void pollHost() throws IOException {
        HostedRoom hostedRoom = this.room;

        if (hostedRoom != null) {
            ParticipantChannel accepted = hostedRoom.acceptChannel();

            while (accepted != null) {
                @SuppressWarnings("unchecked")
                A participant = (A) accepted.getPeer();

                this.network.getReachability().connect(participant);
                this.joiners.add(new Joiner<>(new LobbyConnection<>(this.lobbyPort.connect(participant))));

                accepted = hostedRoom.acceptChannel();
            }
        }

        this.lobbyPort.poll();

        ReliableStream<A> stream = this.lobbyPort.accept();

        while (stream != null) {
            this.joiners.add(new Joiner<>(new LobbyConnection<>(stream)));
            stream = this.lobbyPort.accept();
        }

        boolean membersChanged = false;
        int index = 0;

        while (index < this.joiners.size()) {
            Joiner<A> joiner = this.joiners.get(index);

            try {
                for (byte[] message : joiner.connection.receive()) {
                    membersChanged |= this.handleJoinerMessage(joiner, message);
                }
            } catch (IOException exception) {
                joiner.connection.close();
            }

            if (!this.isEnded(joiner.connection)) {
                index++;

                continue;
            }

            joiner.connection.close();
            this.joiners.remove(index);

            if (this.state != LobbyState.STARTED) {
                this.network.getReachability().disconnect(joiner.connection.getRemote());
            }

            membersChanged |= this.members.removeIf(member -> member.getPeer() == joiner.peer);
        }

        if (membersChanged && this.state == LobbyState.OPEN) {
            this.sendMembers();
        }
    }

    /**
     * Handles one message of a joiner at the host.
     *
     * @return {@code true} if the members changed, {@code false} otherwise
     */
    private boolean handleJoinerMessage(@NotNull Joiner<A> joiner, byte @NotNull [] message) throws IOException {
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(message));
        MessageType type = MessageType.find(input.readUnsignedByte());
        LockstepPeer peer = joiner.peer;

        if (type == MessageType.GREETING && peer == null) {
            return this.handleGreeting(joiner, input);
        }

        LobbyMember member = peer == null || this.state != LobbyState.OPEN ? null : this.findMember(peer);

        if (type == null || peer == null || member == null) {
            return false;
        }

        return switch (type) {
            case SLOT_REQUEST -> this.moveToSlot(peer, input.readShort());
            case MAP_STATE -> this.handleMapState(joiner, member, this.codec.readMap(input), input.readBoolean());
            case FACTION_REQUEST -> this.updateMember(peer, member.getSlotIndex(), this.codec.readFaction(input), false, member.getMapState());
            case READY -> this.updateMember(peer, member.getSlotIndex(), member.getFaction(),
                                            input.readBoolean() && member.getMapState() == LobbyMapState.PRESENT, member.getMapState());
            case CHANNELS -> this.handleChannels(joiner, input);
            default -> false;
        };
    }

    /**
     * Takes a joiner's answer for a map: a joiner that has the room's map has it present; the host sends the map to a joiner that misses it,
     * once (a joiner that still misses it after the contents came does not get them again).
     *
     * @return {@code true} if the members changed, {@code false} otherwise
     */
    private boolean handleMapState(@NotNull Joiner<A> joiner, @NotNull LobbyMember member,
                                   @NotNull MapReference answered, boolean present) throws IOException {
        MapReference roomMap = this.map;

        if (roomMap == null || !roomMap.isSameMap(answered)) {
            return false;
        }

        LobbyMapState mapState;

        if (present) {
            mapState = LobbyMapState.PRESENT;
        } else if (member.getMapState() == LobbyMapState.TRANSFERRING) {
            mapState = LobbyMapState.MISSING;
        } else {
            byte[] contents = this.maps.readMap(roomMap);

            if (contents == null || contents.length > MAXIMUM_MAP_LENGTH) {
                mapState = LobbyMapState.MISSING;
            } else {
                mapState = LobbyMapState.TRANSFERRING;
                joiner.connection.send(this.createMessage(MessageType.MAP_CONTENTS, output -> {
                    this.codec.writeMap(roomMap, output);
                    output.writeInt(contents.length);
                    output.write(contents);
                }));
            }
        }

        return this.updateMember(member.getPeer(), member.getSlotIndex(), member.getFaction(), member.isReady() && present, mapState);
    }

    /**
     * Takes the members a joiner reports to reach.
     *
     * @return {@code false}: the members do not change
     */
    private boolean handleChannels(@NotNull Joiner<A> joiner, @NotNull DataInputStream input) throws IOException {
        int count = input.readUnsignedByte();
        Set<LockstepPeer> connected = new HashSet<>();

        for (int index = 0; index < count; index++) {
            LockstepPeer peer = this.findPeer(input.readUnsignedShort());

            if (peer != null) {
                connected.add(peer);
            }
        }

        joiner.connectedPeers = connected;

        return false;
    }

    private boolean handleGreeting(@NotNull Joiner<A> joiner, @NotNull DataInputStream input) throws IOException {
        JoinRefusal refused = null;
        SessionIdentity joinerIdentity = null;

        if (input.readUnsignedShort() != PROTOCOL_VERSION) {
            refused = JoinRefusal.PROTOCOL_VERSION;
        } else {
            try {
                joinerIdentity = SessionIdentity.read(input);
            } catch (IOException exception) {
                refused = JoinRefusal.PROTOCOL_VERSION;
            }
        }

        SessionIdentityMismatch mismatch = joinerIdentity == null ? null : this.identity.findMismatch(joinerIdentity);

        if (refused == null && mismatch != null) {
            refused = JoinRefusal.of(mismatch);
        } else if (refused == null && this.state != LobbyState.OPEN) {
            refused = JoinRefusal.GAME_STARTED;
        } else if (refused == null && (this.members.size() >= this.capacity || this.nextPeerNumber > MAXIMUM_WIRE_NUMBER)) {
            refused = JoinRefusal.ROOM_FULL;
        }

        if (refused != null) {
            JoinRefusal reason = refused;

            joiner.connection.send(this.createMessage(MessageType.REFUSAL, output -> {
                output.writeByte(reason.getCode());
                this.identity.write(output);
            }));
            joiner.connection.closeAfterWrites();

            return false;
        }

        String name = input.readUTF();
        LockstepPeer peer = this.getPeer(this.nextPeerNumber++);

        joiner.peer = peer;

        this.members.add(new LobbyMember(peer, name, this.findFreeSlot(), null, false, LobbyMapState.UNKNOWN));
        joiner.connection.send(this.createMessage(MessageType.WELCOME, output -> output.writeShort(peer.getNumber())));
        this.sendRoom(joiner);

        return true;
    }

    /**
     * Sends every member the network addresses of the room's members, then the members.
     */
    private void sendMembers() throws IOException {
        List<PeerRoute<A>> routes = this.createRoutes();
        byte[] participants = this.createMessage(MessageType.PARTICIPANTS, output -> {
            output.writeByte(routes.size());

            for (PeerRoute<A> route : routes) {
                output.writeShort(route.getPeer().getNumber());
                this.network.getAddressCodec().write(route.getAddress(), output);
            }
        });
        byte[] message = this.createMessage(MessageType.MEMBERS, output -> {
            output.writeByte(this.members.size());

            for (LobbyMember member : this.members) {
                output.writeShort(member.getPeer().getNumber());
                output.writeUTF(member.getName());
                output.writeShort(member.getSlotIndex());
                this.codec.writeFaction(member.getFaction(), output);
                output.writeBoolean(member.isReady());
                output.writeByte(member.getMapState().getCode());
            }
        });

        for (Joiner<A> joiner : this.joiners) {
            if (joiner.peer != null) {
                joiner.connection.send(participants);
                joiner.connection.send(message);
            }
        }
    }

    private void pollJoiner() throws IOException {
        A address = this.hostAddress;

        if (address == null || this.state == LobbyState.REFUSED || this.state == LobbyState.CLOSED) {
            return;
        }

        LobbyConnection<A> connection = this.hostConnection;

        if (connection == null && this.state == LobbyState.JOINING) {
            connection = this.connectHost(address);
        }

        if (connection == null) {
            return;
        }

        this.lobbyPort.poll();

        for (byte[] message : connection.receive()) {
            this.handleHostMessage(connection, message);
        }

        if (this.state == LobbyState.OPEN) {
            this.pollChannels(connection);
        }

        if ((this.state == LobbyState.JOINING || this.state == LobbyState.OPEN) && this.isEnded(connection)) {
            boolean answered = this.state == LobbyState.OPEN || !connection.isFailed();

            this.fail(new LobbyFailure(answered ? LobbyFailureKind.CONNECTION_LOST : LobbyFailureKind.HOST_UNREACHABLE, null, null, null));
        }
    }

    /**
     * Opens the connection to the host and greets it once the host is reachable; a host that cannot be reached ends the join, with the refusal
     * of a Beacon.Link host's channel.
     *
     * @return the connection, or {@code null} while the host is not reachable yet or after the join ended
     */
    private @Nullable LobbyConnection<A> connectHost(@NotNull A address) throws IOException {
        Reachability reachability = this.network.getReachability().getReachability(address);
        ParticipantChannel channel = this.hostChannel;

        if (reachability == Reachability.UNREACHABLE) {
            JoinRefusal refused = channel == null ? null : channel.getJoinRefusal();

            this.fail(new LobbyFailure(refused == null ? LobbyFailureKind.HOST_UNREACHABLE : LobbyFailureKind.REFUSED, refused, null, null));

            return null;
        }

        if (reachability == Reachability.CONNECTING) {
            return null;
        }

        LobbyConnection<A> connection = new LobbyConnection<>(this.lobbyPort.connect(address));

        this.hostConnection = connection;
        connection.send(this.createMessage(MessageType.GREETING, output -> {
            output.writeShort(PROTOCOL_VERSION);
            this.identity.write(output);
            output.writeUTF(this.localName);
        }));

        return connection;
    }

    /**
     * Ends the join: the lobby is refused or closed, and later polls do nothing.
     */
    private void fail(@NotNull LobbyFailure ended) {
        LobbyConnection<A> connection = this.hostConnection;

        this.failure = ended;
        this.state   = ended.getKind() == LobbyFailureKind.REFUSED ? LobbyState.REFUSED : LobbyState.CLOSED;

        if (connection != null) {
            connection.close();
        }
    }

    /**
     * Checks a joiner's reach of the other members: reports the members it reaches when they change, and leaves the room when an earlier member
     * cannot be reached (the later member of a pair that cannot connect leaves).
     */
    private void pollChannels(@NotNull LobbyConnection<A> connection) throws IOException {
        LockstepPeer local = this.localPeer;

        if (local == null) {
            return;
        }

        Set<LockstepPeer> open = new HashSet<>();

        open.add(this.getPeer(HOST_PEER_NUMBER));

        for (Map.Entry<LockstepPeer, A> entry : this.meshAddresses.entrySet()) {
            Reachability reachability = this.network.getReachability().getReachability(entry.getValue());

            if (reachability == Reachability.REACHABLE) {
                open.add(entry.getKey());
            } else if (reachability == Reachability.UNREACHABLE && entry.getKey().getNumber() < local.getNumber()) {
                LobbyMember member = this.findMember(entry.getKey());

                this.fail(new LobbyFailure(LobbyFailureKind.MEMBER_UNREACHABLE, null, null,
                                           member == null ? entry.getKey().toString() : member.getName()));

                return;
            }
        }

        if (!this.channelsReported || !open.equals(this.reportedChannels)) {
            List<LockstepPeer> reported = List.copyOf(open);

            this.reportedChannels = open;
            this.channelsReported = true;
            connection.send(this.createMessage(MessageType.CHANNELS, output -> {
                output.writeByte(reported.size());

                for (LockstepPeer peer : reported) {
                    output.writeShort(peer.getNumber());
                }
            }));
        }
    }

    private void handleHostMessage(@NotNull LobbyConnection<A> connection, byte @NotNull [] message) throws IOException {
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(message));
        MessageType type = MessageType.find(input.readUnsignedByte());

        if (type == MessageType.WELCOME && this.state == LobbyState.JOINING) {
            this.localPeer = this.getPeer(input.readUnsignedShort());
            this.state     = LobbyState.OPEN;
        } else if (type == MessageType.REFUSAL && this.state == LobbyState.JOINING) {
            JoinRefusal refused = JoinRefusal.find(input.readUnsignedByte());
            SessionIdentity hostIdentity;

            try {
                hostIdentity = SessionIdentity.read(input);
            } catch (IOException exception) {
                hostIdentity = null;
            }

            this.fail(new LobbyFailure(LobbyFailureKind.REFUSED, refused, hostIdentity, null));
        } else if (type == MessageType.MEMBERS && this.state == LobbyState.OPEN) {
            int count = input.readUnsignedByte();

            this.members.clear();

            for (int index = 0; index < count; index++) {
                LockstepPeer peer = this.getPeer(input.readUnsignedShort());
                String name = input.readUTF();
                int slotIndex = input.readShort();
                Faction faction = this.codec.readFaction(input);
                boolean ready = input.readBoolean();
                int mapStateCode = input.readUnsignedByte();
                LobbyMapState mapState = LobbyMapState.find(mapStateCode);

                if (mapState == null) {
                    throw Exceptions.newIOException("Invalid map state of {0}: {1}", name, mapStateCode);
                }

                this.members.add(new LobbyMember(peer, name, slotIndex, faction, ready, mapState));
            }
        } else if (type == MessageType.ROOM && this.state == LobbyState.OPEN) {
            MapReference roomMap = this.codec.readMap(input);

            this.map = roomMap;
            connection.send(this.createMapState(roomMap, this.maps.hasMap(roomMap)));
        } else if (type == MessageType.MAP_CONTENTS && this.state == LobbyState.OPEN) {
            this.receiveMap(connection, input);
        } else if (type == MessageType.START && this.state == LobbyState.OPEN) {
            this.start = this.readStart(connection, input);
            this.state = LobbyState.STARTED;
        } else if (type == MessageType.PARTICIPANTS && this.state == LobbyState.OPEN) {
            this.readParticipants(input);
        }
    }

    /**
     * Takes the network addresses of the room's members: connects every other member (the mesh) and disconnects the ones no longer in the room.
     */
    private void readParticipants(@NotNull DataInputStream input) throws IOException {
        PeerReachability<A> reachability = this.network.getReachability();
        int count = input.readUnsignedByte();
        Map<LockstepPeer, A> listed = new LinkedHashMap<>();

        for (int index = 0; index < count; index++) {
            LockstepPeer peer = this.getPeer(input.readUnsignedShort());
            A address = this.network.getAddressCodec().read(input);

            if (peer.getNumber() != HOST_PEER_NUMBER && peer != this.localPeer && !address.equals(this.network.getLocalAddress())) {
                listed.put(peer, address);
            }
        }

        for (Map.Entry<LockstepPeer, A> entry : List.copyOf(this.meshAddresses.entrySet())) {
            if (!entry.getValue().equals(listed.get(entry.getKey()))) {
                reachability.disconnect(entry.getValue());
                this.meshAddresses.remove(entry.getKey());
            }
        }

        for (Map.Entry<LockstepPeer, A> entry : listed.entrySet()) {
            if (!this.meshAddresses.containsKey(entry.getKey())) {
                reachability.connect(entry.getValue());
                this.meshAddresses.put(entry.getKey(), entry.getValue());
            }
        }
    }

    private byte @NotNull [] createMapState(@NotNull MapReference answered, boolean present) throws IOException {
        return this.createMessage(MessageType.MAP_STATE, output -> {
            this.codec.writeMap(answered, output);
            output.writeBoolean(present);
        });
    }

    /**
     * Takes the contents of the room's map at a joiner: keeps them if their digest is the map's and answers whether it has the map now.
     */
    private void receiveMap(@NotNull LobbyConnection<A> connection, @NotNull DataInputStream input) throws IOException {
        MapReference sent = this.codec.readMap(input);
        int length = input.readInt();
        MapReference roomMap = this.map;

        if (length < 0 || length > MAXIMUM_MAP_LENGTH) {
            throw Exceptions.newIOException("Invalid length of the map {0}: {1}", sent.getName(), length);
        }

        byte[] contents = new byte[length];

        input.readFully(contents);

        if (roomMap == null || !roomMap.isSameMap(sent)) {
            return;
        }

        boolean present = this.maps.hasMap(roomMap);

        if (!present && MapReference.create(roomMap.getName(), contents).isSameMap(roomMap)) {
            // A map that cannot be stored stays missing: the joiner answers so and the host cannot start.
            try {
                this.maps.addMap(roomMap, contents);
                present = true;
            } catch (IOException exception) {
                LOGGER.exception(LogLevel.WARNING, exception, "LOBBY: the map {0} cannot be stored.", roomMap.getName());
            }
        }

        connection.send(this.createMapState(roomMap, present));
    }

    private @NotNull NetworkGameStart<A> readStart(@NotNull LobbyConnection<A> connection, @NotNull DataInputStream input) throws IOException {
        int sessionId = input.readInt();
        SessionRules rules = readRules(input);
        int count = input.readUnsignedByte();
        List<PeerRoute<A>> routes = new ArrayList<>(count);
        LockstepPeer local = this.localPeer;

        for (int index = 0; index < count; index++) {
            LockstepPeer peer = this.getPeer(input.readUnsignedShort());
            A address = this.network.getAddressCodec().read(input);

            // The host is reached at the address this machine joined, whatever address it names for itself.
            routes.add(new PeerRoute<>(peer, peer.getNumber() == HOST_PEER_NUMBER ? connection.getRemote() : address));
        }

        byte[] setupBytes = new byte[input.readInt()];

        input.readFully(setupBytes);

        GameSetup setup = this.codec.read(new DataInputStream(new ByteArrayInputStream(setupBytes)));
        List<LobbyMember> started = new ArrayList<>(count);

        for (PeerRoute<A> route : routes) {
            LobbyMember member = this.findMember(route.getPeer());

            if (member == null) {
                throw Exceptions.newIOException("The start names {0}, who is no member.", route.getPeer());
            }

            started.add(member);
        }

        if (local == null) {
            throw Exceptions.newIOException("The start came before the welcome.");
        }

        return new NetworkGameStart<>(sessionId, rules, setup, started, routes, local);
    }

    private @Nullable LockstepPeer findPeer(int number) {
        for (LockstepPeer peer : this.peers) {
            if (peer.getNumber() == number) {
                return peer;
            }
        }

        return null;
    }

    private @Nullable LobbyMember findMember(@NotNull LockstepPeer peer) {
        for (LobbyMember member : this.members) {
            if (member.getPeer() == peer) {
                return member;
            }
        }

        return null;
    }

    /**
     * Closes the lobby: every connection (the other ends are told) and the lobby port; before the start, the peers this machine connected are
     * disconnected. Closing a joiner's lobby before the start leaves the room. A port that cannot be closed is logged and ignored.
     */
    @Override
    public void close() {
        PeerReachability<A> reachability = this.network.getReachability();
        LobbyConnection<A> connection = this.hostConnection;
        A joinedHost = this.hostAddress;
        boolean started = this.state == LobbyState.STARTED;
        List<IgnoreException.Callback> closers = new ArrayList<>();

        for (Joiner<A> joiner : this.joiners) {
            closers.add(joiner.connection::close);

            if (!started) {
                closers.add(() -> reachability.disconnect(joiner.connection.getRemote()));
            }
        }

        if (!started) {
            for (A address : this.meshAddresses.values()) {
                closers.add(() -> reachability.disconnect(address));
            }
        }

        if (connection != null) {
            closers.add(connection::close);
        }

        if (joinedHost != null && !started) {
            closers.add(() -> reachability.disconnect(joinedHost));
        }

        closers.add(this.lobbyPort::close);

        IgnoreException.execute(
                closers.toArray(IgnoreException.Callback[]::new)
        );
    }
}
