/**
 * Defines the room directory of a network: a host publishes its game room
 * ({@link org.fogofwarlabs.sc4j.engine.net.discovery.RoomDescription}, {@link org.fogofwarlabs.sc4j.engine.net.discovery.PublishedRoom}), a
 * client searches the rooms of its mod ({@link org.fogofwarlabs.sc4j.engine.net.discovery.RoomSearch},
 * {@link org.fogofwarlabs.sc4j.engine.net.discovery.FoundRoom}) and joins one ({@link org.fogofwarlabs.sc4j.engine.net.discovery.RoomJoin}),
 * the same types on every network ({@link org.fogofwarlabs.sc4j.engine.net.discovery.RoomDirectory}); the directory of a local network
 * queries the broadcast addresses on the discovery port ({@link org.fogofwarlabs.sc4j.engine.net.discovery.LanRoomDirectory}).
 */
package org.fogofwarlabs.sc4j.engine.net.discovery;
