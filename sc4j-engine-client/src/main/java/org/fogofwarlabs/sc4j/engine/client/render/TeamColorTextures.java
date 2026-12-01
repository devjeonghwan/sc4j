package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Composes team colours into canvas textures, the one team colour rule of every drawer (pictures, unit and projectile sprites): the team colour
 * is mixed into the colour layer by the mask, {@code rgb = mix(rgb, team, mask / 255)}, and a shadow layer shows as black under the picture. A
 * picture or sprite frame is composed once per team colour and uploaded at its first use; the textures stay until {@link #close()}.
 */
public final class TeamColorTextures implements AutoCloseable {
    /**
     * The team colour of a texture that shows no player: a mask, if any, mixes in black.
     */
    public static final int NO_TEAM_COLOR = 0;

    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;
    private static final int BLUE_SHIFT = 0;
    private static final int ALPHA_SHIFT = 24;
    private static final int CHANNEL_MASK = 0xFF;
    private static final int RGB_MASK = 0xFFFFFF;
    private static final int HALF = 2;
    private static final long FRAME_MASK = 0xFFFFFFFFL;
    private static final int PICTURE_FRAME = 0;

    /**
     * Mixes a team colour into the colour channels of a pixel.
     *
     * @param color     the pixel, packed {@code 0xAARRGGBB} or {@code 0xRRGGBB}; its alpha is ignored
     * @param teamColor the team colour, packed {@code 0xRRGGBB}
     * @param mask      the mask value, {@code 0} (the pixel's colour) up to {@code 255} (the team colour)
     * @return the mixed colour, packed {@code 0xRRGGBB}
     */
    public static int mix(int color, int teamColor, int mask) {
        if (mask == 0) {
            return color & RGB_MASK;
        }

        return mixChannel(color, teamColor, RED_SHIFT, mask) << RED_SHIFT |
               mixChannel(color, teamColor, GREEN_SHIFT, mask) << GREEN_SHIFT |
               mixChannel(color, teamColor, BLUE_SHIFT, mask);
    }

    private static int mixChannel(int color, int teamColor, int shift, int mask) {
        int value = color >>> shift & CHANNEL_MASK;
        int team = teamColor >>> shift & CHANNEL_MASK;

        return (value * (CHANNEL_MASK - mask) + team * mask + CHANNEL_MASK / HALF) / CHANNEL_MASK;
    }

    /**
     * Composes the pixels of an image in a team colour: the colour layer with the team colour mixed in by the mask, over the shadow layer as
     * black.
     *
     * @param color     the colour layer, packed {@code 0xAARRGGBB}
     * @param mask      the team colour mask layer, or {@code null} for none
     * @param shadow    the shadow layer of alpha values, or {@code null} for none
     * @param offset    the index of the image's first pixel in the layers
     * @param length    the number of pixels of the image
     * @param teamColor the team colour, packed {@code 0xRRGGBB}
     * @return the composed pixels, packed {@code 0xAARRGGBB}
     */
    public static int @NotNull [] compose(@NotNull PixelLayer color, @Nullable PixelLayer mask, @Nullable PixelLayer shadow, int offset, int length,
                                          int teamColor) {
        int[] pixels = new int[length];

        for (int index = 0; index < length; index++) {
            int pixel = color.getValue(offset + index);
            int alpha = pixel >>> ALPHA_SHIFT;
            int shadowAlpha = shadow != null ? shadow.getValue(offset + index) : 0;

            if (alpha == 0) {
                pixels[index] = shadowAlpha << ALPHA_SHIFT;

                continue;
            }

            int maskValue = mask != null ? mask.getValue(offset + index) : 0;
            int rgb = mix(pixel, teamColor, maskValue);
            // The picture is drawn over its shadow: the shadow shows through a translucent pixel as black.
            int covered = alpha + shadowAlpha * (CHANNEL_MASK - alpha) / CHANNEL_MASK;
            int red = (rgb >>> RED_SHIFT & CHANNEL_MASK) * alpha / covered;
            int green = (rgb >>> GREEN_SHIFT & CHANNEL_MASK) * alpha / covered;
            int blue = (rgb & CHANNEL_MASK) * alpha / covered;

            pixels[index] = covered << ALPHA_SHIFT | red << RED_SHIFT | green << GREEN_SHIFT | blue;
        }

        return pixels;
    }

    private static long toKey(int frameIndex, int teamColor) {
        return (long) teamColor << Integer.SIZE | frameIndex & FRAME_MASK;
    }


    private final @NotNull Canvas canvas;
    private final @NotNull Map<@NotNull Object, @NotNull Map<@NotNull Long, @NotNull Texture>> textures;

    /**
     * Creates an empty {@link TeamColorTextures} instance.
     *
     * @param canvas the canvas the textures are uploaded to
     */
    public TeamColorTextures(@NotNull Canvas canvas) {
        this.canvas   = canvas;
        this.textures = new IdentityHashMap<>();
    }

    /**
     * Returns the texture of a picture in a team colour, composing and uploading it at the first call.
     *
     * @param picture   the picture
     * @param teamColor the team colour, packed {@code 0xRRGGBB}; ignored for a picture without team colour mask
     * @return the texture, owned by this instance
     */
    public @NotNull Texture getTexture(@NotNull Picture picture, int teamColor) {
        PixelLayer mask = picture.getTeamMask();
        int shownColor = mask != null ? teamColor & RGB_MASK : NO_TEAM_COLOR;
        Map<Long, Texture> pictureTextures = this.textures.computeIfAbsent(picture, key -> new HashMap<>());
        long key = toKey(PICTURE_FRAME, shownColor);
        Texture texture = pictureTextures.get(key);

        if (texture == null) {
            int[] pixels = compose(picture.getColor(), mask, null, 0, picture.getWidth() * picture.getHeight(), shownColor);

            texture = this.canvas.uploadTexture(picture.getWidth(), picture.getHeight(), pixels);
            pictureTextures.put(key, texture);
        }

        return texture;
    }

    /**
     * Returns the texture of a sprite sheet frame in a team colour, composing and uploading it at the first call.
     *
     * @param sheet      the sprite sheet
     * @param frameIndex the frame's index in the sheet
     * @param teamColor  the team colour, packed {@code 0xRRGGBB}, or {@link #NO_TEAM_COLOR}
     * @return the texture, owned by this instance
     * @throws IndexOutOfBoundsException if the sheet has no such frame
     */
    public @NotNull Texture getTexture(@NotNull SpriteSheet sheet, int frameIndex, int teamColor) {
        Map<Long, Texture> sheetTextures = this.textures.computeIfAbsent(sheet, key -> new HashMap<>());
        long key = toKey(frameIndex, teamColor & RGB_MASK);
        Texture texture = sheetTextures.get(key);

        if (texture == null) {
            if (frameIndex < 0 || frameIndex >= sheet.getFrameCount()) {
                throw Exceptions.newIndexOutOfBoundsException("The sheet has no frame {0}.", frameIndex);
            }

            SpriteFrame frame = sheet.getFrame(frameIndex);
            int[] pixels = compose(sheet.getColor(), sheet.getTeamMask(), sheet.getShadow(), frame.getPixelOffset(),
                                   frame.getWidth() * frame.getHeight(), teamColor & RGB_MASK);

            texture = this.canvas.uploadTexture(frame.getWidth(), frame.getHeight(), pixels);
            sheetTextures.put(key, texture);
        }

        return texture;
    }

    /**
     * Disposes resources: releases the uploaded textures.
     */
    @Override
    public void close() {
        for (Map<Long, Texture> sourceTextures : this.textures.values()) {
            for (Texture texture : sourceTextures.values()) {
                IgnoreException.execute(
                        texture::close
                );
            }
        }

        this.textures.clear();
    }
}
