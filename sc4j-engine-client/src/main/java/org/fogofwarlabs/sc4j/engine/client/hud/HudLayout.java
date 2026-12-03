package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Places the parts of a {@link HudLayer} on the screen, whatever parts fill the roles: the bounds of each part's widget (console plate, resource
 * display, minimap, selection display, the queue region and the part it hosts, command display, message display), what the minimap needs to know
 * of the layout ({@link MinimapDisplay#setViewInsets}), the command display's grid, and the rows of the world the HUD leaves free
 * ({@link HudLayer#setViewArea}). The engine default is {@link StandardHudLayout}; a game supplies its own layout ({@link HudLayer#setHudLayout})
 * for its own arrangement, and hides a part it does not use. The layer gives the command display the layout's grid when the layout or the
 * display is set, so the display's cell count is known before the first layout.
 */
public interface HudLayout {
    /**
     * @return the number of button columns of the command display, positive
     */
    int getCommandColumns();

    /**
     * @return the number of button rows of the command display, positive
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
