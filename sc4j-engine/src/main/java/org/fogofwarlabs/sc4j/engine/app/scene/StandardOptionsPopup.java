package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientDisplay;
import org.fogofwarlabs.sc4j.engine.app.ScrollSpeedBinding;
import org.fogofwarlabs.sc4j.engine.app.form.ChoiceFieldView;
import org.fogofwarlabs.sc4j.engine.app.form.SettingsFormBinding;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Shows the engine default options as a popup built in code: the sound volume, the music volume, the interface size, the display mode, the
 * vertical sync, the frame limit of games, the game speed a local game starts at and the camera's scroll speed of the run's engine settings
 * ({@link EngineSettings}), each a list of its choices, the view ({@link ChoiceFieldView}) of a settings form over the settings
 * ({@link SettingsForm}, {@link SettingsFormBinding}). OK applies the form and saves the run's settings; Cancel leaves them as they were. A
 * value the lists do not offer shows no selection and stays.
 * <p>
 * The client takes the applied values at once: the volumes, the display mode and the vertical sync ({@link ClientDisplay}), the frame limit
 * and the interface size from the next frame, the scroll speed in an open game screen ({@link ScrollSpeedBinding}) and the game speed in the
 * next local game ({@link StandardGameScene}).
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
    /**
     * The frame limits of games in frames per second the options offer, {@code 0} for no limit beyond the vertical sync.
     */
    public static final @NotNull List<@NotNull Integer> FRAME_LIMITS = List.of(0, 30, 60, 120, 144, 240);
    /**
     * The scroll speeds in percent of the engine's default the options offer.
     */
    public static final @NotNull List<@NotNull Integer> SCROLL_SPEEDS = List.of(50, 75, 100, 150, 200);

    /**
     * The id of the sound volume list.
     */
    public static final int SOUND_ID = MenuLayerUtils.FIRST_LIST_ID;
    /**
     * The id of the music volume list.
     */
    public static final int MUSIC_ID = SOUND_ID + 1;
    /**
     * The id of the interface size list.
     */
    public static final int INTERFACE_SIZE_ID = MUSIC_ID + 1;
    /**
     * The id of the display mode list.
     */
    public static final int DISPLAY_MODE_ID = INTERFACE_SIZE_ID + 1;
    /**
     * The id of the vertical sync list.
     */
    public static final int VSYNC_ID = DISPLAY_MODE_ID + 1;
    /**
     * The id of the frame limit list.
     */
    public static final int FRAME_LIMIT_ID = VSYNC_ID + 1;
    /**
     * The id of the game speed list.
     */
    public static final int GAME_SPEED_ID = FRAME_LIMIT_ID + 1;
    /**
     * The id of the scroll speed list.
     */
    public static final int SCROLL_SPEED_ID = GAME_SPEED_ID + 1;

    /**
     * The id of the OK button.
     */
    public static final int OK_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the Cancel button.
     */
    public static final int CANCEL_ID = OK_ID + 1;

    private static final @NotNull Logger LOGGER = Logger.of(StandardOptionsPopup.class);

    private static final @NotNull List<@NotNull SettingKey<?>> SHOWN_SETTINGS = List.of(
            EngineSettings.SOUND_VOLUME, EngineSettings.MUSIC_VOLUME, EngineSettings.UI_SCALE,
            EngineSettings.WINDOW_MODE, EngineSettings.VSYNC, EngineSettings.GAME_FRAME_LIMIT,
            EngineSettings.GAME_SPEED, EngineSettings.SCROLL_SPEED
    );

    /**
     * Opens the options over the client's current scene.
     *
     * @param standard the shared services of the default scenes
     * @return the open popup's layer
     */
    public static @NotNull UiLayer open(@NotNull StandardClient standard) {
        AppTexts texts = standard.getTexts();
        ModRun run = standard.getClient().getRun();
        SettingsFormBinding binding = new SettingsFormBinding(SettingsForm.create(run.getContext().getSettings(), SHOWN_SETTINGS));
        List<String> volumes = describePercents(VOLUMES, texts);
        List<String> displayModes = EngineSettings.WINDOW_MODE_OPTIONS.stream().map(option -> describeDisplayMode(option, texts)).toList();
        List<String> vsyncModes = EngineSettings.VSYNC_OPTIONS.stream().map(option -> describeVsync(option, texts)).toList();
        List<String> frameLimits = FRAME_LIMITS.stream().map(limit -> describeFrameLimit(limit, texts)).toList();
        List<String> gameSpeeds = SimulationPacer.DEFAULT_SPEED_STEPS.stream().map(speed -> texts.format(AppText.STATUS_SPEED, speed)).toList();
        UiLayer popup = MenuLayerUtils.create("options", standard.getLook().getTheme(), true, texts.get(AppText.OPTIONS_TITLE),
                                              List.of(texts.get(AppText.OPTIONS_SOUND), texts.get(AppText.OPTIONS_MUSIC),
                                                      texts.get(AppText.OPTIONS_INTERFACE_SIZE), texts.get(AppText.OPTIONS_DISPLAY_MODE),
                                                      texts.get(AppText.OPTIONS_VSYNC), texts.get(AppText.OPTIONS_FRAME_LIMIT),
                                                      texts.get(AppText.OPTIONS_GAME_SPEED), texts.get(AppText.OPTIONS_SCROLL_SPEED)),
                                              List.of(texts.get(AppText.OK), texts.get(AppText.CANCEL)));
        LayerController controller = popup.getController();

        binding.attachChoice(controller, controller.get(SOUND_ID, ComboBox.class), EngineSettings.SOUND_VOLUME, VOLUMES, volumes);
        binding.attachChoice(controller, controller.get(MUSIC_ID, ComboBox.class), EngineSettings.MUSIC_VOLUME, VOLUMES, volumes);
        binding.attachChoice(controller, controller.get(INTERFACE_SIZE_ID, ComboBox.class), EngineSettings.UI_SCALE, INTERFACE_SIZES,
                             describePercents(INTERFACE_SIZES, texts));
        binding.attachChoice(controller, controller.get(DISPLAY_MODE_ID, ComboBox.class), EngineSettings.WINDOW_MODE,
                             EngineSettings.WINDOW_MODE_OPTIONS, displayModes);
        binding.attachChoice(controller, controller.get(VSYNC_ID, ComboBox.class), EngineSettings.VSYNC, EngineSettings.VSYNC_OPTIONS, vsyncModes);
        binding.attachChoice(controller, controller.get(FRAME_LIMIT_ID, ComboBox.class), EngineSettings.GAME_FRAME_LIMIT, FRAME_LIMITS, frameLimits);
        binding.attachChoice(controller, controller.get(GAME_SPEED_ID, ComboBox.class), EngineSettings.GAME_SPEED,
                             SimulationPacer.DEFAULT_SPEED_STEPS, gameSpeeds);
        binding.attachChoice(controller, controller.get(SCROLL_SPEED_ID, ComboBox.class), EngineSettings.SCROLL_SPEED, SCROLL_SPEEDS,
                             describePercents(SCROLL_SPEEDS, texts));

        controller.bind(OK_ID).onActivated(button -> {
            apply(binding, run);
            standard.closePopup(popup);
        });
        controller.bind(CANCEL_ID).onActivated(button -> standard.closePopup(popup));

        standard.openPopup(popup);

        return popup;
    }

    private static @NotNull List<@NotNull String> describePercents(@NotNull List<@NotNull Integer> percents, @NotNull AppTexts texts) {
        return percents.stream()
                       .map(percent -> percent == 0 ? texts.get(AppText.OPTIONS_OFF) : texts.format(AppText.OPTIONS_PERCENT, percent))
                       .toList();
    }

    private static @NotNull String describeDisplayMode(@NotNull String option, @NotNull AppTexts texts) {
        return texts.get(switch (ClientDisplay.toDisplayMode(option)) {
            case WINDOWED -> AppText.OPTIONS_WINDOWED;
            case BORDERLESS -> AppText.OPTIONS_BORDERLESS;
            case FULLSCREEN -> AppText.OPTIONS_FULLSCREEN;
        });
    }

    private static @NotNull String describeVsync(@NotNull String option, @NotNull AppTexts texts) {
        return texts.get(switch (ClientDisplay.toVsyncMode(option)) {
            case OFF -> AppText.OPTIONS_OFF;
            case ON -> AppText.OPTIONS_ON;
            case ADAPTIVE -> AppText.OPTIONS_ADAPTIVE;
        });
    }

    private static @NotNull String describeFrameLimit(int limit, @NotNull AppTexts texts) {
        return limit == 0 ? texts.get(AppText.OPTIONS_NO_LIMIT) : Integer.toString(limit);
    }

    private static void apply(@NotNull SettingsFormBinding binding, @NotNull ModRun run) {
        binding.apply(run.getContext().getSettings());

        try {
            run.saveSettings();
        } catch (IOException exception) {
            LOGGER.warning("OPTIONS NOT STORED: {0}", exception.getMessage());
        }
    }

    private StandardOptionsPopup() {
    }
}
