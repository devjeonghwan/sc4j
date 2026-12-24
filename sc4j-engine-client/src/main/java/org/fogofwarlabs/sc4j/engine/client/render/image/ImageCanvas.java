package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.material.DrawStage;
import org.fogofwarlabs.sc4j.engine.client.render.material.MaterialPass;
import org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSlot;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardPass;
import org.fogofwarlabs.sc4j.engine.client.render.material.TeamColorRule;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.PaletteTexture;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpritePlacement;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/**
 * Draws into pictures in memory with Java2D: the {@link Canvas} of an {@link ImageGraphicsDevice}. Drawing has no antialiasing and textures
 * are sampled nearest-neighbour. The device's window picture is the framebuffer; drawing begun on a render target draws into the picture of
 * its colour target {@code 0}.
 * <p>
 * A texture drawn with a colour other than opaque white is multiplied with it channel by channel, alpha included; the tinted copy is made
 * once per colour and kept with the texture. A sprite's passes are composed on the CPU at each draw ({@link #drawSprite}). A distance field
 * glyph draws the texels whose field reaches {@link Canvas#DISTANCE_FIELD_EDGE} in its colour, without a shadow.
 */
public final class ImageCanvas implements DeviceCanvas {
    private static final int OPAQUE_BLACK = 0x000000FF;

    private static final int RGBA_RED_SHIFT = 24;
    private static final int RGBA_GREEN_SHIFT = 16;
    private static final int RGBA_BLUE_SHIFT = 8;
    private static final int CHANNEL_MASK = 0xFF;

    private static final int ARGB_ALPHA_SHIFT = 24;
    private static final int ARGB_RED_SHIFT = 16;
    private static final int ARGB_ALPHA_MASK = 0xFF000000;
    private static final int OPAQUE_WHITE_RGB = 0xFFFFFF;

    private static final int COORDINATES_PER_CORNER = 2;

    private static @NotNull Color toColor(int color) {
        return new Color(color >>> RGBA_RED_SHIFT, color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK, color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK,
                         color & CHANNEL_MASK);
    }


    private final @NotNull ImageGraphicsDevice device;

    private @Nullable Graphics2D graphics;
    private @Nullable ImageTexture targetTexture;

    private int width;
    private int height;
    private float scaleX;
    private float scaleY;

    private @Nullable Rectangle2D drawingClip;

    private final float @NotNull [] corners;
    private final float @NotNull [] coordinates;

    /**
     * Creates an {@link ImageCanvas} instance on a device of its own whose window picture has the given size, opaque black.
     *
     * @param width  the width in pixels
     * @param height the height in pixels
     * @throws IllegalArgumentException if a dimension is not positive
     */
    public ImageCanvas(int width, int height) {
        this(new ImageGraphicsDevice(width, height));
    }

    /**
     * Creates an {@link ImageCanvas} instance on a device and paints its window picture opaque black.
     *
     * @param device the device
     */
    ImageCanvas(@NotNull ImageGraphicsDevice device) {
        this.device = device;

        this.graphics      = null;
        this.targetTexture = null;

        this.width  = device.getWindowImage().getWidth();
        this.height = device.getWindowImage().getHeight();
        this.scaleX = 1;
        this.scaleY = 1;

        this.drawingClip = null;

        this.corners     = new float[QuadrilateralUtils.CORNER_VALUES];
        this.coordinates = new float[SpritePlacement.COORDINATE_VALUES];

        this.begin(this.width, this.height);
        this.fillRectangle(0, 0, this.width, this.height, OPAQUE_BLACK);
        this.end();
    }

    /**
     * @return the device whose textures the canvas draws
     */
    public @NotNull ImageGraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the window picture drawn so far, packed {@code 0xAARRGGBB}
     */
    public @NotNull BufferedImage getImage() {
        return this.device.getWindowImage();
    }

    /**
     * Begins drawing over the whole window, in window pixel coordinates.
     * <p>
     * The drawing coordinates are the window picture's pixels; the given size is ignored and drawing outside the picture is cut off.
     *
     * @param width  the window framebuffer width in pixels
     * @param height the window framebuffer height in pixels
     */
    @Override
    public void begin(int width, int height) {
        BufferedImage image = this.device.getWindowImage();

        this.begin(image, null, image.getWidth(), image.getHeight(), 1, 1);
    }

