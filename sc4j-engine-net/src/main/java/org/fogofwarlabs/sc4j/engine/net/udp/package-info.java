/**
 * Defines the engine's local network: UDP datagram endpoints ({@link org.fogofwarlabs.sc4j.engine.net.udp.DatagramEndpoint},
 * {@link org.fogofwarlabs.sc4j.engine.net.udp.UdpDatagramEndpoint}) and the game network over one socket that the room discovery, the lobby,
 * the lockstep transport and the transfer share by port ({@link org.fogofwarlabs.sc4j.engine.net.udp.LanNetwork}), with the wire form of
 * socket addresses ({@link org.fogofwarlabs.sc4j.engine.net.udp.SocketAddressCodec}).
 */
package org.fogofwarlabs.sc4j.engine.net.udp;
