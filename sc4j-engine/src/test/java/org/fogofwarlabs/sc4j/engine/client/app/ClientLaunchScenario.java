package org.fogofwarlabs.sc4j.engine.client.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.TextColorHook;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Creates the parts of an offscreen engine client: the host of a small mod without simulation booted in the test's process, an image
 * canvas, a silent audio mixer and a font whose printable ASCII glyphs are filled squares.
 */
public final class ClientLaunchScenario {
    /**
     * The width of the offscreen frames.
     */
    public static final int WIDTH = 800;
    /**
     * The height of the offscreen frames.
     */
    public static final int HEIGHT = 600;

    private static final int GLYPH_SIZE = 4;
    private static final int GLYPH_ADVANCE = 5;
    private static final int LINE_HEIGHT = 6;
    private static final char FIRST_GLYPH = '!';
    private static final char LAST_GLYPH = '~';
    private static final @NotNull String MANIFEST = "{\"format\": 1, \"id\": \"scenes\", \"name\": {\"en\": \"Scenes\"}, \"version\": \"1.0.0\"," +
                                                    " \"engine\": \"0.1\", \"entry\": \"org.example.ScenesMod\"}";

    /**
     * Registers the given replay formats and nothing else.
     */
    private static final class ScenesMod implements Mod {
        private final @NotNull List<@NotNull GameFileFormat<?>> replayFormats;

        private ScenesMod(@NotNull List<@NotNull GameFileFormat<?>> replayFormats) {
            this.replayFormats = List.copyOf(replayFormats);
        }

        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            for (GameFileFormat<?> format : this.replayFormats) {
                registration.registerReplayFormat(identity -> format);
            }
        }

        @Override
        public void close() {
            // The test mod opened nothing.
        }
    }

    /**
     * Boots a mod without simulation that registers the given replay formats, its install in a folder.
     *
     * @param folder        the folder of the test install
     * @param replayFormats the mod's replay formats
     * @return the created {@link ModHost} instance, closed by the caller
     * @throws ModException if the mod cannot be booted
     * @throws IOException  if the storage folder cannot be created
     */
    public static @NotNull ModHost openHost(@NotNull Path folder, @NotNull List<@NotNull GameFileFormat<?>> replayFormats) throws ModException, IOException {
        try {
            return TestModHost.open(ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)), new ScenesMod(replayFormats), folder);
        } catch (ManifestException | SettingValuesException exception) {
            throw Exceptions.newIllegalStateException(exception, "The test mod cannot be booted: {0}", exception.getMessage());
        }
    }

    /**
     * Creates a {@link SceneClient} instance of a windowed run on an image canvas of {@link #WIDTH} by {@link #HEIGHT} with a silent audio mixer.
     *
     * @param host   the host of the mod
     * @param canvas the canvas
     * @return the created {@link SceneClient} instance
     */
    public static @NotNull SceneClient createClient(@NotNull ModHost host, @NotNull ImageCanvas canvas) {
        return new SceneClient(host.getRun(), LaunchRequest.CLIENT, canvas, new AudioMixer(new SilentAudioDevice(System::currentTimeMillis)));
    }

    /**
     * Creates a {@link BitmapFont} instance whose printable ASCII glyphs are all one filled square.
     *
     * @param canvas the canvas the font draws on
     * @return the created {@link BitmapFont} instance
     */
    public static @NotNull BitmapFont createFont(@NotNull ImageCanvas canvas) {
        byte[] alphas = new byte[GLYPH_SIZE * GLYPH_SIZE];
        List<FontGlyph> glyphs = new ArrayList<>();

        Arrays.fill(alphas, (byte) -1);
        glyphs.add(new FontGlyph(' ', GLYPH_ADVANCE, 0, 0, 0, 0, 0, 0));

        for (char character = FIRST_GLYPH; character <= LAST_GLYPH; character++) {
            glyphs.add(new FontGlyph(character, GLYPH_ADVANCE, 0, 0, GLYPH_SIZE, GLYPH_SIZE, 0, 0));
        }

        return new BitmapFont(canvas, new FontFace(LINE_HEIGHT, GLYPH_SIZE, PixelLayer.ofAlpha(alphas), glyphs), TextColorHook.NONE);
    }

    private ClientLaunchScenario() {
    }
}
