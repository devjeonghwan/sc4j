package org.fogofwarlabs.sc4j.manifest.settings;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the text form of a key stroke: modifiers in any order and case on reading, in mask order on writing, and the refused texts.
 */
final class KeyStrokeTest {
    @Test
    void parse_should_read_the_modifiers_in_any_order_and_write_them_in_mask_order() {
        KeyStroke stroke = KeyStroke.parse("Alt+shift+F10");

        Assertions.assertNotNull(stroke);
        Assertions.assertEquals("F10", stroke.getKeyName());
        Assertions.assertEquals(KeyStroke.SHIFT | KeyStroke.ALT, stroke.getModifiers());
        Assertions.assertEquals("shift+alt+F10", stroke.toString());
        Assertions.assertEquals(stroke, KeyStroke.parse(stroke.toString()));
        Assertions.assertEquals(KeyStroke.of("DIGIT_1", 0), KeyStroke.parse("DIGIT_1"));
    }

    @Test
    void parse_should_refuse_a_text_that_is_no_key_stroke() {
        Assertions.assertNull(KeyStroke.parse(""));
        Assertions.assertNull(KeyStroke.parse("control+"));
        Assertions.assertNull(KeyStroke.parse("control+control+A"));
        Assertions.assertNull(KeyStroke.parse("hyper+A"));
        Assertions.assertNull(KeyStroke.parse("control+a"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> KeyStroke.of("A", 1 << 4));
    }
}
