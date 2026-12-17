package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Records what a layer draws on a canvas of a fixed size, without pixels: the kind, colour and box of each fill, outline and line.
 */
final class RecordingCanvas implements Canvas {
    /**
     * The kinds of recorded drawings.
     */
    enum Kind {
        FILL,
        OUTLINE,
        LINE
    }

    /**
     * Holds one recorded drawing: its kind, colour, whether it is an axis-aligned rectangle and the box around it.
     */
    static final class Drawing {
        private final @NotNull Kind kind;
        private final int color;
        private final boolean rectangle;

        private final float left;
        private final float top;
        private final float right;
        private final float bottom;

        private Drawing(@NotNull Kind kind, int color, boolean rectangle, float left, float top, float right, float bottom) {
            this.kind      = kind;
            this.color     = color;
            this.rectangle = rectangle;

            this.left   = left;
            this.top    = top;
            this.right  = right;
            this.bottom = bottom;
        }

        /**
         * @return the kind of the drawing
         */
        @NotNull Kind getKind() {
            return this.kind;
        }

        /**
         * @return the packed colour
         */
        int getColor() {
            return this.color;
        }

        /**
         * @return {@code true} if the drawing is an axis-aligned rectangle, {@code false} otherwise
         */
        boolean isRectangle() {
            return this.rectangle;
        }

        /**
         * @return the left edge of the box around the drawing
         */
        float getLeft() {
            return this.left;
        }

        /**
         * @return the top edge of the box around the drawing
         */
        float getTop() {
            return this.top;
        }

        /**
         * Checks whether the box around the drawing equals a box.
         *
         * @param left   the left edge
         * @param top    the top edge
         * @param right  the right edge
         * @param bottom the bottom edge
         * @return {@code true} if the boxes are equal, {@code false} otherwise
         */
        boolean hasBox(float left, float top, float right, float bottom) {
            return this.left == left && this.top == top && this.right == right && this.bottom == bottom;
        }

        /**
         * Checks whether the box around the drawing lies inside a box.
         *
         * @param left   the left edge
         * @param top    the top edge
         * @param right  the right edge
         * @param bottom the bottom edge
         * @return {@code true} if the drawing lies inside the box, {@code false} otherwise
         */
        boolean isInside(float left, float top, float right, float bottom) {
            return this.left >= left && this.top >= top && this.right <= right && this.bottom <= bottom;
        }
    }

    private final int width;
    private final int height;

    private final @NotNull List<@NotNull Drawing> drawings;

    /**
     * Creates a {@link RecordingCanvas} instance.
     *
     * @param width  the width of the drawing coordinates
     * @param height the height of the drawing coordinates
     */
    RecordingCanvas(int width, int height) {
        this.width  = width;
        this.height = height;

        this.drawings = new ArrayList<>();
    }

    /**
     * @return the recorded drawings in drawing order
     */
    @NotNull List<@NotNull Drawing> getDrawings() {
        return this.drawings;
    }

    /**
     * Finds the recorded drawings of a kind and a colour.
     *
     * @param kind  the kind
     * @param color the packed colour
     * @return the drawings in drawing order
     */
    @NotNull List<@NotNull Drawing> findDrawings(@NotNull Kind kind, int color) {
        List<Drawing> found = new ArrayList<>();

        for (Drawing drawing : this.drawings) {
            if (drawing.kind == kind && drawing.color == color) {
                found.add(drawing);
            }
        }

        return found;
    }

    /**
     * Forgets the recorded drawings.
     */
    void clear() {
        this.drawings.clear();
    }

    /**
     * Begins drawing over the whole window, in window pixel coordinates.
     *
     * @param width  the window framebuffer width in pixels
     * @param height the window framebuffer height in pixels
     */
    @Override
    public void begin(int width, int height) {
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
     * Sets the rectangle the following drawing is limited to, or lifts the limit.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to lift the limit
     * @param height the height
     */
    @Override
    public void setClip(int x, int y, int width, int height) {
    }

    /**
     * Uploads an image as a texture of this canvas.
     *
     * @param width  the image width in pixels
     * @param height the image height in pixels
     * @param colors the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha
     * @return never
     * @throws UnsupportedOperationException always
     */
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors) {
        throw Exceptions.newUnsupportedOperationException("The recording canvas holds no textures.");
    }

    /**
     * Draws a whole texture into a rectangle.
     *
     * @param texture the texture of this canvas
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
    }

    /**
     * Draws part of a texture into a rectangle.
     *
     * @param texture the texture of this canvas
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
        this.drawings.add(new Drawing(Kind.FILL, color, true, x, y, x + width, y + height));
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
        this.drawings.add(new Drawing(Kind.OUTLINE, color, true, x, y, x + width, y + height));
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
        this.drawings.add(new Drawing(Kind.LINE, color, false,
                                      Math.min(sourceX, destinationX), Math.min(sourceY, destinationY),
                                      Math.max(sourceX, destinationX), Math.max(sourceY, destinationY)));
    }

    /**
     * Fills a convex quadrilateral, recorded as one fill.
     *
     * @param corners the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param color   the packed colour
     */
    @Override
    public void fillQuadrilateral(float @NotNull [] corners, int color) {
        this.drawings.add(new Drawing(Kind.FILL, color, QuadrilateralUtils.isRectangle(corners),
                                      QuadrilateralUtils.getLeft(corners), QuadrilateralUtils.getTop(corners),
                                      QuadrilateralUtils.getRight(corners), QuadrilateralUtils.getBottom(corners)));
    }

    /**
     * Draws the outline of a quadrilateral, recorded as one outline.
     *
     * @param corners   the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param thickness the line thickness
     * @param color     the packed colour
     */
    @Override
    public void drawQuadrilateral(float @NotNull [] corners, float thickness, int color) {
        this.drawings.add(new Drawing(Kind.OUTLINE, color, QuadrilateralUtils.isRectangle(corners),
                                      QuadrilateralUtils.getLeft(corners), QuadrilateralUtils.getTop(corners),
                                      QuadrilateralUtils.getRight(corners), QuadrilateralUtils.getBottom(corners)));
    }

    /**
     * Submits the pending drawing.
     */
    @Override
    public void end() {
    }
}