    /**
     * Begins drawing over the whole window as {@link #begin(int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     *
     * @param width      the window framebuffer width in pixels
     * @param height     the window framebuffer height in pixels
     * @param clipX      the left coordinate of the drawing's clip
     * @param clipY      the top coordinate of the drawing's clip
     * @param clipWidth  the width of the drawing's clip, a negative width counting as none
     * @param clipHeight the height of the drawing's clip, a negative height counting as none
     */
    @Override
    public void begin(int width, int height, int clipX, int clipY, int clipWidth, int clipHeight) {
        this.begin(width, height);
        this.setDrawingClip(clipX, clipY, clipWidth, clipHeight);
    }

    /**
     * Begins drawing over the whole window in the logical units of an interface surface; {@link #getWidth} and {@link #getHeight} return its
     * logical size.
     * <p>
     * The surface's logical area maps onto the whole window picture.
     *
     * @param surface the interface surface of the frame
     */
    @Override
    public void begin(@NotNull UiSurface surface) {
        BufferedImage image = this.device.getWindowImage();

        this.begin(image, null, surface.getWidth(), surface.getHeight(),
                   image.getWidth() / (float) surface.getWidth(), image.getHeight() / (float) surface.getHeight());
    }

    /**
     * Begins drawing into colour target {@code 0} of a render target; drawing coordinates of {@code coordinateWidth} by
     * {@code coordinateHeight} map onto the whole target.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @throws IllegalArgumentException if the target belongs to another device or has no colour target {@code 0}
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight) {
        if (target.isWindow()) {
            if (target != this.device.getWindowTarget()) {
                throw Exceptions.newIllegalArgumentException("The target belongs to another device: {0}", target);
            }

            BufferedImage image = this.device.getWindowImage();

            this.begin(image, null, coordinateWidth, coordinateHeight,
                       image.getWidth() / (float) coordinateWidth, image.getHeight() / (float) coordinateHeight);

            return;
        }

        if (!(target.getColorTarget(0) instanceof ImageTexture texture) || texture.getDevice() != this.device) {
            throw Exceptions.newIllegalArgumentException("The target has no color target 0 of this device: {0}", target);
        }

        BufferedImage image = texture.getImage();

        this.begin(image, texture, coordinateWidth, coordinateHeight,
                   image.getWidth() / (float) coordinateWidth, image.getHeight() / (float) coordinateHeight);
    }

    /**
     * Begins drawing into a render target as {@link #begin(RenderTarget, int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @param clipX            the left coordinate of the drawing's clip
     * @param clipY            the top coordinate of the drawing's clip
     * @param clipWidth        the width of the drawing's clip, a negative width counting as none
     * @param clipHeight       the height of the drawing's clip, a negative height counting as none
     * @throws IllegalArgumentException if the target belongs to another device or has no colour target {@code 0}
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight, int clipX, int clipY, int clipWidth, int clipHeight) {
        this.begin(target, coordinateWidth, coordinateHeight);
        this.setDrawingClip(clipX, clipY, clipWidth, clipHeight);
    }

    private void begin(@NotNull BufferedImage image, @Nullable ImageTexture texture, int width, int height, float scaleX, float scaleY) {
        Graphics2D started = image.createGraphics();

        this.targetTexture = texture;
        this.width         = width;
        this.height        = height;
        this.scaleX        = scaleX;
        this.scaleY        = scaleY;
        this.drawingClip   = null;

        started.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        started.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        started.setComposite(AlphaComposite.SrcOver);
        this.graphics = started;
    }

    /**
     * Sets the clip of the current drawing to a rectangle of drawing coordinates; every clip set in the drawing is limited to it.
     */
    private void setDrawingClip(int clipX, int clipY, int clipWidth, int clipHeight) {
        Rectangle2D clip = new Rectangle2D.Float(clipX * this.scaleX, clipY * this.scaleY,
                                                 Math.max(0, clipWidth) * this.scaleX, Math.max(0, clipHeight) * this.scaleY);

        this.drawingClip = clip;
        this.requireGraphics().setClip(clip);
    }

    /**
     * @return the width of the drawing coordinates of the current drawing
     */
    @Override
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of the drawing coordinates of the current drawing
     */
    @Override
    public int getHeight() {
        return this.height;
    }

    /**
     * Returns the framebuffer pixels one drawing unit covers in the current drawing.
     *
     * @return the pixels per drawing unit across
     */
    @Override
    public float getPixelScale() {
        return this.scaleX;
    }

