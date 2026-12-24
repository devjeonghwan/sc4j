package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasState;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the software canvas adds a team colour through a mask on the CPU, draws into no window target but its own device's, blends in
 * every mode and restores its saved drawing state.
 */
final class ImageCanvasTest {
    private static final int SIZE = 1;
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    /**
     * The picture's pixel, packed {@code 0xAARRGGBB}.
     */
    private static final int PIXEL = 0xFF204060;
    /**
     * The mask's pixel: a weight of {@code 128} in every channel.
     */
    private static final int HALF_WEIGHT_MASK = 0xFF808080;
    private static final int TEAM_COLOR = 0x4080C0;
    /**
     * The pixel plus half of the team colour in each channel.
     */
    private static final int MASKED_PIXEL = 0xFF4080C0;
    /**
     * The present pixel, a drawn colour of half alpha packed {@code 0xRRGGBBAA} and the present pixel with half of the drawn colour added.
     */
    private static final int PRESENT_PIXEL = 0xFF204060;
    private static final int HALF_ALPHA_GREY = 0x40404080;
    private static final int ADDED_PIXEL = 0xFF406080;

    private static final float HALF = 0.5f;

    @Test
    void draw_texture_should_add_the_team_colour_weighted_by_the_mask() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        Texture texture = canvas.uploadTexture(SIZE, SIZE, new int[]{PIXEL}, TextureSampling.PICTURE);
        Texture mask = canvas.uploadTexture(SIZE, SIZE, new int[]{HALF_WEIGHT_MASK}, TextureSampling.PICTURE);

        canvas.begin(SIZE, SIZE);
        canvas.drawTexture(texture, mask, TEAM_COLOR, 0, 0, SIZE, SIZE, 0, 0, 1, 1, OPAQUE_WHITE);
        canvas.end();

        Assertions.assertTrue(canvas.supportsTeamColorMask());
        Assertions.assertEquals(MASKED_PIXEL, canvas.getImage().getRGB(0, 0));
    }

    @Test
    void begin_should_refuse_the_window_target_of_another_device() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        RenderTarget otherWindow = new ImageGraphicsDevice(SIZE, SIZE).getWindowTarget();

        Assertions.assertThrows(IllegalArgumentException.class, () -> canvas.begin(otherWindow, SIZE, SIZE));
        Assertions.assertDoesNotThrow(() -> canvas.begin(canvas.getDevice().getWindowTarget(), SIZE, SIZE));

        canvas.end();
    }

    @Test
    void additive_blending_should_add_the_drawn_colour_weighted_by_its_alpha_and_keep_the_alpha() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        Texture present = canvas.uploadTexture(SIZE, SIZE, new int[]{PRESENT_PIXEL}, TextureSampling.PICTURE);

        canvas.begin(SIZE, SIZE);
        canvas.drawTexture(present, 0, 0, SIZE, SIZE, OPAQUE_WHITE);
        canvas.setBlendMode(BlendMode.ADDITIVE);
        canvas.fillRectangle(0, 0, SIZE, SIZE, HALF_ALPHA_GREY);
        canvas.end();

        Assertions.assertEquals(ADDED_PIXEL, canvas.getImage().getRGB(0, 0));
    }

    @Test
    void closing_a_saved_state_should_restore_the_opacity_and_blend_mode_and_close_the_later_states() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);

        canvas.begin(SIZE, SIZE);

        CanvasState outer = canvas.save();

        canvas.setOpacity(HALF);
        canvas.setBlendMode(BlendMode.MULTIPLY);
        canvas.translate(SIZE, SIZE);

        CanvasState inner = canvas.save();

        canvas.setBlendMode(BlendMode.ADDITIVE);
        outer.close();

        Assertions.assertEquals(1, canvas.getOpacity());
        Assertions.assertEquals(BlendMode.ALPHA_COVERAGE, canvas.getBlendMode());

        canvas.setOpacity(HALF);
        inner.close();

        Assertions.assertEquals(HALF, canvas.getOpacity(), "a state closed with an earlier one restores nothing");
        Assertions.assertThrows(IllegalArgumentException.class, () -> canvas.setOpacity(2));

        CanvasState ended = canvas.save();

        canvas.end();
        canvas.begin(SIZE, SIZE);

        Assertions.assertEquals(1, canvas.getOpacity(), "every drawing starts at full opacity");

        canvas.setBlendMode(BlendMode.PREMULTIPLIED);
        ended.close();

        Assertions.assertEquals(BlendMode.PREMULTIPLIED, canvas.getBlendMode(), "a state of an ended drawing restores nothing");

        canvas.end();
    }
}
