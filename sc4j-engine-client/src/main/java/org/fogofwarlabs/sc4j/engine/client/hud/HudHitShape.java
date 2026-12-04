package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Decides which points a {@link HudArea} takes: the area's hit test. The HUD layer asks it whether the area is the solid widget at a point
 * ({@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayer#findSolidAt}): whether the HUD keeps a press, a release or a drop there and whether
 * the point is over the HUD. The game screen's HUD step, cursor resolver and target picker follow it the same way. A game supplies one for a
 * part whose art is not a solid rectangle: art with transparent parts, tested against its alpha, or art that reaches past the rectangle the
 * {@link HudLayout} gives the area, for example above the console strip whose height the layout keeps from the world. The default is
 * {@link #RECTANGLE}.
 */
@FunctionalInterface
public interface HudHitShape {
    /**
     * The solid rectangle: every point inside the area's bounds.
     */
    @NotNull HudHitShape RECTANGLE = (area, x, y) -> x >= 0 && y >= 0 && x < area.getWidth() && y < area.getHeight();

    /**
     * Checks whether the area takes a point. The point may lie outside the area's bounds, so art that reaches past them takes the pointer there.
     *
     * @param area the area, whose bounds give the point's origin
     * @param x    the x relative to the area's left edge
     * @param y    the y relative to the area's top edge
     * @return {@code true} if the area takes the point, {@code false} otherwise
     */
    boolean contains(@NotNull HudArea area, float x, float y);
}
