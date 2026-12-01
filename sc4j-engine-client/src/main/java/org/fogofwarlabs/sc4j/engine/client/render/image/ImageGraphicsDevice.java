package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.fogofwarlabs.sc4j.engine.client.render.FloatUniform;
import org.fogofwarlabs.sc4j.engine.client.render.GpuTimestamps;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.IntUniform;
import org.fogofwarlabs.sc4j.engine.client.render.RenderPass;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.SampledTexture;
import org.fogofwarlabs.sc4j.engine.client.render.ShaderProgram;
import org.fogofwarlabs.sc4j.engine.client.render.SharedGraphicsContext;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureArray;
import org.fogofwarlabs.sc4j.engine.client.render.TextureBuffer;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.Vector2Uniform;
import org.fogofwarlabs.sc4j.engine.client.render.Vector4Uniform;
import org.fogofwarlabs.sc4j.engine.client.render.VertexBuffer;
import org.fogofwarlabs.sc4j.engine.client.render.VertexBufferUsage;
import org.fogofwarlabs.sc4j.engine.client.render.VertexLayout;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.EnumSet;

/**
 * Draws into pictures in memory without a GPU: the {@link GraphicsDevice} of the headless platform. The window target is a picture of a fixed
 * size ({@link #getWindowImage()}); textures are pictures ({@link TextureFormat#RGBA8}, {@link TextureFormat#RG8} and {@link TextureFormat#R8});
 * canvases are {@link ImageCanvas}es. Render passes clear and copy pictures but run no shader: their draws, texture arrays, texture buffers and
 * vertex buffers keep only their sizes. It has no shared context and its timestamps are always {@code 0}.
 */
public final class ImageGraphicsDevice implements GraphicsDevice {
    private static final @NotNull String DESCRIPTION = "SC4J software device";
    private static final int MAXIMUM_TEXTURE_SIZE = 16384;
    private static final int RGBA_BYTES = 4;
    private static final int ARGB_ALPHA_SHIFT = 24;
    private static final int ARGB_RED_SHIFT = 16;
    private static final int ARGB_GREEN_SHIFT = 8;
    private static final int CHANNEL_MASK = 0xFF;
    private static final float CHANNEL_MAXIMUM = 255.0f;

    /**
     * Holds the layer size of a texture array; its texels are not kept.
     */
    private static final class ImageTextureArray implements TextureArray {
        private final int width;
        private final int height;
        private final int layerCount;
        private final @NotNull TextureFormat format;

        private @NotNull TextureSampling sampling;

        private ImageTextureArray(int width, int height, int layerCount, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
            this.width      = width;
            this.height     = height;
            this.layerCount = layerCount;
            this.format     = format;

            this.sampling = sampling;
        }

        @Override
        public @NotNull TextureFormat getFormat() {
            return this.format;
        }

        @Override
        public int getWidth() {
            return this.width;
        }

        @Override
        public int getHeight() {
            return this.height;
        }

        @Override
        public int getLayerCount() {
            return this.layerCount;
        }

        @Override
        public @NotNull TextureSampling getSampling() {
            return this.sampling;
        }

        @Override
        public void setSampling(@NotNull TextureSampling sampling) {
            this.sampling = sampling;
        }

        @Override
        public void writeLayer(int layer, @NotNull ByteBuffer texels) {
            if (layer < 0 || layer >= this.layerCount) {
                throw Exceptions.newIndexOutOfBoundsException("Layer {0} is outside {1} layers.", layer, this.layerCount);
            }

            int size = this.format.getDataSize(this.width, this.height);

            if (texels.remaining() < size) {
                throw Exceptions.newIllegalArgumentException("A layer needs {0} bytes, not {1}.", size, texels.remaining());
            }
        }

        @Override
        public void close() {
        }
    }

    /**
     * Holds the texel count of a texture buffer; its texels are not kept.
     */
    private static final class ImageTextureBuffer implements TextureBuffer {
        private final @NotNull TextureFormat format;

        private int texelCount;

        private ImageTextureBuffer(@NotNull TextureFormat format) {
            this.format = format;

            this.texelCount = 0;
        }

        @Override
        public @NotNull TextureFormat getFormat() {
            return this.format;
        }

        @Override
        public int getTexelCount() {
            return this.texelCount;
        }

        @Override
        public void write(@NotNull ByteBuffer texels) {
            if (texels.remaining() % this.format.getUnitBytes() != 0) {
                throw Exceptions.newIllegalArgumentException("{0} bytes are not whole {1} texels.", texels.remaining(), this.format);
            }

            this.texelCount = texels.remaining() / this.format.getUnitBytes();
        }

