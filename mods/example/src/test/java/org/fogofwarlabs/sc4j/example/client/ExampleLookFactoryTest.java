package org.fogofwarlabs.sc4j.example.client;

import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the keys of the example's look: every unit type a worker builds or a building trains has the key of its button, the ore field has none,
 * and the rally key is set.
 */
final class ExampleLookFactoryTest {
    @Test
    void create_hotkeys_should_give_every_built_or_trained_unit_type_a_key() throws IOException {
        try (ExampleContent content = ExampleContent.open(ExampleLookFactoryTest.class.getClassLoader())) {
            CommandHotkeys hotkeys = new ExampleLookFactory(content).createHotkeys();

            for (UnitType type : content.getUnitTypes()) {
                if (type.getId().getName().equals("ore-field")) {
                    Assertions.assertNull(hotkeys.findHotkey(type));
                } else {
                    Assertions.assertNotNull(hotkeys.findHotkey(type), type.toString());
                }
            }

            Assertions.assertEquals(Hotkey.of(Key.R), hotkeys.getRallyHotkey());
        }
    }
}
