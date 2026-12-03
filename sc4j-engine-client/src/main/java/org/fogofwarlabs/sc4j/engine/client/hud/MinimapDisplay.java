package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.TargetPicker;

/**
 * Fills the minimap role of a HUD: shows the whole map, moves the camera and, as a {@link TargetPicker}, gives the map position under a point of
 * its widget, so that commands issued on it target the map. The game screen moves its time on at every update and picks targets on it before the
 * world; the layout sizes it at the map's aspect and tells it which screen rows the HUD covers. The engine default is the {@link Minimap}.
 */
public interface MinimapDisplay extends HudPart, TargetPicker {
    /**
     * @return the width-to-height ratio of the map as the minimap shows it, positive, which the layout keeps
     */
    float getMapAspect();

    /**
     * Sets the rows at the top and the bottom of the screen that the HUD covers, so that the minimap outlines the part of the screen the world
     * shows.
     *
     * @param topInset    the covered rows at the top of the screen, in screen units
     * @param bottomInset the covered rows at the bottom of the screen, in screen units
     */
    void setViewInsets(float topInset, float bottomInset);


    /**
     * Lets time pass for what the minimap animates, for example its pings.
     *
     * @param milliseconds the time since the last frame
     */
    void update(long milliseconds);

    /**
     * Marks a world position for a while, for example where a unit of the local player is attacked.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @param color  the packed colour {@code 0xRRGGBBAA}
     */
    void addPing(int worldX, int worldY, int color);
}
