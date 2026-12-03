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
 */
public final class HudArea extends Widget {
    /**
     * Creates a {@link HudArea} instance with an empty rectangle at the origin, shown until the layout hides it.
     */
    public HudArea() {
    }

    /**
     * @return {@code true} always: every press on the area belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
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
