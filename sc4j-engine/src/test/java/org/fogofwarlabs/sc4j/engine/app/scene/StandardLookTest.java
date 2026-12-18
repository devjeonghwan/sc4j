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
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

/**
 * Tests that the engine default look shows the names, hotkeys and team colours its builder sets, and the defaults of the look contract
 * otherwise, and that its font holds the characters of the texts a mod adds and draws pixel snapped by default.
 */
final class StandardLookTest {
    private static final @NotNull List<@NotNull Integer> TEAM_COLORS = List.of(0x2060C0, 0xC04020);

    private static final int EXTRA_CHARACTER = 0x0100;
    private static final @NotNull String EXTRA_TEXT = "Watch " + Character.toString(EXTRA_CHARACTER);

    private static final @NotNull UnitType WORKER = UnitType.KIND.create(ContentId.of("test", "worker"));

    private static @NotNull CommandHotkeys createHotkeys() {
        CommandHotkeys hotkeys = new CommandHotkeys();

        hotkeys.setHotkey(WORKER, Hotkey.of(Key.W));

        return hotkeys;
    }


    @Test
    void build_should_create_a_look_with_the_set_names_hotkeys_and_team_colors() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
             StandardLook look = new StandardLook.Builder(canvas, Locale.ENGLISH).setNames(type -> "Worker")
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
             StandardLook look = new StandardLook(canvas, Locale.ENGLISH)) {
            Assertions.assertEquals("worker", look.getNames().getName(WORKER));
            Assertions.assertNull(look.createHotkeys().findHotkey(WORKER));
            Assertions.assertEquals(Hotkey.of(Key.R), look.createHotkeys().getRallyHotkey());
            Assertions.assertEquals(StandardGameView.DEFAULT_TEAM_COLORS, look.getTeamColors());
        }
    }

    @Test
    void set_team_colors_should_refuse_an_empty_list() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT)) {
            StandardLook.Builder builder = new StandardLook.Builder(canvas, Locale.ENGLISH);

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
    void build_should_create_a_font_that_holds_the_characters_of_the_set_texts() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
             StandardLook look = new StandardLook.Builder(canvas, Locale.ENGLISH).setTexts(List.of(EXTRA_TEXT)).build()) {
            BitmapFont font = Assertions.assertInstanceOf(BitmapFont.class, look.getFont());

            Assertions.assertNotNull(font.getFace().findGlyph(EXTRA_CHARACTER));
        }
    }

    @Test
    void the_font_of_a_look_draws_pixel_snapped_by_default() {
        try (ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
             StandardLook look = new StandardLook(canvas, Locale.ENGLISH)) {
            Assertions.assertTrue(look.getFont().getDefaultStyle().isPixelSnapped());
        }
    }
}
