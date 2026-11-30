package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.engine.client.render.BlendFactor;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFilter;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.TextureWrap;
import org.fogofwarlabs.sc4j.engine.client.render.VertexBufferUsage;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.opengl.EXTTextureCompressionS3TC;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Maps the engine's render enums to OpenGL constants and copies heap buffers into native memory for the OpenGL calls of the device.
 */
final class GlFormatUtils {
    /**
     * Returns the sized internal format of a texture format.
     *
     * @param format the texture format
     * @return the OpenGL internal format
     */
    static int toInternalFormat(@NotNull TextureFormat format) {
        return switch (format) {
            case RGBA8 -> GL_RGBA8;
            case R8 -> GL_R8;
            case RG8 -> GL_RG8;
            case RGBA32F -> GL_RGBA32F;
            case BC1 -> EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT1_EXT;
            case BC2 -> EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT3_EXT;
            case BC3 -> EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT5_EXT;
        };
    }

    /**
     * Returns the pixel transfer format of an uncompressed texture format.
     *
     * @param format the uncompressed texture format
     * @return the OpenGL pixel format
     */
    static int toPixelFormat(@NotNull TextureFormat format) {
        return switch (format) {
            case R8 -> GL_RED;
            case RG8 -> GL_RG;
            default -> GL_RGBA;
        };
    }

    /**
     * Returns the pixel transfer type of an uncompressed texture format.
     *
     * @param format the uncompressed texture format
     * @return the OpenGL component type
     */
    static int toPixelType(@NotNull TextureFormat format) {
        return format == TextureFormat.RGBA32F ? GL_FLOAT : GL_UNSIGNED_BYTE;
    }

    /**
     * Returns the OpenGL blend factor of an engine blend factor.
     *
     * @param factor the blend factor
     * @return the OpenGL blend factor
     */
    static int toBlendFactor(@NotNull BlendFactor factor) {
        return switch (factor) {
            case ZERO -> GL_ZERO;
            case ONE -> GL_ONE;
            case SOURCE_COLOR -> GL_SRC_COLOR;
            case ONE_MINUS_SOURCE_COLOR -> GL_ONE_MINUS_SRC_COLOR;
            case SOURCE_ALPHA -> GL_SRC_ALPHA;
            case ONE_MINUS_SOURCE_ALPHA -> GL_ONE_MINUS_SRC_ALPHA;
            case DESTINATION_COLOR -> GL_DST_COLOR;
            case ONE_MINUS_DESTINATION_COLOR -> GL_ONE_MINUS_DST_COLOR;
            case DESTINATION_ALPHA -> GL_DST_ALPHA;
            case ONE_MINUS_DESTINATION_ALPHA -> GL_ONE_MINUS_DST_ALPHA;
        };
    }

    /**
     * Returns the OpenGL buffer usage hint of a vertex buffer usage.
     *
     * @param usage the vertex buffer usage
     * @return the OpenGL usage hint
     */
    static int toBufferUsage(@NotNull VertexBufferUsage usage) {
        return switch (usage) {
            case STATIC -> GL_STATIC_DRAW;
            case DYNAMIC -> GL_DYNAMIC_DRAW;
            case STREAM -> GL_STREAM_DRAW;
        };
    }

    /**
     * Sets the filters and wrap of the texture bound to a target of the active texture unit; it has one level.
     *
     * @param target   the OpenGL texture target
     * @param sampling the sampling
     */
    static void applySampling(int target, @NotNull TextureSampling sampling) {
        int wrap = sampling.getWrap() == TextureWrap.REPEAT ? GL_REPEAT : GL_CLAMP_TO_EDGE;

        glTexParameteri(target, GL_TEXTURE_MIN_FILTER, sampling.getMinification() == TextureFilter.LINEAR ? GL_LINEAR : GL_NEAREST);
        glTexParameteri(target, GL_TEXTURE_MAG_FILTER, sampling.getMagnification() == TextureFilter.LINEAR ? GL_LINEAR : GL_NEAREST);
        glTexParameteri(target, GL_TEXTURE_WRAP_S, wrap);
        glTexParameteri(target, GL_TEXTURE_WRAP_T, wrap);
        glTexParameteri(target, GL_TEXTURE_MAX_LEVEL, 0);
    }

    /**
     * Returns bytes in native memory: the buffer itself when it is direct, a direct copy of its remaining bytes otherwise.
     *
     * @param buffer the bytes from the buffer's position to its limit
     * @param length the bytes the call reads
     * @return a direct buffer whose position starts the bytes
     */
    static @NotNull ByteBuffer toDirect(@NotNull ByteBuffer buffer, int length) {
        if (buffer.isDirect()) {
            return buffer.slice(buffer.position(), length);
        }

        ByteBuffer copy = ByteBuffer.allocateDirect(length).order(ByteOrder.nativeOrder());

        copy.put(0, buffer, buffer.position(), length);

        return copy;
    }

    /**
     * Returns floats in native memory: the buffer itself when it is direct, a direct copy of its remaining floats otherwise.
     *
     * @param buffer the floats from the buffer's position to its limit
     * @return a direct buffer of the remaining floats
     */
    static @NotNull FloatBuffer toDirect(@NotNull FloatBuffer buffer) {
        if (buffer.isDirect()) {
            return buffer.slice();
        }

        FloatBuffer copy = ByteBuffer.allocateDirect(buffer.remaining() * Float.BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer();

        copy.put(0, buffer, buffer.position(), buffer.remaining());

        return copy;
    }

    private GlFormatUtils() {
    }
}
