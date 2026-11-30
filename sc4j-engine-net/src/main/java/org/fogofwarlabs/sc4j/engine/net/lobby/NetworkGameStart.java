package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.net.*;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkLockstepTransport;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkOverlay;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkParticipant;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkPeer;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds a network game as its lobby started it, the same on every machine: the session id, the turn timing, the rules of a tick-stamped game
 * (none for a turn-based game), the game setup (with its seed), the members with their slots, and every participant's game address in
 * execution order (peer number order): the address of its UDP endpoint on a local network, or its Beacon.Link participant over Beacon.Link.
 * It creates this machine's transport (the engine's lockstep transport over UDP or over the overlay, with {@link TurnDelivery#REDUNDANT} for a
 * tick-stamped game) and network session ({@link #createNetworkSession}); the mod creates the game from the setup.
 */
public final class NetworkGameStart {
    private final int sessionId;
    private final @NotNull TurnSchedule schedule;
    private final @Nullable RollbackSettings rollbackSettings;
    private final @NotNull GameSetup setup;
    private final @NotNull List<@NotNull LobbyMember> members;
    private final @NotNull List<@NotNull PeerAddress> addresses;
    private final @NotNull List<@NotNull LinkPeer> linkPeers;
    private final @NotNull LockstepPeer localPeer;

    /**
     * Creates a {@link NetworkGameStart} instance.
     *
     * @param sessionId        the session id of the game's transport
     * @param schedule         the turn timing
     * @param rollbackSettings the rules of a tick-stamped game, or {@code null} for a turn-based game
     * @param setup            the game setup
     * @param members          the members in peer number order; copied
     * @param addresses        the participants' UDP game addresses in the members' order, empty over Beacon.Link; copied
     * @param linkPeers        the participants' Beacon.Link participants in the members' order, empty on a local network; copied
     * @param localPeer        the local participant
     */
    NetworkGameStart(int sessionId, @NotNull TurnSchedule schedule, @Nullable RollbackSettings rollbackSettings, @NotNull GameSetup setup,
                     @NotNull List<@NotNull LobbyMember> members,
                     @NotNull List<@NotNull PeerAddress> addresses, @NotNull List<@NotNull LinkPeer> linkPeers, @NotNull LockstepPeer localPeer) {
        this.sessionId        = sessionId;
        this.schedule         = schedule;
        this.rollbackSettings = rollbackSettings;
        this.setup            = setup;
        this.members          = List.copyOf(members);
        this.addresses        = List.copyOf(addresses);
        this.linkPeers        = List.copyOf(linkPeers);
        this.localPeer        = localPeer;
    }

    /**
     * @return the session id of the game's transport
     */
    public int getSessionId() {
        return this.sessionId;
    }

    /**
     * @return the turn timing
     */
    public @NotNull TurnSchedule getSchedule() {
        return this.schedule;
    }

    /**
     * @return the rules of a tick-stamped game, or {@code null} for a turn-based game
     */
    public @Nullable RollbackSettings getRollbackSettings() {
        return this.rollbackSettings;
    }

    /**
     * @return the transport delivery of the game: {@link TurnDelivery#REDUNDANT} for a tick-stamped game, {@link TurnDelivery#RESEND} otherwise
     */
    public @NotNull TurnDelivery getDelivery() {
        return this.rollbackSettings != null ? TurnDelivery.REDUNDANT : TurnDelivery.RESEND;
    }

    /**
     * @return the game setup, the seed included
     */
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the members in peer number order
     */
    public @NotNull List<@NotNull LobbyMember> getMembers() {
        return this.members;
    }

    /**
     * @return the participants' UDP game addresses in execution order, empty for a game over Beacon.Link
     */
    public @NotNull List<@NotNull PeerAddress> getAddresses() {
        return this.addresses;
    }

    /**
     * @return the participants' Beacon.Link participants in execution order, empty for a game on a local network
     */
    public @NotNull List<@NotNull LinkPeer> getLinkPeers() {
        return this.linkPeers;
    }

    /**
     * @return {@code true} if the game runs over Beacon.Link, {@code false} otherwise (it runs on a local network)
     */
    public boolean isOverBeaconLink() {
        return !this.linkPeers.isEmpty();
    }

    /**
     * @return the local participant
     */
    public @NotNull LockstepPeer getLocalPeer() {
        return this.localPeer;
    }


    /**
     * Creates this machine's UDP transport of the game.
     *
     * @param endpoint the local datagram endpoint at the game port this machine announced in the lobby
     * @param clock    the clock of the resends and timeouts
     * @param timeouts the timing
     * @return the created {@link UdpLockstepTransport} instance
     * @throws IllegalStateException if the game runs over Beacon.Link
     */
    public @NotNull UdpLockstepTransport createTransport(@NotNull DatagramEndpoint endpoint, @NotNull NetworkClock clock,
                                                         @NotNull TransportTimeouts timeouts) {
        if (this.isOverBeaconLink()) {
            throw Exceptions.newIllegalStateException("The game runs over Beacon.Link, not over UDP.");
        }

        return new UdpLockstepTransport(endpoint, clock, timeouts, this.getDelivery(), this.sessionId, this.addresses, this.localPeer);
    }

    /**
     * Creates this machine's transport of a game over Beacon.Link, which keeps the other participants in the overlay until it reports their
     * departure ({@link LinkOverlay#keepParticipant}).
     *
     * @param overlay  the overlay of this machine's Beacon.Link session
     * @param port     this machine's game port of the overlay ({@link LinkOverlay#GAME_PORT})
     * @param clock    the clock of the resends and timeouts
     * @param timeouts the timing
     * @return the created {@link LinkLockstepTransport} instance
     * @throws IllegalStateException if the game runs on a local network, the overlay is closed or the session holds the most channels it allows
     */
    public @NotNull LinkLockstepTransport createTransport(@NotNull LinkOverlay overlay, @NotNull DatagramLink<@NotNull LinkParticipant> port,
                                                          @NotNull NetworkClock clock, @NotNull TransportTimeouts timeouts) {
        if (!this.isOverBeaconLink()) {
            throw Exceptions.newIllegalStateException("The game runs on a local network, not over Beacon.Link.");
        }

        return new LinkLockstepTransport(overlay, port, clock, timeouts, this.getDelivery(), this.sessionId, this.linkPeers, this.localPeer);
    }

    /**
     * Creates this machine's lockstep session of the game, bound to the game: each member plays the game's player of its slot, an observer
     * none.
     *
     * @param game              this machine's game, created from the setup
     * @param transport         this machine's transport ({@link #createTransport})
     * @param commands          the command types of the game by id
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them
     * @return the created {@link LockstepSession} instance
     */
    public @NotNull LockstepSession createSession(@NotNull Game game, @NotNull LockstepTransport transport,
                                                  @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                  @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        return new LockstepSession(game, transport, commands, this.localPeer, this.createPeerPlayers(game), this.schedule, desyncListener,
                                   departureListener);
    }

    /**
     * Creates this machine's tick-stamped session of the game under the start's rules, bound to the game: each member plays the game's player
     * of its slot, an observer none.
     *
     * @param game              this machine's game, created from the setup
     * @param transport         this machine's transport ({@link #createTransport}), of {@link TurnDelivery#REDUNDANT}
     * @param commands          the command types of the game by id
     * @param policy            the choice of the local delay and mode
     * @param prediction        the prediction of the missing remote inputs
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them
     * @return the created {@link RollbackSession} instance
     * @throws IllegalStateException if the game is turn-based
     */
    public @NotNull RollbackSession createRollbackSession(@NotNull Game game, @NotNull TickInputTransport transport,
                                                          @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                          @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                                                          @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        RollbackSettings settings = this.rollbackSettings;

        if (settings == null) {
            throw Exceptions.newIllegalStateException("The game is turn-based, not tick-stamped.");
        }

        return new RollbackSession(game, transport, commands, this.localPeer, this.createPeerPlayers(game), settings, policy, prediction,
                                   desyncListener, departureListener);
    }

    /**
     * Creates this machine's session of the game as the start says: a tick-stamped {@link RollbackSession} with the engine default policy
     * ({@link AdaptiveDelayPolicy}) and prediction ({@link InputPrediction#NO_COMMANDS}) under the start's rules, or a turn-based
     * {@link LockstepSession}.
     *
     * @param game              this machine's game, created from the setup
     * @param transport         this machine's transport ({@link #createTransport})
     * @param commands          the command types of the game by id
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them
     * @return the created session
     */
    public @NotNull NetworkSession createNetworkSession(@NotNull Game game, @NotNull TickInputTransport transport,
                                                        @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                        @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        if (this.rollbackSettings == null) {
            return this.createSession(game, transport, commands, desyncListener, departureListener);
        }

        return this.createRollbackSession(game, transport, commands, new AdaptiveDelayPolicy(), InputPrediction.NO_COMMANDS, desyncListener,
                                          departureListener);
    }

    private @NotNull List<@Nullable Player> createPeerPlayers(@NotNull Game game) {
        int peerCount = this.members.getLast().getPeer().getNumber() + 1;
        List<Player> peerPlayers = new ArrayList<>(Collections.nCopies(peerCount, (Player) null));

        for (LobbyMember member : this.members) {
            if (!member.isObserver()) {
                peerPlayers.set(member.getPeer().getNumber(), game.getPlayer(member.getSlotIndex()));
            }
        }

        return peerPlayers;
    }
}
