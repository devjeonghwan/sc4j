package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

/**
 * Tests that the engine default look shows the names, hotkeys and team colours its builder sets, and the defaults of the look contract
 * otherwise, and that its font holds the characters of the texts a mod adds, keeps a clear gap around every glyph of its image and draws pixel
 * snapped by default.
 */
final class StandardLookTest {
    private static final @NotNull List<@NotNull Integer> TEAM_COLORS = List.of(0x2060C0, 0xC04020);

    private static final int EXTRA_CHARACTER = 0x0100;
    private static final @NotNull String EXTRA_TEXT = "Watch " + Character.toString(EXTRA_CHARACTER);

    private static final @NotNull UnitType WORKER = UnitType.KIND.create(ContentId.of("test", "worker"));

    private static final @NotNull List<@NotNull Locale> FONT_LOCALES = List.of(Locale.ENGLISH, Locale.KOREAN);

    private static @NotNull CommandHotkeys createHotkeys() {
        CommandHotkeys hotkeys = new CommandHotkeys();

        hotkeys.setHotkey(WORKER, Hotkey.of(Key.W));

        return hotkeys;
    }

    private static boolean isTouching(@NotNull FontGlyph glyph, @NotNull FontGlyph other) {
        return glyph.getImageX() - 1 < other.getImageX() + other.getWidth() && other.getImageX() < glyph.getImageX() + glyph.getWidth() + 1 &&
               glyph.getImageY() - 1 < other.getImageY() + other.getHeight() && other.getImageY() < glyph.getImageY() + glyph.getHeight() + 1;
    }


    @Test
    void build_should_create_a_look_with_the_set_names_hotkeys_and_team_colors() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
             StandardLook look = new StandardLook.Builder(canvas.getDevice(), Locale.ENGLISH).setNames(type -> "Worker")
                                                                                 .setHotkeys(StandardLookTest::createHotkeys)
                                                                                 .setTeamColors(TEAM_COLORS)
                                                                                 .build()) {
            Assertions.assertEquals("Worker", look.getNames().getName(WORKER));
            Assertions.assertEquals(Hotkey.of(Key.W), look.createHotkeys().findHotkey(WORKER));
            Assertions.assertNotSame(look.createHotkeys(), look.createHotkeys(), "every command card gets its own hotkeys");
            Assertions.assertEquals(TEAM_COLORS, look.getTeamColors());
        }
    }

    @Test
    void a_look_without_settings_has_the_default_names_hotkeys_and_team_colors() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
             StandardLook look = new StandardLook(canvas.getDevice(), Locale.ENGLISH)) {
            Assertions.assertEquals("worker", look.getNames().getName(WORKER));
            Assertions.assertNull(look.createHotkeys().findHotkey(WORKER));
            Assertions.assertEquals(Hotkey.of(Key.R), look.createHotkeys().getRallyHotkey());
            Assertions.assertEquals(StandardGameView.DEFAULT_TEAM_COLORS, look.getTeamColors());
        }
    }

    @Test
    void set_team_colors_should_refuse_an_empty_list() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT)) {
            StandardLook.Builder builder = new StandardLook.Builder(canvas.getDevice(), Locale.ENGLISH);

            Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setTeamColors(List.of()));
        }
    }

    @Test
    void create_font_face_should_hold_the_characters_of_the_given_texts() {
        FontFace withTexts = StandardLook.createFontFace(Locale.ENGLISH, List.of(EXTRA_TEXT));
        FontFace withoutTexts = StandardLook.createFontFace(Locale.ENGLISH);

        Assertions.assertNotNull(withTexts.findGlyph(EXTRA_CHARACTER));
        Assertions.assertNull(withoutTexts.findGlyph(EXTRA_CHARACTER));
    }

    @Test
    void create_font_face_should_keep_a_clear_gap_around_every_glyph() {
        for (Locale locale : FONT_LOCALES) {
            FontFace face = StandardLook.createFontFace(locale);
            List<FontGlyph> glyphs = face.getGlyphs().stream().filter(glyph -> glyph.getWidth() > 0 && glyph.getHeight() > 0).toList();
            boolean[] stored = new boolean[face.getImageWidth() * face.getImageHeight()];

            for (FontGlyph glyph : glyphs) {
                for (FontGlyph other : glyphs) {
                    Assertions.assertFalse(glyph != other && isTouching(glyph, other),
                                           () -> String.format("%s: glyph U+%04X touches glyph U+%04X", locale, glyph.getCodePoint(),
                                                               other.getCodePoint()));
                }

                for (int y = glyph.getImageY(); y < glyph.getImageY() + glyph.getHeight(); y++) {
                    for (int x = glyph.getImageX(); x < glyph.getImageX() + glyph.getWidth(); x++) {
                        stored[y * face.getImageWidth() + x] = true;
                    }
                }
            }

            for (int offset = 0; offset < stored.length; offset++) {
                int pixel = offset;

                Assertions.assertTrue(stored[offset] || face.getPixels().getValue(pixel % face.getImageWidth(), pixel / face.getImageWidth()) == 0,
                                      () -> String.format("%s: pixel %d, %d of the glyph image is in no glyph", locale, pixel % face.getImageWidth(),
                                                          pixel / face.getImageWidth()));
            }
        }
    }

    @Test
    void build_should_create_a_font_that_holds_the_characters_of_the_set_texts() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
             StandardLook look = new StandardLook.Builder(canvas.getDevice(), Locale.ENGLISH).setTexts(List.of(EXTRA_TEXT)).build()) {
            BitmapFont font = Assertions.assertInstanceOf(BitmapFont.class, look.getFont());

            Assertions.assertNotNull(font.getFace().findGlyph(EXTRA_CHARACTER));
        }
    }

    @Test
    void the_font_of_a_look_draws_pixel_snapped_by_default() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
             StandardLook look = new StandardLook(canvas.getDevice(), Locale.ENGLISH)) {
            Assertions.assertTrue(look.getFont().getDefaultStyle().isPixelSnapped());
        }
    }
}