        @Override
        public void close() {
        }
    }

    /**
     * Holds the uniform handles of a program that runs nowhere: their values are ignored.
     */
    private static final class ImageShaderProgram implements ShaderProgram {
        private final @NotNull String name;

        private ImageShaderProgram(@NotNull String name) {
            this.name = name;
        }

        @Override
        public @NotNull String getName() {
            return this.name;
        }

        @Override
        public @NotNull IntUniform getIntUniform(@NotNull String name) {
            return value -> {
            };
        }

        @Override
        public @NotNull FloatUniform getFloatUniform(@NotNull String name) {
            return value -> {
            };
        }

        @Override
        public @NotNull Vector2Uniform getVector2Uniform(@NotNull String name) {
            return (x, y) -> {
            };
        }

        @Override
        public @NotNull Vector4Uniform getVector4Uniform(@NotNull String name) {
            return (x, y, z, w) -> {
            };
        }

        @Override
        public void close() {
        }
    }

    /**
     * Holds the capacity of a vertex buffer; its vertices are not kept.
     */
    private static final class ImageVertexBuffer implements VertexBuffer {
        private final @NotNull VertexLayout layout;

        private int capacity;

        private ImageVertexBuffer(@NotNull VertexLayout layout) {
            this.layout = layout;

            this.capacity = 0;
        }

        @Override
        public @NotNull VertexLayout getLayout() {
            return this.layout;
        }

        @Override
        public int getCapacity() {
            return this.capacity;
        }

        @Override
        public void allocate(int vertexCount) {
            if (vertexCount < 0) {
                throw Exceptions.newIllegalArgumentException("A vertex buffer holds no negative count: {0}", vertexCount);
            }

            this.capacity = vertexCount;
        }

        @Override
        public void write(int firstVertex, @NotNull FloatBuffer vertices) {
            int count = this.countVertices(vertices);

            if (firstVertex < 0 || firstVertex + count > this.capacity) {
                throw Exceptions.newIndexOutOfBoundsException("Vertices {0} to {1} are outside {2}.", firstVertex, firstVertex + count, this.capacity);
            }
        }

        @Override
        public void replace(@NotNull FloatBuffer vertices) {
            this.capacity = this.countVertices(vertices);
        }

        private int countVertices(@NotNull FloatBuffer vertices) {
            if (vertices.remaining() % this.layout.getStride() != 0) {
                throw Exceptions.newIllegalArgumentException("{0} floats are not whole vertices of {1}.", vertices.remaining(), this.layout);
            }

            return vertices.remaining() / this.layout.getStride();
        }

        @Override
        public void close() {
        }
    }

    /**
     * Holds timestamps that read {@code 0}.
     */
    private static final class ImageTimestamps implements GpuTimestamps {
        private final int count;

        private ImageTimestamps(int count) {
            this.count = count;
        }

        @Override
        public int getCount() {
            return this.count;
        }

        @Override
        public void write(int index) {
        }

        @Override
        public boolean isAvailable(int index) {
            return true;
        }

        @Override
        public long read(int index) {
            return 0;
        }

        @Override
        public void close() {
        }
    }

    /**
     * Clears and copies the pictures of a target; draws run no shader.
     */
    private final class ImageRenderPass implements RenderPass {
        private @Nullable ImageRenderTarget target;
        private int @Nullable [] scissor;
        private @Nullable ShaderProgram program;

        private ImageRenderPass() {
            this.target  = null;
            this.scissor = null;
            this.program = null;
        }

        private void begin(@NotNull ImageRenderTarget target) {
            this.target  = target;
            this.scissor = null;
            this.program = null;
        }

        @Override
        public @NotNull RenderTarget getTarget() {
            return this.requireTarget();
        }

        @Override
        public void setViewport(int x, int y, int width, int height) {
            this.requireTarget();
        }

        @Override
        public void setScissor(int x, int y, int width, int height) {
            this.requireTarget();
            this.scissor = new int[]{x, y, width, height};
        }

        @Override
        public void clearScissor() {
            this.requireTarget();
            this.scissor = null;
        }

        @Override
        public void setBlendMode(@NotNull BlendMode mode) {
            this.requireTarget();
        }

        @Override
        public void setColorMask(int colorTarget, int mask) {
            this.requireTarget();
            requireColorTargetIndex(colorTarget);
        }

        @Override
        public void setProgram(@NotNull ShaderProgram program) {
            this.requireTarget();

            if (!(program instanceof ImageShaderProgram)) {
                throw Exceptions.newIllegalArgumentException("The program belongs to another device: {0}", program);
            }

            this.program = program;
        }