    /**
     * Returns the framebuffer pixels one drawing unit covers down in the current drawing.
     *
     * @return the pixels per drawing unit down
     */
    @Override
    public float getPixelScaleY() {
        return this.scaleY;
    }

    /**
     * Returns whether the canvas draws a material's passes ({@link #drawSprite}); a canvas that does not draws the first material of the
     * material's fallbacks that it draws ({@link StandardMaterials#findDrawn}).
     *
     * @param material the material
     * @return {@code true} if every pass of the material is a standard pass, {@code false} otherwise
     */
    @Override
    public boolean supportsMaterial(@NotNull SpriteMaterial material) {
        for (MaterialPass pass : material.getPasses()) {
            if (!(pass instanceof StandardPass)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Sets the rectangle the following drawing is limited to, or lifts the limit. Within a drawing begun with a clip of its own
     * ({@link #begin(int, int, int, int, int, int)}, {@link #begin(RenderTarget, int, int, int, int, int, int)}) the rectangle is limited to that
     * clip, and lifting the limit returns to it.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to lift the limit
     * @param height the height
     */
    @Override
    public void setClip(int x, int y, int width, int height) {
        Graphics2D current = this.requireGraphics();
        Rectangle2D bounds = this.drawingClip;

        if (width < 0) {
            current.setClip(bounds);

            return;
        }

        Rectangle2D clip = new Rectangle2D.Float(x * this.scaleX, y * this.scaleY, width * this.scaleX, height * this.scaleY);

        if (bounds != null) {
            clip = clip.createIntersection(bounds);
        }

        current.setClip(clip.isEmpty() ? new Rectangle2D.Float() : clip);
    }

    /**
     * Sets how the following drawing combines with what is drawn below, until the drawing ends; every drawing starts with
     * {@link BlendMode#ALPHA_COVERAGE}.
     * <p>
     * {@link BlendMode#ALPHA_COVERAGE} and {@link BlendMode#ALPHA} draw over, {@link BlendMode#REPLACE} replaces.
     *
     * @param mode the blend mode
     * @throws UnsupportedOperationException if the canvas does not blend in that mode
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        Graphics2D current = this.requireGraphics();

        if (mode.equals(BlendMode.ALPHA_COVERAGE) || mode.equals(BlendMode.ALPHA)) {
            current.setComposite(AlphaComposite.SrcOver);
        } else if (mode.equals(BlendMode.REPLACE)) {
            current.setComposite(AlphaComposite.Src);
        } else {
            throw Exceptions.newUnsupportedOperationException("The image canvas does not blend in {0}.", mode);
        }
    }

    /**
     * Uploads an image as an {@link TexelFormat#RGBA8} texture of the canvas's device, sampled as {@link TextureSampling#PICTURE}.
     *
     * @param width  the image width in pixels
     * @param height the image height in pixels
     * @param colors the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixels do not match the dimensions
     */
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors) {
        if (width <= 0 || height <= 0 || colors.length != width * height) {
            throw Exceptions.newIllegalArgumentException("Invalid texture {0}x{1} of {2} pixels", width, height, colors.length);
        }

        ImageTexture texture = this.device.createTexture(width, height, TexelFormat.RGBA8, TextureSampling.PICTURE);

        texture.writeArgb(colors);

        return texture;
    }

    /**
     * Draws a whole texture into a rectangle.
     *
     * @param texture the texture, of the canvas's device
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
        this.drawTexture(texture, x, y, width, height, 0, 0, 1, 1, color);
    }

    /**
     * Draws part of a texture into a rectangle.
     *
     * @param texture the texture, of the canvas's device
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param left    the left texture coordinate, {@code 0} to {@code 1}
     * @param top     the top texture coordinate
     * @param right   the right texture coordinate
     * @param bottom  the bottom texture coordinate
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                            float left, float top, float right, float bottom,
                            int color) {
        this.drawPicture(this.requireTexture(texture).getImage(color), x, y, width, height, left, top, right, bottom);
    }

    /**
     * Draws part of a layer of a texture array into a rectangle, as {@link #drawTexture} draws part of a texture.
     *
     * @param array  the texture array, of the canvas's device
     * @param layer  the layer, from {@code 0} below the array's layer count
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the drawn width
     * @param height the drawn height
     * @param left   the left texture coordinate, {@code 0} to {@code 1}
     * @param top    the top texture coordinate
     * @param right  the right texture coordinate
     * @param bottom the bottom texture coordinate
     * @param color  the packed colour multiplied with the layer
     * @throws IllegalArgumentException  if the array belongs to another device
     * @throws IndexOutOfBoundsException if the layer is outside the array
     */
    @Override
    public void drawTextureLayer(@NotNull TextureArray array, int layer, float x, float y, float width, float height,
                                 float left, float top, float right, float bottom,
                                 int color) {
        if (!(array instanceof ImageTextureArray imageArray) || imageArray.getDevice() != this.device) {
            throw Exceptions.newIllegalArgumentException("The texture array belongs to another device: {0}", array);
        }

        this.drawPicture(imageArray.getLayerTexture(layer).getImage(color), x, y, width, height, left, top, right, bottom);
    }

    /**
     * Draws a frame of a sprite sheet's textures with the draw's material ({@link SpriteDraw}): the passes of the draw's stage, or every pass in
     * order without a stage, each with its blend mode, after which the canvas blends as before. A pass whose layer the textures lack samples the
     * default colour of the material's optional slot of the layer's role ({@link MaterialSlot}) and is left out for a required slot. Draws of
     * the same pass, textures and blend mode are batched; the order of the draws is kept.
     * <p>
     * Each pass is composed on the CPU over the drawn texels at the colour layer's resolution, sampling the other layers at the nearest texel,
     * and drawn over the quad with straight alpha; a {@link TeamColorRule#ADD} pass is composed as {@link TeamColorRule#composeArgb} does.
     *
     * @param draw the draw, its textures of the canvas's device
     * @throws IllegalStateException    if the draw has no textures
     * @throws IllegalArgumentException if a texture belongs to another device
     */
    @Override
    public void drawSprite(@NotNull SpriteDraw draw) {
        SheetTextures textures = draw.getTextures();
        SpriteLayout layout = textures.getLayout();
        DrawStage stage = draw.findStage();

        if (!(textures.findTexture(LayerRoles.COLOR) instanceof Texture color)) {
            return;
        }

        SpritePlacement.place(layout, draw.getFrame(), draw, this.corners);
        SpritePlacement.placeTexture(layout, draw.getFrame(), draw, this.coordinates);

        ImageTexture colorTexture = this.requireTexture(color);
        int textureWidth = colorTexture.getWidth();
        int textureHeight = colorTexture.getHeight();
        int left = Math.round(this.coordinates[0] * textureWidth);
        int top = Math.round(this.coordinates[1] * textureHeight);
        int width = Math.round(this.coordinates[2] * textureWidth) - left;
        int height = Math.round(this.coordinates[3] * textureHeight) - top;

        if (width <= 0 || height <= 0) {
            return;
        }

        Graphics2D current = this.requireGraphics();
        Composite composite = current.getComposite();

        current.setComposite(AlphaComposite.SrcOver);

        for (MaterialPass pass : draw.getMaterial().getPasses()) {
            if (stage != null && pass.getStage() != stage || !(pass instanceof StandardPass standard)) {
                continue;
            }

            BufferedImage picture = this.composeSprite(standard, draw, textures, colorTexture, left, top, width, height);
            boolean shadow = standard.getKind() == StandardPass.Kind.SHADOW || standard.getKind() == StandardPass.Kind.SILHOUETTE;

            if (picture != null) {
                this.drawQuad(picture, shadow ? draw.getShadowOffsetX() : 0, shadow ? draw.getShadowOffsetY() : 0);
            }
        }

        current.setComposite(composite);
    }

    /**
     * Composes the texels of one pass over a rectangle of the colour layer; a layer the pass samples without texture reads the default colour of
     * the material's optional slot of its role, and without such a slot the method returns {@code null}.
     */
    private @Nullable BufferedImage composeSprite(@NotNull StandardPass pass, @NotNull SpriteDraw draw, @NotNull SheetTextures textures,
                                                  @NotNull ImageTexture color, int left, int top, int width, int height) {
        BufferedImage colorImage = color.getImage(SpriteDraw.OPAQUE_WHITE);
        BufferedImage sampled = null;
        int defaultValue = 0;
        BufferedImage paletteImage = null;
        PaletteTexture palette = draw.findPalette();
        TeamColorRule rule = pass.findTeamColorRule();
        StandardPass.Kind kind = pass.getKind();

        if (kind == StandardPass.Kind.TEAM_COLOR || kind == StandardPass.Kind.SHADOW) {
            LayerRole role = kind == StandardPass.Kind.SHADOW ? LayerRoles.SHADOW : LayerRoles.TEAM_MASK;
            MaterialSlot slot = draw.getMaterial().findSlot(role);

            if (textures.findTexture(role) instanceof Texture scalar) {
                sampled = this.requireTexture(scalar).getImage(SpriteDraw.OPAQUE_WHITE);
            } else if (slot != null && !slot.isRequired()) {
                defaultValue = slot.getDefaultArgb() >>> ARGB_RED_SHIFT & CHANNEL_MASK;
            } else {
                return null;
            }
        }

        if (palette != null && color.getFormat() == TexelFormat.R8) {
            paletteImage = this.requireTexture(palette.getTexture()).getImage(SpriteDraw.OPAQUE_WHITE);
        }

        int[] pixels = new int[width * height];
        int tint = kind == StandardPass.Kind.SHADOW || kind == StandardPass.Kind.SILHOUETTE ? draw.getShadowColor() : draw.getTint();
        int teamColor = draw.getTeamColor() >>> RGBA_BLUE_SHIFT;

        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                int texelX = left + column;
                int texelY = top + row;
                int pixel = colorImage.getRGB(texelX, texelY);

                if (paletteImage != null) {
                    pixel = paletteImage.getRGB(pixel >>> ARGB_RED_SHIFT & CHANNEL_MASK, 0);
                }

                int value = defaultValue;

                if (sampled != null) {
                    value = sampled.getRGB(texelX * sampled.getWidth() / color.getWidth(), texelY * sampled.getHeight() / color.getHeight())
                            >>> ARGB_RED_SHIFT & CHANNEL_MASK;
                }

                pixels[row * width + column] = switch (kind) {
                    case COLOR -> pixel;
                    case TEAM_COLOR -> rule != null ? rule.composeArgb(pixel, value, teamColor) : pixel;
                    case SHADOW -> value << ARGB_ALPHA_SHIFT | OPAQUE_WHITE_RGB;
                    case SILHOUETTE -> pixel & ARGB_ALPHA_MASK | OPAQUE_WHITE_RGB;
                };
            }
        }

        BufferedImage picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        picture.setRGB(0, 0, width, height, pixels, 0, width);

        return tint == SpriteDraw.OPAQUE_WHITE ? picture : ImageTexture.tint(picture, tint);
    }

    /**
     * Draws a composed picture over the placed quad, moved by an offset: as a rectangle, mirrored if its corners are, or through a transform
     * for a rotated quad.
     */
    private void drawQuad(@NotNull BufferedImage picture, float offsetX, float offsetY) {
        float[] quad = this.corners;
        Graphics2D current = this.requireGraphics();

        if (QuadrilateralUtils.isRectangle(quad)) {
            current.drawImage(picture, Math.round((quad[0] + offsetX) * this.scaleX), Math.round((quad[1] + offsetY) * this.scaleY),
                              Math.round((quad[4] + offsetX) * this.scaleX), Math.round((quad[5] + offsetY) * this.scaleY),
                              0, 0, picture.getWidth(), picture.getHeight(), null);

            return;
        }

        float originX = (quad[0] + offsetX) * this.scaleX;
        float originY = (quad[1] + offsetY) * this.scaleY;
        AffineTransform transform = new AffineTransform((quad[2] - quad[0]) * this.scaleX / picture.getWidth(),
                                                        (quad[3] - quad[1]) * this.scaleY / picture.getWidth(),
                                                        (quad[6] - quad[0]) * this.scaleX / picture.getHeight(),
                                                        (quad[7] - quad[1]) * this.scaleY / picture.getHeight(),
                                                        originX, originY);

        current.drawImage(picture, transform, null);
    }

    /**
     * Draws part of a one-byte signed distance field page as a glyph: the texels whose field reaches {@link Canvas#DISTANCE_FIELD_EDGE} in the
     * colour, without a shadow.
     *
     * @param page         the page texture, of the canvas's device
     * @param x            the left coordinate
     * @param y            the top coordinate
     * @param width        the drawn width
     * @param height       the drawn height
     * @param left         the left texture coordinate, {@code 0} to {@code 1}
     * @param top          the top texture coordinate
     * @param right        the right texture coordinate
     * @param bottom       the bottom texture coordinate
     * @param color        the packed glyph colour
     * @param shadowOffset the drop shadow offset in texels right and down, or {@code 0}
     * @param shadowPower  the drop shadow weight, or {@code 0} for none
     */
    @Override
    public void drawDistanceField(@NotNull Texture page,
                                  float x, float y, float width, float height,
                                  float left, float top, float right, float bottom,
                                  int color,
                                  float shadowOffset, float shadowPower) {
        this.drawPicture(this.requireTexture(page).getCoverage(color), x, y, width, height, left, top, right, bottom);
    }

    private void drawPicture(@NotNull BufferedImage picture, float x, float y, float width, float height,
                             float left, float top, float right, float bottom) {
        this.requireGraphics().drawImage(picture, Math.round(x * this.scaleX), Math.round(y * this.scaleY),
                                         Math.round((x + width) * this.scaleX), Math.round((y + height) * this.scaleY),
                                         Math.round(left * picture.getWidth()), Math.round(top * picture.getHeight()),
                                         Math.round(right * picture.getWidth()), Math.round(bottom * picture.getHeight()), null);
    }

    private @NotNull ImageTexture requireTexture(@NotNull Texture texture) {
        if (!(texture instanceof ImageTexture imageTexture) || imageTexture.getDevice() != this.device) {
            throw Exceptions.newIllegalArgumentException("The texture belongs to another device: {0}", texture);
        }

        return imageTexture;
    }

    /**
     * Fills a rectangle.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width
     * @param height the height
     * @param color  the packed colour
     */
    @Override
    public void fillRectangle(float x, float y, float width, float height, int color) {
        Graphics2D current = this.requireGraphics();

        current.setColor(toColor(color));
        current.fill(new Rectangle2D.Float(x * this.scaleX, y * this.scaleY, width * this.scaleX, height * this.scaleY));
    }

    /**
     * Draws a rectangle outline inside the rectangle.
     *
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the width
     * @param height    the height
     * @param thickness the line thickness
     * @param color     the packed colour
     */
    @Override
    public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
        this.fillRectangle(x, y, width, thickness, color);
        this.fillRectangle(x, y + height - thickness, width, thickness, color);
        this.fillRectangle(x, y, thickness, height, color);
        this.fillRectangle(x + width - thickness, y, thickness, height, color);
    }

    /**
     * Draws a straight line of the given thickness.
     *
     * @param sourceX      the start x
     * @param sourceY      the start y
     * @param destinationX the end x
     * @param destinationY the end y
     * @param thickness    the line thickness
     * @param color        the packed colour
     */
    @Override
    public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
        Graphics2D current = this.requireGraphics();

        current.setColor(toColor(color));
        current.setStroke(new BasicStroke(thickness * this.scaleX));
        current.draw(new Line2D.Float(sourceX * this.scaleX, sourceY * this.scaleY, destinationX * this.scaleX, destinationY * this.scaleY));
    }

