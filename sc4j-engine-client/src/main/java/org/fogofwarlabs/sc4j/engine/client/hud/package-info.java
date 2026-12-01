/**
 * Holds the engine default HUD of an RTS client: the {@link org.fogofwarlabs.sc4j.engine.client.hud.HudLayer}, one
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayer} of toolkit widgets placed by a {@link org.fogofwarlabs.sc4j.engine.client.hud.HudLayout}
 * (the engine default {@link org.fogofwarlabs.sc4j.engine.client.hud.StandardHudLayout}, a game's own in its place): the
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.ResourceBar}, the {@link org.fogofwarlabs.sc4j.engine.client.hud.ConsolePlate}, the
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.Minimap} ({@link org.fogofwarlabs.sc4j.engine.client.hud.MinimapPings}, the look of a
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.MinimapStyle}), the {@link org.fogofwarlabs.sc4j.engine.client.hud.SelectionPanel}, a hosted
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.ProductionQueuePanel} or {@link org.fogofwarlabs.sc4j.engine.client.hud.ReplayPanel}, and the
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandCard} of {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandButton}s from a
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandCardSource} (the engine default
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.StandardCommandCardSource}, offers by the game's rules, hotkeys from
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys}), and the {@link org.fogofwarlabs.sc4j.engine.client.hud.WaitingDialog} layer.
 * Their look is the theme's {@link org.fogofwarlabs.sc4j.engine.client.hud.HudStyles} keys and the skins of the panels; their pictures come from an
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog} by the {@link org.fogofwarlabs.sc4j.engine.client.hud.HudIcons} kinds, their
 * engine texts from the {@link org.fogofwarlabs.sc4j.engine.client.hud.HudText} catalog in the run's locale
 * ({@link org.fogofwarlabs.sc4j.engine.client.hud.HudTexts}). They read the game through a {@link org.fogofwarlabs.sc4j.engine.client.view.GameView},
 * show the verdicts of the game's rules and issue commands through the {@link org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer}.
 */
package org.fogofwarlabs.sc4j.engine.client.hud;