        @Override
        public void setTexture(int unit, @Nullable SampledTexture texture) {
            this.requireTarget();

            if (unit < 0 || unit >= MAXIMUM_TEXTURE_UNITS) {
                throw Exceptions.newIndexOutOfBoundsException("Texture unit {0} is outside {1}.", unit, MAXIMUM_TEXTURE_UNITS);
            }
        }

        @Override
        public void clear(int colorTarget, float red, float green, float blue, float alpha) {
            BufferedImage image = this.requireTarget().getImage(colorTarget);
            int[] area = this.scissor != null ? this.scissor : new int[]{0, 0, image.getWidth(), image.getHeight()};
            int left = Math.max(0, area[0]);
            int top = Math.max(0, area[1]);
            int right = Math.min(image.getWidth(), area[0] + area[2]);
            int bottom = Math.min(image.getHeight(), area[1] + area[3]);
            int color = Math.round(alpha * CHANNEL_MAXIMUM) << ARGB_ALPHA_SHIFT | Math.round(red * CHANNEL_MAXIMUM) << ARGB_RED_SHIFT |
                        Math.round(green * CHANNEL_MAXIMUM) << ARGB_GREEN_SHIFT | Math.round(blue * CHANNEL_MAXIMUM);

            for (int row = top; row < bottom; row++) {
                for (int column = left; column < right; column++) {
                    image.setRGB(column, row, color);
                }
            }

            this.requireTarget().invalidate(colorTarget);
        }

        @Override
        public void draw(@NotNull VertexBuffer vertices, int firstVertex, int vertexCount) {
            this.requireTarget();

            if (this.program == null) {
                throw Exceptions.newIllegalStateException("The pass draws without a program.");
            }

            if (firstVertex < 0 || firstVertex + vertexCount > vertices.getCapacity()) {
                throw Exceptions.newIndexOutOfBoundsException("Vertices {0} to {1} are outside {2}.", firstVertex, firstVertex + vertexCount,
                                                              vertices.getCapacity());
            }
        }

        @Override
        public void copyToTexture(int colorTarget, int sourceX, int sourceY,
                                  @NotNull Texture destination, int destinationX, int destinationY,
                                  int width, int height) {
            BufferedImage source = this.requireTarget().getImage(colorTarget);

            if (!(destination instanceof ImageTexture texture) || texture.getDevice() != ImageGraphicsDevice.this) {
                throw Exceptions.newIllegalArgumentException("The texture belongs to another device: {0}", destination);
            }

            int[] pixels = source.getRGB(sourceX, sourceY, width, height, null, 0, width);

            texture.getImage().setRGB(destinationX, destinationY, width, height, pixels, 0, width);
            texture.invalidate();
        }

        @Override
        public void end() {
            this.requireTarget();

            this.target  = null;
            this.program = null;
            ImageGraphicsDevice.this.passActive = false;
        }

        private @NotNull ImageRenderTarget requireTarget() {
            ImageRenderTarget current = this.target;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The pass has ended.");
            }

