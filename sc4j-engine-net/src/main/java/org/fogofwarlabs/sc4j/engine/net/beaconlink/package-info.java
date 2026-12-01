/**
 * Defines what a mod sees of Beacon.Link, the network of nodes that anyone runs: a session that registers at the nodes of the run's command
 * line and learns the observed address ({@link org.fogofwarlabs.sc4j.engine.net.beaconlink.BeaconLinkSession}), rooms the mod publishes
 * ({@link org.fogofwarlabs.sc4j.engine.net.beaconlink.HostedRoom}) and room searches in the topic of the run's mod, which tell the joinable
 * rooms of the run's session identity from the rooms of the mod's other versions ({@link org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkRoomSearch})
 * with the estimated round trip time to each host ({@link org.fogofwarlabs.sc4j.engine.net.LatencyEstimate}), all on the room directory types
 * of every network ({@link org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkRoomDirectory}), and channels to
 * other participants ({@link org.fogofwarlabs.sc4j.engine.net.beaconlink.ParticipantChannel}): to a room's host when joining a room (the host
 * checks the engine version and the session identity), or to another participant, directly or through a third participant, and the overlay over
 * those channels ({@link org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkOverlay}), which the game network of a session
 * ({@link org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkNetwork}) offers to the engine's lobby, lockstep transport and transfer of payloads,
 * the same protocols as on a local network. Failures are values a client shows by their translation keys. A session's community part
 * (presence, chat channels shared by every mod, whispers, friends) is in the subpackage {@code community}. The runtime gives a mod the implementation of
 * {@link org.fogofwarlabs.sc4j.engine.net.beaconlink.BeaconLink} in the services of a mod run ({@code ModServices#findBeaconLink()});
 * the engine holds no network implementation of it.
 * <p>
 * A session is driven by its owner's thread: {@link org.fogofwarlabs.sc4j.engine.net.beaconlink.BeaconLinkSession#poll()} receives the
 * waiting datagrams, resends and times out requests, refreshes registrations and rooms, and carries out the channels' work. Nodes carry no
 * game traffic: they relay the signed signals that open a channel, and the channel's datagrams go between the participants.
 */
package org.fogofwarlabs.sc4j.engine.net.beaconlink;
