/**
 * Defines the engine's LAN room discovery on the discovery port of a {@link org.fogofwarlabs.sc4j.engine.net.udp.LanNetwork}: hosts answer
 * queries with their game room (name, members and session identity) and may announce it unasked; clients collect the found rooms with the
 * address of the host's network and their identity mismatch ({@link org.fogofwarlabs.sc4j.engine.net.discovery.LanRoomDiscovery}).
 */
package org.fogofwarlabs.sc4j.engine.net.discovery;
