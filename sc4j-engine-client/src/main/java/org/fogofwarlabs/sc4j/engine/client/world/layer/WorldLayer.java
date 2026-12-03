package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Draws one layer of the world view (terrain, sprites, overlays, fog), in the order its {@link WorldView} holds the layers. A layer whose colours
 * come from the screen's theme takes it through {@link #setTheme}.
 */
@FunctionalInterface
public interface WorldLayer {
    /**
     * Sets the theme the layer takes its colours from, for example the theme of the local player's faction. The default takes none.
     *
     * @param theme the theme
     */
    default void setTheme(@NotNull Theme theme) {
    }


    /**
     * Draws the layer for a frame.
     *
     * @param viewport the frame's viewport
     * @throws IOException if a resource the layer draws cannot be read
     */
    void draw(@NotNull ViewTransform viewport) throws IOException;
}
