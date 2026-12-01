package org.fogofwarlabs.sc4j.engine.net.beaconlink;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.net.discovery.*;
import org.fogofwarlabs.sc4j.engine.net.lobby.JoinRefusal;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Lists the game rooms of a Beacon.Link network: the engine's {@link RoomDirectory} of a {@link LinkNetwork}. A published room is a
 * {@link HostedRoom} of the network's session, kept at its nodes; a search lists the rooms of the run's mod topic at the nodes
 * ({@link LinkRoomSearch}); a join opens the channel to the room's host, whose session checks the engine version, the session identity and the
 * password before the channel opens. The directory's poll adds every participant whose join a published room accepted to the overlay, so that
 * the host's lobby receives its greeting on the lobby port; a guest's lobby reads the channel's refusal from the join.
 * <p>
 * The directory is used by the session's thread; the network polls the session.
 */
public final class LinkRoomDirectory implements RoomDirectory<LinkParticipant> {
    /**
     * Holds the join of a room over a channel to its host: the channel's refusal is the join's.
     */
    private static final class ChannelRoomJoin implements RoomJoin<LinkParticipant> {
        private final @NotNull ParticipantChannel channel;
        private final @NotNull String password;

        private ChannelRoomJoin(@NotNull ParticipantChannel channel, @NotNull String password) {
            this.channel  = channel;
            this.password = password;
        }

        /**
         * @return the host's participant
         */
        @Override
        public @NotNull LinkParticipant getHost() {
            return this.channel.getPeer();
        }

        /**
         * @return the password of a private room, empty for a public room
         */
        @Override
        public @NotNull String getPassword() {
            return this.password;
        }

        /**
         * @return why the host's session refused the channel of the join, or {@code null} if it did not
         */
        @Override
        public @Nullable JoinRefusal getRefusal() {
            return this.channel.getJoinRefusal();
        }
    }


    private final @NotNull LinkNetwork network;
    private final @NotNull List<@NotNull HostedRoom> rooms;
    private boolean closed;

    /**
     * Creates a {@link LinkRoomDirectory} instance over a network's session.
     *
     * @param network the network, whose session publishes, searches and joins the rooms; the caller polls and closes it
     */
    public LinkRoomDirectory(@NotNull LinkNetwork network) {
        this.network = network;
        this.rooms   = new ArrayList<>();
        this.closed  = false;
    }


    /**
     * Starts publishing a room at the session's nodes ({@link BeaconLinkSession#publishRoom(RoomDescription, String)}).
     *
     * @param description the room's description; its privacy follows from the password
     * @param password    the password a joiner must prove, empty for a public room
     * @return the published room, a {@link HostedRoom}
     * @throws IllegalArgumentException if a name is longer than the room advertisement allows
     * @throws IllegalStateException    if the directory is closed
     */
    @Override
    public @NotNull HostedRoom publish(@NotNull RoomDescription description, @NotNull String password) {
        this.checkOpen();

        HostedRoom room = this.network.getSession().publishRoom(description, password);

        this.rooms.add(room);

        return room;
    }

    /**
     * Starts a search for the rooms of the run's mod at the session's nodes ({@link BeaconLinkSession#searchRooms()}).
     *
     * @return the search, a {@link LinkRoomSearch}
     * @throws IllegalStateException if the directory is closed
     */
    @Override
    public @NotNull LinkRoomSearch search() {
        this.checkOpen();

        return this.network.getSession().searchRooms();
    }

    /**
     * Joins a room: opens the channel to its host with the join request ({@link BeaconLinkSession#joinRoom(FoundRoom, String)}) and adds the
     * host to the overlay.
     *
     * @param room     the room
     * @param password the password of a private room, ignored for a public room
     * @return the join, whose refusal is the channel's
     * @throws IllegalArgumentException if the room is the session's own
     * @throws IllegalStateException    if the session has a channel to the host already, holds the most channels it allows, or the directory
     *                                  is closed
     */
    @Override
    public @NotNull RoomJoin<LinkParticipant> join(@NotNull FoundRoom<LinkParticipant> room, @NotNull String password) {
        this.checkOpen();

        ParticipantChannel channel = this.network.getSession().joinRoom(room, password);

        this.network.getReachability().connect(channel.getPeer());

        return new ChannelRoomJoin(channel, room.isPrivate() ? password : "");
    }

    /**
     * Adds the participants whose join a published room accepted to the overlay, and forgets the withdrawn rooms.
     */
    @Override
    public void poll() {
        for (HostedRoom room : this.rooms) {
            for (ParticipantChannel accepted = room.acceptChannel(); accepted != null; accepted = room.acceptChannel()) {
                this.network.getReachability().connect(accepted.getPeer());
            }
        }

        this.rooms.removeIf(HostedRoom::isWithdrawn);
    }

    private void checkOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The room directory is closed.");
        }
    }

    /**
     * Withdraws the published rooms; the session stays open. Calling it again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        for (HostedRoom room : this.rooms) {
            room.withdraw();
        }

        this.rooms.clear();
    }
}
