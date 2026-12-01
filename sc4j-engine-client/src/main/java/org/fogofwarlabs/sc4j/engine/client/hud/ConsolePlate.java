package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the plate of the bottom console: the box behind the console's panels (minimap, selection panel, command card and a queue panel), seen in
 * the gaps between them, in the theme's {@link HudStyles#CONSOLE} box. A pointer press on the plate belongs to the HUD, not to the world view
 * behind it.
 */
public final class ConsolePlate extends Widget {
    /**
     * Creates a {@link ConsolePlate} instance with an empty rectangle at the origin.
     */
    public ConsolePlate() {
    }

    /**
     * @return {@code true} always: every press on the plate belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }


    /**
     * Draws the widget itself: the console box over its bounds.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(HudStyles.CONSOLE).draw(canvas, x, y, this.getWidth(), this.getHeight());
    }
}
