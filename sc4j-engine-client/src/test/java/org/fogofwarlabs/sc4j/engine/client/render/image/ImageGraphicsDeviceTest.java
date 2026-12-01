package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.ShaderLanguage;
import org.fogofwarlabs.sc4j.engine.client.render.ShaderProgram;
import org.fogofwarlabs.sc4j.engine.client.render.ShaderSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the software device creates shader programs only of the languages its capabilities list.
 */
final class ImageGraphicsDeviceTest {
    private static final int SIZE = 1;
    private static final @NotNull String NAME = "Test";
    private static final @NotNull String SOURCE_TEXT = "void main() {}";
    /**
     * A GLSL version the software device does not list.
     */
    private static final int UNLISTED_GLSL_VERSION = 450;

    @Test
    void create_shader_program_should_take_only_the_listed_languages() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        ShaderSource listed = new ShaderSource(ShaderLanguage.GLSL_330, SOURCE_TEXT, SOURCE_TEXT);
        ShaderSource unlisted = new ShaderSource(ShaderLanguage.of(ShaderLanguage.GLSL, UNLISTED_GLSL_VERSION), SOURCE_TEXT, SOURCE_TEXT);

        try (ShaderProgram program = device.createShaderProgram(NAME, listed)) {
            Assertions.assertEquals(NAME, program.getName());
        }

        Assertions.assertTrue(device.getCapabilities().getShaderLanguages().contains(ShaderLanguage.GLSL_330));
        Assertions.assertThrows(IllegalArgumentException.class, () -> device.createShaderProgram(NAME, unlisted));
    }
}
