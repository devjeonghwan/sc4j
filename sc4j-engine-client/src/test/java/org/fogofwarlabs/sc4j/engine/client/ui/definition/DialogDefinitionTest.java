package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Checks that dialog definition files read into definitions with kinds, alignments, attributes and children, and that invalid files fail.
 */
final class DialogDefinitionTest {
    private static final @NotNull String LOCATION = "dialogs/menu.json";

    private static @NotNull RawFile toFile(@NotNull String text) {
        return new RawFile(LOCATION, text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void read_should_read_controls_with_kinds_alignments_attributes_and_children() throws IOException {
        DialogDefinition dialog = DialogDefinition.read(toFile("{\"x\": 4, \"width\": 320, \"height\": 200, \"controls\": [" +
                                                                "{\"id\": 1, \"kind\": \"panel\", \"x\": 0, \"y\": 0, \"width\": 320, \"height\": 200, \"children\": [" +
                                                                "{\"id\": 2, \"kind\": \"button\", \"x\": 20, \"y\": 30, \"width\": 280, \"height\": 32, \"text\": \"Start\"," +
                                                                " \"align\": \"center\", \"attributes\": {\"default\": \"true\"}}," +
                                                                "{\"id\": 3, \"kind\": \"list-box\", \"x\": 20, \"y\": 70, \"width\": 280, \"height\": 100}]}]}"),
                                                        "menu");
        ControlDefinition start = dialog.findControl(2);
        ControlDefinition list = dialog.findControl(3);

        Assertions.assertEquals("menu", dialog.getName());
        Assertions.assertEquals(4, dialog.getX());
        Assertions.assertEquals(0, dialog.getY());
        Assertions.assertEquals(1, dialog.getControls().size());
        Assertions.assertEquals(ControlKind.PANEL, dialog.getControls().getFirst().getKind());
        Assertions.assertNotNull(start);
        Assertions.assertNotNull(list);
        Assertions.assertEquals(ControlKind.BUTTON, start.getKind());
        Assertions.assertEquals("Start", start.getText());
        Assertions.assertEquals(TextAlignment.CENTER, start.getTextAlignment());
        Assertions.assertEquals(Map.of("default", "true"), start.getAttributes());
        Assertions.assertEquals(ControlKind.LIST_BOX, list.getKind());
        Assertions.assertEquals(TextAlignment.LEFT, list.getTextAlignment());
        Assertions.assertNull(list.getText());
    }

    @Test
    void read_should_reject_unknown_kinds_unknown_fields_and_repeated_ids() {
        RawFile unknownKind = toFile("{\"width\": 10, \"height\": 10, \"controls\": [{\"id\": 1, \"kind\": \"slider\", \"x\": 0, \"y\": 0," +
                                     " \"width\": 1, \"height\": 1}]}");
        RawFile unknownField = toFile("{\"width\": 10, \"height\": 10, \"colour\": \"red\"}");
        RawFile repeatedId = toFile("{\"width\": 10, \"height\": 10, \"controls\": [" +
                                    "{\"id\": 1, \"kind\": \"label\", \"x\": 0, \"y\": 0, \"width\": 1, \"height\": 1}," +
                                    "{\"id\": 1, \"kind\": \"label\", \"x\": 0, \"y\": 0, \"width\": 1, \"height\": 1}]}");

        Assertions.assertThrows(IOException.class, () -> DialogDefinition.read(unknownKind, "menu"));
        Assertions.assertThrows(IOException.class, () -> DialogDefinition.read(unknownField, "menu"));
        Assertions.assertThrows(IOException.class, () -> DialogDefinition.read(repeatedId, "menu"));
    }
}
