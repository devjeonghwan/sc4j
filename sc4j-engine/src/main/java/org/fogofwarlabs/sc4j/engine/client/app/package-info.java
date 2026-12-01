/**
 * Runs the client of a mod: the engine's {@link org.fogofwarlabs.sc4j.engine.client.app.ClientShell} opens the window and the devices from
 * the run's engine settings, starts the mod's first scene ({@link org.fogofwarlabs.sc4j.engine.client.app.ClientFactory}) on a
 * {@link org.fogofwarlabs.sc4j.engine.client.app.SceneClient} and runs its main loop (input, scene update, drawing). Scenes reach the window's
 * display mode, size, vertical sync and frame limit through the client's {@link org.fogofwarlabs.sc4j.engine.client.app.ClientDisplay}.
 * Scenes of such a client are {@link org.fogofwarlabs.sc4j.engine.client.app.ClientScene}s; the engine default scene of stored games
 * ({@link org.fogofwarlabs.sc4j.engine.client.app.GameFileListScene}) lists the replays or saved games a mod's registered formats read.
 */
package org.fogofwarlabs.sc4j.engine.client.app;
