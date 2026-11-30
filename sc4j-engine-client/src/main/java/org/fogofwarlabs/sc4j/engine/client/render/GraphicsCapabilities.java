package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.Set;

/**
 * Holds the limits of a {@link GraphicsDevice}: the largest texture and viewport, the color targets a pass writes at once, the texture
 * formats it takes and a description of the device for logs.
 */
public final class GraphicsCapabilities {
    private final @NotNull String description;
    private final int maximumTextureSize;
    private final int maximumViewportWidth;
    private final int maximumViewportHeight;
    private final int maximumColorTargets;
    private final @NotNull Set<TextureFormat> formats;

    /**
     * Creates a {@link GraphicsCapabilities} instance.
     *
     * @param description           the device's name and version for logs
     * @param maximumTextureSize    the largest width and height of a texture in texels
     * @param maximumViewportWidth  the largest viewport width in pixels
     * @param maximumViewportHeight the largest viewport height in pixels
     * @param maximumColorTargets   the color targets a pass writes at once
     * @param formats               the formats textures may have, copied
     */
    public GraphicsCapabilities(@NotNull String description, int maximumTextureSize, int maximumViewportWidth, int maximumViewportHeight,
                                int maximumColorTargets, @NotNull Set<TextureFormat> formats) {
        this.description           = description;
        this.maximumTextureSize    = maximumTextureSize;
        this.maximumViewportWidth  = maximumViewportWidth;
        this.maximumViewportHeight = maximumViewportHeight;
        this.maximumColorTargets   = maximumColorTargets;
        this.formats               = formats.isEmpty() ? EnumSet.noneOf(TextureFormat.class) : EnumSet.copyOf(formats);
    }

    /**
     * @return the device's name and version for logs
     */
    public @NotNull String getDescription() {
        return this.description;
    }

    /**
     * @return the largest width and height of a texture in texels
     */
    public int getMaximumTextureSize() {
        return this.maximumTextureSize;
    }

    /**
     * @return the largest viewport width in pixels
     */
    public int getMaximumViewportWidth() {
        return this.maximumViewportWidth;
    }

    /**
     * @return the largest viewport height in pixels
     */
    public int getMaximumViewportHeight() {
        return this.maximumViewportHeight;
    }

    /**
     * @return the color targets a pass writes at once, at most {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     */
    public int getMaximumColorTargets() {
        return this.maximumColorTargets;
    }

    /**
     * Returns whether textures may have a format, for example a block compressed one.
     *
     * @param format the format
     * @return {@code true} if the device creates textures of the format, {@code false} otherwise
     */
    public boolean isSupported(@NotNull TextureFormat format) {
        return this.formats.contains(format);
    }
}
