package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

/**
 * Tests that the default font face holds the characters of the texts a mod adds.
 */
final class StandardLookTest {
    private static final int EXTRA_CHARACTER = 0x0100;

    @Test
    void create_font_face_should_hold_the_characters_of_the_given_texts() {
        FontFace withTexts = StandardLook.createFontFace(Locale.ENGLISH, List.of("Watch " + Character.toString(EXTRA_CHARACTER)));
        FontFace withoutTexts = StandardLook.createFontFace(Locale.ENGLISH);

        Assertions.assertNotNull(withTexts.findGlyph(EXTRA_CHARACTER));
        Assertions.assertNull(withoutTexts.findGlyph(EXTRA_CHARACTER));
    }
}