    /**
     * Fills a convex quadrilateral.
     * <p>
     * The canvas fills every outline as one polygon.
     *
     * @param corners the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param color   the packed colour
     * @throws IndexOutOfBoundsException if the array is shorter than {@value QuadrilateralUtils#CORNER_VALUES}
     */
    @Override
    public void fillQuadrilateral(float @NotNull [] corners, int color) {
        Graphics2D current = this.requireGraphics();
        Path2D.Float outline = new Path2D.Float();

        outline.moveTo(corners[0] * this.scaleX, corners[1] * this.scaleY);

        for (int index = COORDINATES_PER_CORNER; index < QuadrilateralUtils.CORNER_VALUES; index += COORDINATES_PER_CORNER) {
            outline.lineTo(corners[index] * this.scaleX, corners[index + 1] * this.scaleY);
        }

        outline.closePath();
        current.setColor(toColor(color));
        current.fill(outline);
    }

    /**
     * Submits the pending drawing.
     */
    @Override
    public void end() {
        Graphics2D current = this.requireGraphics();
        ImageTexture texture = this.targetTexture;

        this.graphics      = null;
        this.targetTexture = null;
        current.dispose();

        if (texture != null) {
            texture.invalidate();
        }
    }

    private @NotNull Graphics2D requireGraphics() {
        Graphics2D current = this.graphics;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The image canvas has not begun.");
        }

        return current;
    }


    /**
     * Disposes resources: a Java2D canvas holds none. Closing again does nothing.
     */
    @Override
    public void close() {
        this.graphics = null;
    }
}
