package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.TargetPicker;

/**
 * Fills the minimap role of a HUD: shows the whole map, moves the camera and, as a {@link TargetPicker}, gives the map position under a point of
 * its widget, so that commands issued on it target the map. The game screen moves its time on at every update and picks targets on it before the
 * world; the layout sizes it at the map's aspect. The engine default is the {@link Minimap}, which outlines the camera's shown area, the part of the
 * screen free of the HUD.
 */
public interface MinimapDisplay extends HudPart, TargetPicker {
    /**
     * @return the width-to-height ratio of the map as the minimap shows it, positive, which the layout keeps
     */
    float getMapAspect();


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
