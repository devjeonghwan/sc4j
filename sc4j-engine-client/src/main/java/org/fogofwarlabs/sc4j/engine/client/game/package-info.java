/**
 * Holds the engine default in-game screen and the client helpers of a running game: the
 * {@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen} shows a headless {@link org.fogofwarlabs.sc4j.engine.session.GameSession}
 * through its read-only view with the engine world view and HUD. The {@link org.fogofwarlabs.sc4j.engine.client.game.SimulationWatchdog}
 * reports a simulation tick that does not return, the {@link org.fogofwarlabs.sc4j.engine.client.game.ReplayAutosave} writes a live game's
 * replay at its end or while a tick stalls, and {@link org.fogofwarlabs.sc4j.engine.client.game.GameTimeUtils} formats game times.
 */
package org.fogofwarlabs.sc4j.engine.client.game;
