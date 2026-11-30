package org.fogofwarlabs.sc4j.engine.net;

import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;

/**
 * Connects this machine with the other machines of a game: one datagram link shared by port ({@link DatagramPorts}), the wire form of the
 * network's addresses ({@link AddressCodec}) and whether a peer can be reached ({@link PeerReachability}). Every protocol of a network game
 * runs on its own port: the lobby ({@value #LOBBY_PORT}), the lockstep transport ({@value #GAME_PORT}), the transfer of payloads
 * ({@value #TRANSFER_PORT}) and a room discovery of its own ({@value #DISCOVERY_PORT}); the ports below {@value #FIRST_MOD_PORT} are the
 * engine's, a mod's own protocols use the ports from {@value #FIRST_MOD_PORT} to {@value DatagramPorts#MAXIMUM_PORT}. The engine runs the same
 * protocols on every network: a local network ({@code engine.net.udp.LanNetwork}, one UDP socket) and Beacon.Link
 * ({@code engine.net.beaconlink.LinkNetwork}, the participants of an overlay).
 * <p>
 * A network is not thread-safe: its owner polls it ({@link #poll()}) on the thread that runs its protocols, and closes it.
 *
 * @param <A> the type of the network's addresses
 */
public interface GameNetwork<A> extends Closeable {
    /**
     * The port of the engine's network lobby.
     */
    int LOBBY_PORT = 1;
    /**
     * The port of the engine's lockstep transport.
     */
    int GAME_PORT = 2;
    /**
     * The port of the engine's transfer of payloads.
     */
    int TRANSFER_PORT = 3;
    /**
     * The port of the room discovery of a network that finds rooms itself.
     */
    int DISCOVERY_PORT = 4;
    /**
     * The first port for a mod's own protocols; the ports below it are the engine's.
     */
    int FIRST_MOD_PORT = 0x10;

    /**
     * @return this machine's address on the network
     */
    @NotNull A getLocalAddress();

    /**
     * @return the wire form of the network's addresses
     */
    @NotNull AddressCodec<A> getAddressCodec();

    /**
     * @return whether the peers can be reached, and the connections to them
     */
    @NotNull PeerReachability<A> getReachability();

    /**
     * @return the longest datagram a port carries, in bytes
     */
    int getMaximumDatagramLength();


    /**
     * Opens a port of the network: the returned link sends and receives the datagrams of the port. Closing the link closes the port.
     *
     * @param port the port number, {@code 0} to {@value DatagramPorts#MAXIMUM_PORT}
     * @return the port's link
     * @throws IllegalArgumentException if the port number is out of range
     * @throws IllegalStateException    if the port is open already or the network is closed
     */
    @NotNull DatagramLink<A> openPort(int port);

    /**
     * Carries out the network's own work between the protocols' polls: a network over connections maintains them. A network of plain
     * sockets does nothing.
     *
     * @throws IOException if the network fails
     */
    void poll() throws IOException;

    /**
     * Closes the network: its ports and its link. Calling it again does nothing.
     */
    @Override
    void close();
}
