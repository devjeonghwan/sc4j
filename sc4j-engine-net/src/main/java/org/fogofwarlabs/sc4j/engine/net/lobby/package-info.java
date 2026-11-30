/**
 * Defines the engine's network lobby on a {@link org.fogofwarlabs.sc4j.engine.net.GameNetwork}: joining a hosted room (on a local network at
 * the host's address, over Beacon.Link through a published room), reliable lobby messages on the network's lobby port, a mesh of the members
 * that reach each other, the session identity check with its refusal reasons and the failures of a join as values
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyFailure}), the members with their player slots, factions and ready flags, the room's
 * map checked by name and digest and sent to a member that misses it ({@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps}; by default
 * {@link org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps} over the {@link org.fogofwarlabs.sc4j.engine.net.lobby.MapFolders} of a mod), and the start that hands every machine the same setup, seed,
 * session rules and participant addresses ({@link org.fogofwarlabs.sc4j.engine.net.lobby.NetworkLobby},
 * {@link org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart}).
 */
package org.fogofwarlabs.sc4j.engine.net.lobby;
