package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;

/**
 * Defines the engine's own settings, which every mod has: the interface scale, the vertical sync, the window mode and size, the frame limit
 * and the volumes. Their schema ({@link #SCHEMA}) follows the settings a mod declares in its manifest
 * ({@link org.fogofwarlabs.sc4j.manifest.ModManifest#getRunSettings()}), so the launcher's form shows them and they are saved with the mod's
 * other pre-run settings, per mod. The engine's client reads them at the start of a run and applies their changes while it runs; a mod's
 * options screen may change them like its own options. A mod may not declare a setting of the same key.
 */
public final class EngineSettings {
    private static final @NotNull IntegerSetting UI_SCALE_SETTING = new IntegerSetting("uiScale", texts("Interface size (%)", "인터페이스 크기(%)"),
                                                                                      null, false, 100, null, 100, 200);
    private static final @NotNull ChoiceSetting VSYNC_SETTING = new ChoiceSetting("vsync", texts("Vertical sync", "수직 동기화"),
                                                                                 null, false, "on", null, List.of("off", "on", "adaptive"), false);
    private static final @NotNull ChoiceSetting WINDOW_MODE_SETTING = new ChoiceSetting("windowMode", texts("Window mode", "창 모드"),
                                                                                       null, false, "windowed", null,
                                                                                       List.of("windowed", "borderless", "fullscreen"), false);
    private static final @NotNull IntegerSetting WINDOW_WIDTH_SETTING = new IntegerSetting("windowWidth", texts("Window width", "창 너비"),
                                                                                          null, false, 1280, null, 640, 16384);
    private static final @NotNull IntegerSetting WINDOW_HEIGHT_SETTING = new IntegerSetting("windowHeight", texts("Window height", "창 높이"),
                                                                                           null, false, 720, null, 360, 16384);
    private static final @NotNull IntegerSetting FRAME_LIMIT_SETTING = new IntegerSetting("frameLimit", texts("Frame limit (0: none)", "프레임 제한(0: 없음)"),
                                                                                         null, false, 0, null, 0, 1000);
    private static final @NotNull IntegerSetting SOUND_VOLUME_SETTING = new IntegerSetting("soundVolume", texts("Sound volume (%)", "소리 크기(%)"),
                                                                                          null, false, 100, null, 0, 100);
    private static final @NotNull IntegerSetting MUSIC_VOLUME_SETTING = new IntegerSetting("musicVolume", texts("Music volume (%)", "음악 크기(%)"),
                                                                                          null, false, 50, null, 0, 100);

    /**
     * The key of the interface scale in percent of the operating system's scale.
     */
    public static final @NotNull SettingKey<Integer> UI_SCALE = UI_SCALE_SETTING.getKey();
    /**
     * The key of how presented frames wait for the display: one of {@link #VSYNC_OPTIONS}.
     */
    public static final @NotNull SettingKey<String> VSYNC = VSYNC_SETTING.getKey();
    /**
     * The key of how the window occupies the screen: one of {@link #WINDOW_MODE_OPTIONS}.
     */
    public static final @NotNull SettingKey<String> WINDOW_MODE = WINDOW_MODE_SETTING.getKey();
    /**
     * The key of the width of the window in windowed mode, in logical units of its monitor.
     */
    public static final @NotNull SettingKey<Integer> WINDOW_WIDTH = WINDOW_WIDTH_SETTING.getKey();
    /**
     * The key of the height of the window in windowed mode, in logical units of its monitor.
     */
    public static final @NotNull SettingKey<Integer> WINDOW_HEIGHT = WINDOW_HEIGHT_SETTING.getKey();
    /**
     * The key of the most frames per second the client draws, {@code 0} for no limit beyond the vertical sync.
     */
    public static final @NotNull SettingKey<Integer> FRAME_LIMIT = FRAME_LIMIT_SETTING.getKey();
    /**
     * The key of the volume of every sound in percent.
     */
    public static final @NotNull SettingKey<Integer> SOUND_VOLUME = SOUND_VOLUME_SETTING.getKey();
    /**
     * The key of the volume of the music in percent, under the sound volume.
     */
    public static final @NotNull SettingKey<Integer> MUSIC_VOLUME = MUSIC_VOLUME_SETTING.getKey();
    /**
     * The options of the setting {@link #VSYNC}, by name of the client's vertical sync modes.
     */
    public static final @NotNull List<@NotNull String> VSYNC_OPTIONS = VSYNC_SETTING.getOptions();
    /**
     * The options of the setting {@link #WINDOW_MODE}, by name of the client's display modes.
     */
    public static final @NotNull List<@NotNull String> WINDOW_MODE_OPTIONS = WINDOW_MODE_SETTING.getOptions();
    /**
     * The engine's settings in form order.
     */
    public static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(UI_SCALE_SETTING, VSYNC_SETTING, WINDOW_MODE_SETTING,
                                                                                   WINDOW_WIDTH_SETTING, WINDOW_HEIGHT_SETTING, FRAME_LIMIT_SETTING,
                                                                                   SOUND_VOLUME_SETTING, MUSIC_VOLUME_SETTING));

    private static final @NotNull String ENGLISH = "en";
    private static final @NotNull String KOREAN = "ko";

    /**
     * Checks whether a setting name is the name of an engine setting.
     *
     * @param name the setting name
     * @return {@code true} if an engine setting has the name, {@code false} otherwise
     */
    public static boolean isEngineSetting(@NotNull String name) {
        return SCHEMA.findDefinition(name) != null;
    }

    private static @NotNull LocalizedText texts(@NotNull String english, @NotNull String korean) {
        return LocalizedText.of(Map.of(ENGLISH, english, KOREAN, korean));
    }


    private EngineSettings() {
    }
}
