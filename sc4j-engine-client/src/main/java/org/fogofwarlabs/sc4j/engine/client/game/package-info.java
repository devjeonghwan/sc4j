/**
 * Holds the engine default in-game screen and the client helpers of a running game: the
 * {@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen} shows a headless {@link org.fogofwarlabs.sc4j.engine.session.GameSession}
 * through its read-only view as a composition root over small parts: the camera driver, the
 * {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenSelection}, the command issuer, the world view, the HUD layer, the
 * {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenNotices} of the HUD listener, the input route
 * ({@link org.fogofwarlabs.sc4j.engine.client.game.ScreenInput}) and the {@link org.fogofwarlabs.sc4j.engine.client.game.CursorResolver}.
 */
package org.fogofwarlabs.sc4j.engine.client.game;