            return current;
        }
    }

    /**
     * Holds the color targets of the device: the window picture, or textures.
     */
    private final class ImageRenderTarget implements RenderTarget {
        private final boolean window;
        private final @Nullable ImageTexture @NotNull [] colorTargets;

        private ImageRenderTarget(boolean window) {
            this.window       = window;
            this.colorTargets = new ImageTexture[MAXIMUM_COLOR_TARGETS];
        }

        @Override
        public boolean isWindow() {
            return this.window;
        }

        @Override
        public int getWidth() {
            ImageTexture first = this.colorTargets[0];

            return this.window ? ImageGraphicsDevice.this.windowImage.getWidth() : first == null ? 0 : first.getWidth();
        }

        @Override
        public int getHeight() {
            ImageTexture first = this.colorTargets[0];

            return this.window ? ImageGraphicsDevice.this.windowImage.getHeight() : first == null ? 0 : first.getHeight();
        }

        @Override
        public @Nullable Texture getColorTarget(int index) {
            return this.colorTargets[requireColorTargetIndex(index)];
        }

        @Override
        public void setColorTarget(int index, @Nullable Texture texture) {
            requireColorTargetIndex(index);

            if (this.window) {
                throw Exceptions.newUnsupportedOperationException("The window target has no textures.");
            }

            if (texture == null) {
                this.colorTargets[index] = null;

                return;
            }

            if (!(texture instanceof ImageTexture imageTexture) || imageTexture.getDevice() != ImageGraphicsDevice.this ||
                texture.getFormat().isCompressed()) {
                throw Exceptions.newIllegalArgumentException("The texture is no color target of this device: {0}", texture);
            }

            this.colorTargets[index] = imageTexture;
        }

        private @NotNull BufferedImage getImage(int index) {
            if (this.window) {
                if (index != 0) {
                    throw Exceptions.newIndexOutOfBoundsException("The window has only color target 0, not {0}.", index);
                }

                return ImageGraphicsDevice.this.windowImage;
            }

            ImageTexture texture = this.colorTargets[requireColorTargetIndex(index)];

            if (texture == null) {
                throw Exceptions.newIndexOutOfBoundsException("Color target {0} is not set.", index);
            }

            return texture.getImage();
        }

        private void invalidate(int index) {
            ImageTexture texture = this.window ? null : this.colorTargets[index];

            if (texture != null) {
                texture.invalidate();
            }
        }

        @Override
        public void readPixels(int index, int x, int y, int width, int height, @NotNull ByteBuffer pixels) {
            BufferedImage image = this.getImage(index);

            if (pixels.remaining() < width * height * RGBA_BYTES) {
                throw Exceptions.newIllegalArgumentException("{0} by {1} pixels need {2} bytes, not {3}.", width, height, width * height * RGBA_BYTES,
                                                             pixels.remaining());
            }

            int[] argb = image.getRGB(x, y, width, height, null, 0, width);
            int position = pixels.position();

            for (int pixelIndex = 0; pixelIndex < argb.length; pixelIndex++) {
                int pixel = argb[pixelIndex];
                int offset = position + pixelIndex * RGBA_BYTES;

                pixels.put(offset, (byte) (pixel >>> ARGB_RED_SHIFT));
                pixels.put(offset + 1, (byte) (pixel >>> ARGB_GREEN_SHIFT));
                pixels.put(offset + 2, (byte) pixel);
                pixels.put(offset + 3, (byte) (pixel >>> ARGB_ALPHA_SHIFT & CHANNEL_MASK));
            }
        }

        @Override
        public void close() {
        }
    }

    private static int requireColorTargetIndex(int index) {
        if (index < 0 || index >= MAXIMUM_COLOR_TARGETS) {
            throw Exceptions.newIndexOutOfBoundsException("Color target {0} is outside {1}.", index, MAXIMUM_COLOR_TARGETS);
        }

        return index;
    }


    private final @NotNull BufferedImage windowImage;
    private final @NotNull GraphicsCapabilities capabilities;
    private final @NotNull ImageRenderTarget windowTarget;
    private final @NotNull ImageRenderPass pass;

    private boolean passActive;

    /**
     * Creates an {@link ImageGraphicsDevice} instance with a transparent window picture.
     *
     * @param width  the window width in pixels
     * @param height the window height in pixels
     * @throws IllegalArgumentException if a dimension is not positive
     */
    public ImageGraphicsDevice(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid image device size {0}x{1}", width, height);
        }

        this.windowImage  = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        this.capabilities = new GraphicsCapabilities(DESCRIPTION, MAXIMUM_TEXTURE_SIZE, MAXIMUM_TEXTURE_SIZE, MAXIMUM_TEXTURE_SIZE,
                                                     MAXIMUM_COLOR_TARGETS,
                                                     EnumSet.of(TextureFormat.RGBA8, TextureFormat.R8, TextureFormat.RG8, TextureFormat.RGBA32F));
        this.windowTarget = new ImageRenderTarget(true);
        this.pass         = new ImageRenderPass();

        this.passActive = false;
    }

    /**
     * @return the window picture, packed {@code 0xAARRGGBB}
     */
    public @NotNull BufferedImage getWindowImage() {
        return this.windowImage;
    }

    /**
     * @return the limits of the device
     */
    @Override
    public @NotNull GraphicsCapabilities getCapabilities() {
        return this.capabilities;
    }

    /**
     * @return the target of the window picture
     */
    @Override
    public @NotNull RenderTarget getWindowTarget() {
        return this.windowTarget;
    }


    /**
     * Creates an {@link ImageCanvas} instance that draws into the window picture, which it paints opaque black.
     *
     * @return the created {@link ImageCanvas} instance, closed by the caller
     */
    @Override
    public @NotNull ImageCanvas createCanvas() {
        return new ImageCanvas(this);
    }

    /**
     * Creates an {@link ImageTexture} instance with transparent texels.
     *
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the texel format
     * @param sampling the sampling
     * @return the created texture, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device does not take the format
     */
    @Override
    public @NotNull ImageTexture createTexture(int width, int height, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
        this.requireTextureSize(width, height);

        if (format.isCompressed() || format == TextureFormat.RGBA32F) {
            throw Exceptions.newIllegalArgumentException("The software device does not draw {0} textures.", format);
        }

        return new ImageTexture(this, width, height, format, sampling);
    }

    /**
     * Creates a {@link TextureArray} instance that keeps only its size.
     *
     * @param width      the width of a layer in texels
     * @param height     the height of a layer in texels
     * @param layerCount the number of layers
     * @param format     the texel format
     * @param sampling   the sampling
     * @return the created {@link TextureArray} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension or the layer count is not positive, or the device does not take the format
     */
    @Override
    public @NotNull TextureArray createTextureArray(int width, int height, int layerCount, @NotNull TextureFormat format,
                                                    @NotNull TextureSampling sampling) {
        this.requireTextureSize(width, height);

        if (layerCount <= 0 || !this.capabilities.isSupported(format)) {
            throw Exceptions.newIllegalArgumentException("The software device takes no {0} array of {1} layers.", format, layerCount);
        }

        return new ImageTextureArray(width, height, layerCount, format, sampling);
    }

    /**
     * Creates a {@link TextureBuffer} instance that keeps only its texel count.
     *
     * @param format the uncompressed texel format
     * @return the created {@link TextureBuffer} instance, closed by the caller
     * @throws IllegalArgumentException if the format is compressed
     */
    @Override
    public @NotNull TextureBuffer createTextureBuffer(@NotNull TextureFormat format) {
        if (format.isCompressed()) {
            throw Exceptions.newIllegalArgumentException("A texture buffer holds no {0} texels.", format);
        }

        return new ImageTextureBuffer(format);
    }

    /**
     * Creates a {@link RenderTarget} instance without color targets.
     *
     * @return the created {@link RenderTarget} instance, closed by the caller
     */
    @Override
    public @NotNull RenderTarget createRenderTarget() {
        return new ImageRenderTarget(false);
    }

    /**
     * Creates a {@link ShaderProgram} instance that runs nowhere; its sources are not compiled.
     *
     * @param name           the program name that the failure messages start with
     * @param vertexSource   the vertex stage source
     * @param fragmentSource the fragment stage source
     * @return the created {@link ShaderProgram} instance, closed by the caller
     */
    @Override
    public @NotNull ShaderProgram createShaderProgram(@NotNull String name, @NotNull String vertexSource, @NotNull String fragmentSource) {
        return new ImageShaderProgram(name);
    }

    /**
     * Creates a {@link VertexBuffer} instance that keeps only its capacity.
     *
     * @param layout the layout of the vertices
     * @param usage  how often the vertices change
     * @return the created {@link VertexBuffer} instance, closed by the caller
     */
    @Override
    public @NotNull VertexBuffer createVertexBuffer(@NotNull VertexLayout layout, @NotNull VertexBufferUsage usage) {
        return new ImageVertexBuffer(layout);
    }

    /**
     * Creates a {@link GpuTimestamps} instance whose timestamps read {@code 0}.
     *
     * @param count the number of timestamp slots
     * @return the created {@link GpuTimestamps} instance, closed by the caller
     */
    @Override
    public @NotNull GpuTimestamps createTimestamps(int count) {
        return new ImageTimestamps(count);
    }

    /**
     * Creates a {@link SharedGraphicsContext} instance for a loader thread.
     *
     * @return {@code null}: the software device has none to share
     */
    @Override
    public @Nullable SharedGraphicsContext createSharedContext() {
        return null;
    }


    /**
     * Begins a pass that clears and copies the target's pictures.
     *
     * @param target the target of this device
     * @return the pass, valid until its {@link RenderPass#end}
     * @throws IllegalArgumentException if the target belongs to another device
     * @throws IllegalStateException    if a pass runs
     */
    @Override
    public @NotNull RenderPass beginPass(@NotNull RenderTarget target) {
        if (!(target instanceof ImageRenderTarget imageTarget) || target != this.windowTarget && imageTarget.window) {
            throw Exceptions.newIllegalArgumentException("The target belongs to another device: {0}", target);
        }

        if (this.passActive) {
            throw Exceptions.newIllegalStateException("A pass runs on the device.");
        }

        this.passActive = true;
        this.pass.begin(imageTarget);

        return this.pass;
    }

    /**
     * Submits the commands issued so far: a software device has none pending.
     */
    @Override
    public void flush() {
    }

    private void requireTextureSize(int width, int height) {
        if (width <= 0 || height <= 0 || width > MAXIMUM_TEXTURE_SIZE || height > MAXIMUM_TEXTURE_SIZE) {
            throw Exceptions.newIllegalArgumentException("A texture of {0} by {1} is outside 1 to {2}.", width, height, MAXIMUM_TEXTURE_SIZE);
        }
    }
}
