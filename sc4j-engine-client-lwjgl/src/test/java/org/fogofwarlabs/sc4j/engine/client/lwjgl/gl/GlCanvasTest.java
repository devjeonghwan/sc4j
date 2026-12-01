package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.engine.client.lwjgl.HiddenWindowScenario;
import org.fogofwarlabs.sc4j.engine.client.render.DeviceCanvas;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.text.GlyphAtlas;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.lwjgl.opengl.GL11C.*;

/**
 * Tests the OpenGL canvas on a hidden window: the target size, uploaded textures, drawing into a render target, the clip of a drawing and
 * distance field glyphs of an atlas.
 */
final class GlCanvasTest {
    private static final int RED_ARGB = 0xFFFF0000;
    private static final int BLUE_ARGB = 0xFF0000FF;
    private static final int OPAQUE_WHITE = -1;
    private static final int TARGET_SIZE = 8;
    private static final int GLYPH_SIZE = 4;
    private static final int COORDINATE_SCALE = 2;

    private static final int DRAWING_CLIP_START = 2;
    private static final int DRAWING_CLIP_SIZE = 4;
    private static final int INNER_CLIP_SIZE = 3;
    private static final int SCISSOR_BOX_VALUES = 4;

    private static int @NotNull [] readScissorBox() {
        int[] box = new int[SCISSOR_BOX_VALUES];

        glGetIntegerv(GL_SCISSOR_BOX, box);

        return box;
    }


    @Test
    void begin_should_take_the_target_size() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas()) {
                canvas.begin(HiddenWindowScenario.SIZE, HiddenWindowScenario.SIZE);
                canvas.end();

                Assertions.assertEquals(HiddenWindowScenario.SIZE, canvas.getWidth());
            }
        });
    }

    @Test
    void upload_texture_should_keep_the_size_and_close_once() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas()) {
                Texture texture = canvas.uploadTexture(2, 1, new int[]{RED_ARGB, BLUE_ARGB});

                Assertions.assertEquals(2, texture.getWidth());
                Assertions.assertEquals(TextureFormat.RGBA8, texture.getFormat());

                texture.close();
                texture.close();
            }
        });
    }

    @Test
    void begin_with_a_clip_should_keep_every_clip_of_the_drawing_inside_it() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(TARGET_SIZE, TARGET_SIZE, TextureFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget()) {
                target.setColorTarget(0, layer);
                canvas.begin(target, TARGET_SIZE, TARGET_SIZE, DRAWING_CLIP_START, DRAWING_CLIP_START, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE);

                int drawingBottom = TARGET_SIZE - DRAWING_CLIP_START - DRAWING_CLIP_SIZE;

                Assertions.assertTrue(glIsEnabled(GL_SCISSOR_TEST));
                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, drawingBottom, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE}, readScissorBox());

                canvas.setClip(0, 0, INNER_CLIP_SIZE, INNER_CLIP_SIZE);

                int innerSize = INNER_CLIP_SIZE - DRAWING_CLIP_START;

                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, TARGET_SIZE - INNER_CLIP_SIZE, innerSize, innerSize}, readScissorBox(),
                                             "a clip is limited to the drawing's clip");

                canvas.setClip(0, 0, -1, -1);

                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, drawingBottom, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE}, readScissorBox(),
                                             "a lifted clip returns to the drawing's clip");

                canvas.end();
                canvas.begin(target, TARGET_SIZE, TARGET_SIZE);

                Assertions.assertFalse(glIsEnabled(GL_SCISSOR_TEST), "a drawing begun without a clip has none");

                canvas.end();

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void canvas_draws_into_a_target_and_draws_the_target_and_glyphs_on_the_window() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(TARGET_SIZE, TARGET_SIZE, TextureFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget();
                 GlyphAtlas atlas = new GlyphAtlas(device)) {
                GlyphAtlas.Slot slot = atlas.add(new byte[GLYPH_SIZE * GLYPH_SIZE], GLYPH_SIZE, GLYPH_SIZE);

                Assertions.assertNotNull(slot);

                target.setColorTarget(0, layer);
                canvas.begin(target, TARGET_SIZE * COORDINATE_SCALE, TARGET_SIZE * COORDINATE_SCALE);

                Assertions.assertEquals(1.0f / COORDINATE_SCALE, canvas.getPixelScale());

                canvas.fillRectangle(0, 0, TARGET_SIZE, TARGET_SIZE, OPAQUE_WHITE);
                canvas.end();

                atlas.upload();
                canvas.begin(HiddenWindowScenario.SIZE, HiddenWindowScenario.SIZE);
                canvas.drawTexture(layer, 0, 0, TARGET_SIZE, TARGET_SIZE, 0, 1, 1, 0, OPAQUE_WHITE);
                canvas.drawDistanceField(slot.getPage(), 0, 0, GLYPH_SIZE, GLYPH_SIZE, 0, 0, 1, 1, OPAQUE_WHITE, 1, 1);
                canvas.end();

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }
}
