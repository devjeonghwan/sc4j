/**
 * Defines the foundations of the engine network: datagram links of any address type ({@link org.fogofwarlabs.sc4j.engine.net.DatagramLink},
 * each with its maximum datagram length), the sharing of one link by port ({@link org.fogofwarlabs.sc4j.engine.net.DatagramPorts}), the game
 * network that a game's protocols run on ({@link org.fogofwarlabs.sc4j.engine.net.GameNetwork}: ports, the wire form of its addresses
 * ({@link org.fogofwarlabs.sc4j.engine.net.AddressCodec}) and the reachability of its peers
 * ({@link org.fogofwarlabs.sc4j.engine.net.PeerReachability})), the participants' routes ({@link org.fogofwarlabs.sc4j.engine.net.PeerRoute}),
 * the clock of the timeouts and resends ({@link org.fogofwarlabs.sc4j.engine.net.NetworkClock}), the estimated round trip time to a peer
 * before a channel to it exists ({@link org.fogofwarlabs.sc4j.engine.net.LatencyEstimate}) and the in-memory and delayed links of tests
 * ({@link org.fogofwarlabs.sc4j.engine.net.InMemoryDatagramNetwork}, {@link org.fogofwarlabs.sc4j.engine.net.DelayedDatagramLink}).
 * <p>
 * The layers above are in the subpackages: the local network over one UDP socket ({@code udp}), the reliable stream ({@code reliable}), the
 * lockstep transport ({@code transport}), the transfer of payloads ({@code transfer}), the room directory of every network
 * ({@code discovery}), the room and its lobby ({@code lobby}), the headless network game ({@code game}) and the Beacon.Link network
 * ({@code beaconlink}). Each layer is usable alone: a reliable stream needs only a link, a transport only a link and the reachability of its
 * participants, a lobby only a network.
 * <p>
 * The network is not a simulation package: it reads a clock and the operating system's sockets. What it delivers to the lockstep core does not
 * depend on either.
 */
package org.fogofwarlabs.sc4j.engine.net;
