/**
 * Holds the engine's default parts of the Beacon.Link community screens, so a game built only on the engine gets the same channels, chat,
 * friends and room list as any mod: the room list filter ({@link org.fogofwarlabs.sc4j.engine.client.community.RoomFilter}). The chat log and
 * the table of players, channels or rooms with latency bars are widgets of the UI toolkit
 * ({@link org.fogofwarlabs.sc4j.engine.client.ui.ChatLogBox}, {@link org.fogofwarlabs.sc4j.engine.client.ui.TableBox}); the channel chat is
 * in {@link org.fogofwarlabs.sc4j.beaconlink.chat}. A mod with its own look keeps its drawing and uses the headless parts.
 */
package org.fogofwarlabs.sc4j.engine.client.community;
