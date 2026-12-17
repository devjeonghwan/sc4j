package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientDisplay;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.client.host.DisplayMode;
import org.fogofwarlabs.sc4j.engine.client.host.VsyncMode;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Tests that the engine default options popup applies the chosen display, frame limit, game speed and scroll speed at once on OK, saves
 * them, and keeps the settings on Cancel.
 */
final class StandardOptionsPopupTest {
    private static final int FRAME_LIMIT = 60;
    private static final int GAME_SPEED = 4;
    private static final int SCROLL_SPEED = 150;

    private static void select(@NotNull LayerController controller, int id, @NotNull String entry) {
        ComboBox box = controller.get(id, ComboBox.class);
        int index = box.getEntries().indexOf(entry);

        Assertions.assertTrue(index >= 0, () -> "The list " + id + " has no entry " + entry + ": " + box.getEntries());

        box.setSelection(index);
    }

    private static void selectChoices(@NotNull UiLayer popup) {
        LayerController controller = popup.getController();

        select(controller, StandardOptionsPopup.DISPLAY_MODE_ID, "Borderless");
        select(controller, StandardOptionsPopup.VSYNC_ID, "On");
        select(controller, StandardOptionsPopup.FRAME_LIMIT_ID, Integer.toString(FRAME_LIMIT));
        select(controller, StandardOptionsPopup.GAME_SPEED_ID, "x" + GAME_SPEED);
        select(controller, StandardOptionsPopup.SCROLL_SPEED_ID, SCROLL_SPEED + "%");
    }

    @Test
    void ok_applies_and_saves_the_chosen_options_at_once(@TempDir @NotNull Path storage) throws IOException, ModException, SettingValuesException {
        try (StandardClientScenario scenario = new StandardClientScenario(storage)) {
            SettingValues settings = scenario.getSettings();
            ClientDisplay display = scenario.getClient().getDisplay();

            scenario.start(new StandardMenuScene(scenario.getStandard()));

            UiLayer popup = StandardOptionsPopup.open(scenario.getStandard());

            selectChoices(popup);
            scenario.press(Key.ENTER);

            Assertions.assertFalse(scenario.getClient().getLayers().contains(popup), "OK left the popup open.");
            Assertions.assertEquals(DisplayMode.BORDERLESS, display.getWindow().getDisplayMode());
            Assertions.assertEquals(VsyncMode.ON, display.getAppliedVsync());
            Assertions.assertEquals(FRAME_LIMIT, display.getFrameLimit(FrameContext.GAME));
            Assertions.assertEquals(GAME_SPEED, settings.get(EngineSettings.GAME_SPEED));
            Assertions.assertEquals(SCROLL_SPEED, settings.get(EngineSettings.SCROLL_SPEED));

            Map<String, Object> saved = new SettingValuesFile(scenario.getHost().getRun().getContext().getFiles().getSettingsFile()).read();

            Assertions.assertEquals("borderless", saved.get(EngineSettings.WINDOW_MODE.getName()));
            Assertions.assertEquals((long) GAME_SPEED, saved.get(EngineSettings.GAME_SPEED.getName()));
            Assertions.assertEquals((long) SCROLL_SPEED, saved.get(EngineSettings.SCROLL_SPEED.getName()));
        }
    }

    @Test
    void cancel_keeps_the_settings(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (StandardClientScenario scenario = new StandardClientScenario(storage)) {
            SettingValues settings = scenario.getSettings();
            int gameSpeed = settings.get(EngineSettings.GAME_SPEED);
            int scrollSpeed = settings.get(EngineSettings.SCROLL_SPEED);

            scenario.start(new StandardMenuScene(scenario.getStandard()));

            UiLayer popup = StandardOptionsPopup.open(scenario.getStandard());

            selectChoices(popup);
            scenario.press(Key.ESCAPE);

            Assertions.assertFalse(scenario.getClient().getLayers().contains(popup), "Cancel left the popup open.");
            Assertions.assertEquals(DisplayMode.WINDOWED, scenario.getClient().getDisplay().getWindow().getDisplayMode());
            Assertions.assertEquals(gameSpeed, settings.get(EngineSettings.GAME_SPEED));
            Assertions.assertEquals(scrollSpeed, settings.get(EngineSettings.SCROLL_SPEED));
        }
    }
}
