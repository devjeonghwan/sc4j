package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the engine default options as a popup built in code: the sound volume, the music volume and the interface size of the run's engine
 * settings ({@link EngineSettings}), each a list of its choices. OK sets the chosen values (the client applies them at once) and saves the run's
 * settings; Cancel leaves them as they were.
 */
public final class StandardOptionsPopup {
    /**
     * The volumes in percent the options offer.
     */
    public static final @NotNull List<@NotNull Integer> VOLUMES = List.of(0, 25, 50, 75, 100);
    /**
     * The interface sizes in percent of the operating system's scale the options offer.
     */
    public static final @NotNull List<@NotNull Integer> INTERFACE_SIZES = List.of(100, 125, 150, 175, 200);

    private static final @NotNull Logger LOGGER = Logger.of(StandardOptionsPopup.class);
    private static final int SOUND_LIST = 0;
    private static final int MUSIC_LIST = 1;
    private static final int INTERFACE_SIZE_LIST = 2;
    private static final int OK_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    private static final int CANCEL_ID = OK_ID + 1;

    /**
     * Opens the options over the client's current scene.
     *
     * @param standard the shared services of the default scenes
     * @return the open popup's layer
     */
    public static @NotNull UiLayer open(@NotNull StandardClient standard) {
        AppTexts texts = standard.getTexts();
        SettingValues settings = standard.getClient().getRun().getContext().getSettings();
        List<String> volumes = describe(VOLUMES, texts);
        UiLayer popup = MenuLayerUtils.create("options", standard.getLook().getTheme(), true, texts.get(AppText.OPTIONS_TITLE),
                                              List.of(texts.get(AppText.OPTIONS_SOUND), texts.get(AppText.OPTIONS_MUSIC),
                                                      texts.get(AppText.OPTIONS_INTERFACE_SIZE)),
                                              List.of(texts.get(AppText.OK), texts.get(AppText.CANCEL)));

        MenuLayerUtils.fill(popup, SOUND_LIST, volumes, VOLUMES.indexOf(settings.get(EngineSettings.SOUND_VOLUME)));
        MenuLayerUtils.fill(popup, MUSIC_LIST, volumes, VOLUMES.indexOf(settings.get(EngineSettings.MUSIC_VOLUME)));
        MenuLayerUtils.fill(popup, INTERFACE_SIZE_LIST, describe(INTERFACE_SIZES, texts),
                            INTERFACE_SIZES.indexOf(settings.get(EngineSettings.UI_SCALE)));

        popup.getController().bind(OK_ID).onActivated(button -> {
            apply(popup, standard.getClient().getRun());
            standard.closePopup(popup);
        });
        popup.getController().bind(CANCEL_ID).onActivated(button -> standard.closePopup(popup));
        standard.openPopup(popup);

        return popup;
    }

    private static @NotNull List<@NotNull String> describe(@NotNull List<@NotNull Integer> percents, @NotNull AppTexts texts) {
        List<String> names = new ArrayList<>(percents.size());

        for (int percent : percents) {
            names.add(percent == 0 ? texts.get(AppText.OPTIONS_OFF) : texts.format(AppText.OPTIONS_PERCENT, percent));
        }

        return names;
    }

    private static void apply(@NotNull UiLayer popup, @NotNull ModRun run) {
        SettingValues settings = run.getContext().getSettings();

        settings.set(EngineSettings.SOUND_VOLUME, VOLUMES.get(MenuLayerUtils.readSelection(popup, SOUND_LIST)));
        settings.set(EngineSettings.MUSIC_VOLUME, VOLUMES.get(MenuLayerUtils.readSelection(popup, MUSIC_LIST)));
        settings.set(EngineSettings.UI_SCALE, INTERFACE_SIZES.get(MenuLayerUtils.readSelection(popup, INTERFACE_SIZE_LIST)));

        try {
            run.saveSettings();
        } catch (IOException exception) {
            LOGGER.warning("OPTIONS NOT STORED: {0}", exception.getMessage());
        }
    }

    private StandardOptionsPopup() {
    }
}
