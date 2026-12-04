package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the place of a HUD part that the game's own renderer draws, beside the parts the engine widgets draw: the widget of such a part
 * ({@link HudPart#getWidget}). The HUD layer places it through its {@link HudLayout}, finds it under the pointer and keeps the presses on it
 * from the world like the other parts ({@link #isSolid}), but it draws nothing on the canvas. The game's renderer reads where to draw the part
 * from its bounds in the logical units of the HUD ({@link #getLeft}, {@link #getTop}, {@link #getWidth}, {@link #getHeight}) and whether to
 * draw it from {@link #isShown}, after the screen's layout step ({@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen#layOut}); a game
 * takes the pointer events on it in its own input route, before the screen's HUD step.
 * <p>
 * The area takes the points its {@link HudHitShape} takes ({@link #contains}), by default its whole rectangle ({@link HudHitShape#RECTANGLE}):
 * the HUD finds it, keeps presses from the world and counts the pointer as over the HUD only there. A part whose art has transparent parts or
 * reaches past the area's bounds gives its area the shape of the art.
 */
public final class HudArea extends Widget {
    private final @NotNull HudHitShape hitShape;

    /**
     * Creates a {@link HudArea} instance with an empty rectangle at the origin that takes the points of its rectangle
     * ({@link HudHitShape#RECTANGLE}), shown until the layout hides it.
     */
    public HudArea() {
        this(HudHitShape.RECTANGLE);
    }

    /**
     * Creates a {@link HudArea} instance with an empty rectangle at the origin that takes the points of a hit shape, shown until the layout
     * hides it.
     *
     * @param hitShape the hit test of the area
     */
    public HudArea(@NotNull HudHitShape hitShape) {
        this.hitShape = hitShape;
    }

    /**
     * @return the hit test of the area
     */
    public @NotNull HudHitShape getHitShape() {
        return this.hitShape;
    }

    /**
     * @return {@code true} always: every press the area takes belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }


    /**
     * Checks whether a point is on the area: whether its hit shape takes the point, which may lie outside the area's bounds.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the hit shape takes the point, {@code false} otherwise
     */
    @Override
    public boolean contains(float x, float y) {
        return this.hitShape.contains(this, x, y);
    }

    /**
     * Draws the widget itself: nothing, the game's renderer draws the part.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        // The game's renderer draws the part.
    }
}
