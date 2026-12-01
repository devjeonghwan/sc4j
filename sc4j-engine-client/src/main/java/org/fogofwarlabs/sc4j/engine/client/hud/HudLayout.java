package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Places the widgets of a {@link HudLayer} on the screen: the bounds of the resource bar, the console plate, the minimap, the selection panel, the
 * queue region and the command card, the command card's grid, and the rows of the world the HUD leaves free ({@link HudLayer#setViewArea}). The
 * engine default is {@link StandardHudLayout}; a game supplies its own layout ({@link HudLayer#setHudLayout}) for its own arrangement, and hides a
 * widget it does not use. The layer gives the command card the layout's grid when the layout is set, so the card's cell count is known before
 * the first layout.
 */
public interface HudLayout {
    /**
     * @return the number of button columns of the command card, positive
     */
    int getCommandColumns();

    /**
     * @return the number of button rows of the command card, positive
     */
    int getCommandRows();


    /**
     * Lays the HUD out on a screen.
     *
     * @param hud    the HUD layer, already as large as the screen
     * @param width  the logical width of the screen
     * @param height the logical height of the screen
     */
    void layOut(@NotNull HudLayer hud, float width, float height);
}
