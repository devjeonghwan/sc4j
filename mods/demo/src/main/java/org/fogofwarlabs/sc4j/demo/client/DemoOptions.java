package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Holds the options the demo's options screen changes, all engine settings of the run ({@link EngineSettings}): the sound volume, the music
 * volume and the interface size, which the client applies itself, the game speed a local game starts at and the camera's scroll speed.
 * {@link #save} keeps them in the demo's own settings file. The game scenes read the game and scroll speed when a game starts.
 */
public final class DemoOptions {
    /**
     * The sound volumes in percent the options offer.
     */
    public static final @NotNull List<@NotNull Integer> SOUND_VOLUMES = List.of(0, 25, 50, 75, 100);
    /**
     * The music volumes in percent the options offer.
     */
    public static final @NotNull List<@NotNull Integer> MUSIC_VOLUMES = List.of(0, 25, 50, 75, 100);
    /**
     * The scroll speeds in percent of the engine's default the options offer.
     */
    public static final @NotNull List<@NotNull Integer> SCROLL_SPEEDS = List.of(50, 100, 150, 200);
    /**
     * The interface sizes in percent of the operating system's scale the options offer.
     */
    public static final @NotNull List<@NotNull Integer> INTERFACE_SIZES = List.of(100, 125, 150, 175, 200);

    private static final float PERCENT = 100;


    private final @NotNull ModRun run;

    /**
     * Creates a {@link DemoOptions} instance over the settings and options of a run.
     *
     * @param run the demo's run
     */
    public DemoOptions(@NotNull ModRun run) {
        this.run = run;
    }

    /**
     * @return the sound volume in percent
     */
    public int getSoundVolume() {
        return this.getSettings().get(EngineSettings.SOUND_VOLUME);
    }

    /**
     * Sets the sound volume; the client applies it at once.
     *
     * @param soundVolume the sound volume in percent
     */
    public void setSoundVolume(int soundVolume) {
        this.getSettings().set(EngineSettings.SOUND_VOLUME, soundVolume);
    }

    /**
     * @return the music volume in percent
     */
    public int getMusicVolume() {
        return this.getSettings().get(EngineSettings.MUSIC_VOLUME);
    }

    /**
     * Sets the music volume; the client applies it at once.
     *
     * @param musicVolume the music volume in percent
     */
    public void setMusicVolume(int musicVolume) {
        this.getSettings().set(EngineSettings.MUSIC_VOLUME, musicVolume);
    }

    /**
     * @return the game speed a local game starts at, one of {@link DemoGameScene#SPEEDS}
     */
    public int getGameSpeed() {
        return this.getSettings().get(EngineSettings.GAME_SPEED);
    }

    /**
     * Sets the game speed a local game starts at.
     *
     * @param gameSpeed the game speed, one of {@link DemoGameScene#SPEEDS}
     */
    public void setGameSpeed(int gameSpeed) {
        this.getSettings().set(EngineSettings.GAME_SPEED, gameSpeed);
    }

    /**
     * @return the camera's scroll speed in percent of the engine's default
     */
    public int getScrollSpeed() {
        return this.getSettings().get(EngineSettings.SCROLL_SPEED);
    }

    /**
     * Sets the camera's scroll speed.
     *
     * @param scrollSpeed the scroll speed in percent of the engine's default, one of {@link #SCROLL_SPEEDS}
     */
    public void setScrollSpeed(int scrollSpeed) {
        this.getSettings().set(EngineSettings.SCROLL_SPEED, scrollSpeed);
    }

    /**
     * @return the interface size in percent of the operating system's scale
     */
    public int getInterfaceSize() {
        return this.getSettings().get(EngineSettings.UI_SCALE);
    }

    /**
     * Sets the interface size; the client applies it from the next frame.
     *
     * @param interfaceSize the interface size in percent of the operating system's scale
     */
    public void setInterfaceSize(int interfaceSize) {
        this.getSettings().set(EngineSettings.UI_SCALE, interfaceSize);
    }

    /**
     * @return the run's engine settings, which hold the options
     */
    public @NotNull SettingValues getSettings() {
        return this.run.getContext().getSettings();
    }


    /**
     * Saves the options with the run's settings in the demo's own settings file.
     *
     * @throws IOException if a file cannot be written
     */
    public void save() throws IOException {
        this.run.saveSettings();
    }

    /**
     * Applies the scroll speed to the scroll rate of a game screen's camera.
     *
     * @param rate the scroll rate
     */
    public void applyTo(@NotNull ContinuousScrollRate rate) {
        rate.setKeySpeed(ContinuousScrollRate.DEFAULT_KEY_SPEED * this.getScrollSpeed() / PERCENT);
        rate.setEdgeSpeed(ContinuousScrollRate.DEFAULT_EDGE_SPEED * this.getScrollSpeed() / PERCENT);
    }
}
