package org.fogofwarlabs.sc4j.engine.resource.dialog;

import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Tests reading a dialog definition file: controls with their kinds, alignments, attributes and children, and the failures of broken files.
 */
final class DialogDefinitionReaderTest {
    @Test
    void read_should_read_controls_with_kinds_alignments_attributes_and_children() throws IOException {
        String contents = "{\"x\": 4, \"width\": 320, \"height\": 200, \"controls\": [" +
                          "{\"id\": 1, \"kind\": \"panel\", \"x\": 0, \"y\": 0, \"width\": 320, \"height\": 200, \"children\": [" +
                          "{\"id\": 2, \"kind\": \"button\", \"x\": 20, \"y\": 30, \"width\": 280, \"height\": 32, \"text\": \"Start\"," +
                          " \"align\": \"center\", \"attributes\": {\"hotkey\": \"s\", \"default\": \"true\"}}," +
                          "{\"id\": 3, \"kind\": \"list-box\", \"x\": 20, \"y\": 70, \"width\": 280, \"height\": 100}]}]}";
        DialogDefinition dialog = DialogDefinitionReader.read(createFile(contents), "menu");
        DialogControl start = dialog.findControl(2);
        DialogControl list = dialog.findControl(3);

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
        Assertions.assertEquals(Map.of("hotkey", "s", "default", "true"), start.getAttributes());
        Assertions.assertEquals(ControlKind.LIST_BOX, list.getKind());
        Assertions.assertEquals(TextAlignment.LEFT, list.getTextAlignment());
        Assertions.assertNull(list.getText());
    }

    @Test
    void read_should_reject_unknown_kinds_and_fields() {
        RawFile kind = createFile("{\"width\": 10, \"height\": 10, \"controls\": [{\"id\": 1, \"kind\": \"slider\", \"x\": 0, \"y\": 0," +
                                  " \"width\": 1, \"height\": 1}]}");
        RawFile field = createFile("{\"width\": 10, \"height\": 10, \"colour\": \"red\"}");

        Assertions.assertThrows(IOException.class, () -> DialogDefinitionReader.read(kind, "menu"));
        Assertions.assertThrows(IOException.class, () -> DialogDefinitionReader.read(field, "menu"));
    }

    private static @NotNull RawFile createFile(@NotNull String contents) {
        return new RawFile("dialogs/menu.json", contents.getBytes(StandardCharsets.UTF_8));
    }
}
