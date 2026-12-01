package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.MusicPlaylist;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.cursor.HeadlessCursorSurface;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.host.FrameResult;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Runs the scenes of a mod's client, independent of the window: the shared services its {@link ClientScene}s open with (the mod's run with its
 * context, settings and files, the launch request, the display of the window ({@link ClientDisplay}: display mode, window size, vertical sync,
 * frame limit), the canvas, the audio mixer, the music ({@link MusicPlaylist}, which plays across the scenes), the cursor surface, the scene
 * switcher and the layer stack of its popups and dialogs) and the frame of its main loop. The interface scale and the volumes follow the run's
 * engine settings ({@link EngineSettings}), at the start and whenever they change. Each frame ({@link #runFrame}) applies the requested scene
 * switch, updates the music and the scene, and draws the scene and then the layers on the canvas over a black background; input events go to the
 * layers first, then to the current scene ({@link #handleInput}). A scene asks the client to end with {@link #requestQuit}; the frame that
 * follows is the last.
 * <p>
 * Scenes work in logical units only: each frame makes the interface surface ({@link UiSurface}) of the framebuffer at the client's display scale
 * ({@link #setDisplayScale}), fitted to the logical area the current scene and the open layers need and the engine minimum ({@link
 * ClientScene#getMinimumWidth}, {@link UiLayerStack#getMinimumWidth}, {@link UiSurface#fitTo}), begins the canvas on it, and the pointer positions of
 * the input events are converted from framebuffer pixels to logical units before a scene sees them. The cursor surface shows the pointer pictures at
 * the whole number nearest the scale.
 * <p>
 * The {@link ClientShell} runs it on a window of a client platform; an offscreen run (a test, a screenshot) drives the same frames on an
 * {@link org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas} of the {@link HeadlessPlatform}.
 */
public final class SceneClient implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(SceneClient.class);
    private static final int BACKGROUND_COLOR = 0x000000FF;
    private static final float PERCENT = 100f;

    /**
     * Logs the switches of the client's scenes.
     */
    private static final class SwitchLog implements SceneSwitcher.Listener<ClientScene> {
        /**
         * Called after a scene became current: the stack opened it and closed the left scene.
         *
         * @param previous the left scene, or {@code null} for the first scene
         * @param next     the new current scene
         */
        @Override
        public void onSwitched(@Nullable ClientScene previous, @NotNull ClientScene next) {
            LOGGER.info("SCENE: {0}", next.getClass().getSimpleName());
        }

        /**
         * Called when a scene the stack switches to fails to open; the current scene stays.
         *
         * @param scene     the scene that failed
         * @param exception what its open threw
         */
        @Override
        public void onOpenFailed(@NotNull ClientScene scene, @NotNull Exception exception) {
            LOGGER.exception(LogLevel.ERROR, exception, "SCENE OPEN FAILED: {0}", scene.getClass().getSimpleName());
        }
    }

    private final @NotNull ClientPlatform platform;
    private final @NotNull ModRun run;
    private final @NotNull LaunchRequest request;
    private final @NotNull ClientDisplay display;
    private final @NotNull Canvas canvas;
    private final @NotNull AudioMixer audio;
    private final @NotNull CursorSurface cursor;

    private final boolean ownsDisplay;

    private final @NotNull MusicPlaylist music;
    private final @NotNull UiLayerStack layers;
    private final @NotNull SceneSwitcher<SceneClient, Canvas, ClientScene> scenes;
    private final SettingValues.@NotNull Listener settingsListener;

    private long time;
    private @NotNull DisplayScale displayScale;
    private @Nullable UiSurface surface;
    private int width;
    private int height;
    private boolean quitRequested;

    /**
     * Creates a {@link SceneClient} instance of an offscreen client without scenes: on the {@link HeadlessPlatform}, with an offscreen display
     * of the canvas's size that the client closes, without window pointer (its cursor surface shows nothing).
     *
     * @param run     the mod's run
     * @param request the launch request of the run
     * @param canvas  the canvas the scenes draw on
     * @param audio   the audio mixer of the scenes' sounds
     * @throws IllegalArgumentException if the run's settings hold no engine settings
     */
    public SceneClient(@NotNull ModRun run, @NotNull LaunchRequest request, @NotNull Canvas canvas, @NotNull AudioMixer audio) {
        this(new HeadlessPlatform(), run, request, canvas, audio);
    }

    private SceneClient(@NotNull HeadlessPlatform platform, @NotNull ModRun run, @NotNull LaunchRequest request, @NotNull Canvas canvas,
                        @NotNull AudioMixer audio) {
        this(platform, run, request, ClientDisplay.createOffscreen(platform, run.getContext().getSettings(), canvas.getWidth(), canvas.getHeight()),
             true, canvas, audio, new HeadlessCursorSurface());
    }

    /**
     * Creates a {@link SceneClient} instance without scenes.
     *
     * @param platform the client platform of the run: its decoders and extras
     * @param run      the mod's run
     * @param request  the launch request of the run
     * @param display  the display of the client's window, closed by the caller
     * @param canvas   the canvas the scenes draw on
     * @param audio    the audio mixer of the scenes' sounds
     * @param cursor   the surface that shows the window's pointer, closed by the caller
     * @throws IllegalArgumentException if the run's settings hold no engine settings
     */
    public SceneClient(@NotNull ClientPlatform platform, @NotNull ModRun run, @NotNull LaunchRequest request, @NotNull ClientDisplay display,
                       @NotNull Canvas canvas, @NotNull AudioMixer audio, @NotNull CursorSurface cursor) {
        this(platform, run, request, display, false, canvas, audio, cursor);
    }

    private SceneClient(@NotNull ClientPlatform platform, @NotNull ModRun run, @NotNull LaunchRequest request,
                        @NotNull ClientDisplay display, boolean ownsDisplay,
                        @NotNull Canvas canvas, @NotNull AudioMixer audio, @NotNull CursorSurface cursor) {
        this.platform = platform;
        this.run      = run;
        this.request  = request;
        this.display  = display;
        this.canvas   = canvas;
        this.audio    = audio;
        this.cursor   = cursor;

        this.ownsDisplay = ownsDisplay;

        this.music            = new MusicPlaylist(audio);
        this.layers           = new UiLayerStack();
        this.scenes           = new SceneSwitcher<>(this, new SwitchLog(), this.layers.getPointerCapture());
        this.settingsListener = this::applySetting;

        this.time          = 0;
        this.displayScale  = DisplayScale.ONE;
        this.surface       = null;
        this.width         = canvas.getWidth();
        this.height        = canvas.getHeight();
        this.quitRequested = false;

        SettingValues settings = run.getContext().getSettings();

        this.applySetting(EngineSettings.UI_SCALE);
        this.applySetting(EngineSettings.SOUND_VOLUME);
        this.applySetting(EngineSettings.MUSIC_VOLUME);
        settings.addListener(this.settingsListener);
    }

    /**
     * @return the client platform of the run: its sound and video decoders and operating system extras
     */
    public @NotNull ClientPlatform getPlatform() {
        return this.platform;
    }

    /**
     * @return the mod's run: its context (settings, files, locale, logger, translator), identity, game definition, resources, formats and
     *         services
     */
    public @NotNull ModRun getRun() {
        return this.run;
    }

    /**
     * @return the launch request of the run: a requested replay or game to join
     */
    public @NotNull LaunchRequest getLaunchRequest() {
        return this.request;
    }

    /**
     * @return the display of the client's window: its display mode, window size, vertical sync and frame limit, and the window itself
     */
    public @NotNull ClientDisplay getDisplay() {
        return this.display;
    }

    /**
     * @return the canvas the scenes draw on; a scene uploads its textures to it
     */
    public @NotNull Canvas getCanvas() {
        return this.canvas;
    }

    /**
     * @return the audio mixer of the scenes' sounds
     */
    public @NotNull AudioMixer getAudio() {
        return this.audio;
    }

    /**
     * @return the music, which plays across the scenes on its own bus under the audio mixer's master bus
     */
    public @NotNull MusicPlaylist getMusic() {
        return this.music;
    }

    /**
     * @return the surface that shows the window's pointer, for a scene's {@link org.fogofwarlabs.sc4j.engine.client.cursor.CursorController}
     */
    public @NotNull CursorSurface getCursor() {
        return this.cursor;
    }

    /**
     * @return the layer stack of the popups, dialogs and overlays over the scene, with the pointer capture of the running drag
     */
    public @NotNull UiLayerStack getLayers() {
        return this.layers;
    }

    /**
     * @return the scene switcher: a scene requests the next scene with {@link SceneSwitcher#replace}
     */
    public @NotNull SceneSwitcher<SceneClient, Canvas, ClientScene> getScenes() {
        return this.scenes;
    }

    /**
     * @return the client time of the current frame in milliseconds
     */
    public long getTime() {
        return this.time;
    }

    /**
     * @return the display scale the frames are drawn at
     */
    public @NotNull DisplayScale getDisplayScale() {
        return this.displayScale;
    }

    /**
     * Sets the display scale the next frames are drawn at; the window client sets it from the window's monitor when it changes, keeping the
     * user's interface scale.
     *
     * @param displayScale the display scale
     */
    public void setDisplayScale(@NotNull DisplayScale displayScale) {
        this.displayScale = displayScale;
    }

    /**
     * Sets the user's interface scale for the next frames, drawn at the window's content scale times the new user scale. The client sets it from
     * the interface scale of the run's engine settings, so an options screen changes that setting
     * ({@link EngineSettings#UI_SCALE}) instead.
     *
     * @param userScale the user's interface scale, {@code 1} for the operating system's scale
     * @throws IllegalArgumentException if the scale is not positive and finite
     */
    public void setUserScale(float userScale) {
        this.displayScale = DisplayScale.of(this.displayScale.getContentScale(), userScale);
    }

    /**
     * @return the interface surface of the current frame, or {@code null} before the first frame
     */
    public @Nullable UiSurface getSurface() {
        return this.surface;
    }

    /**
     * @return the width of the current frame in logical units
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of the current frame in logical units
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return {@code true} if a scene asked the client to end, {@code false} otherwise
     */
    public boolean isQuitRequested() {
        return this.quitRequested;
    }


    /**
     * Creates the first scene with the mod's factory and opens it.
     *
     * @param factory the mod's factory of the first scene
     * @throws ModException          if the mod refuses the launch request
     * @throws IOException           if the first scene cannot be opened
     * @throws IllegalStateException if the client was started already
     */
    public void start(@NotNull ClientFactory factory) throws ModException, IOException {
        if (this.scenes.getScene() != null) {
            throw Exceptions.newIllegalStateException("The client was started already.");
        }

        this.scenes.start(factory.createFirstScene(this));
    }

    /**
     * Asks the client to end: the next frame is the last.
     */
    public void requestQuit() {
        this.quitRequested = true;
    }

    /**
     * Hands an input event to the layers, then to the current scene, its pointer position converted from framebuffer pixels to the logical
     * units of the current frame's surface (unchanged before the first frame).
     *
     * @param event the event, its pointer position in framebuffer pixels
     * @return {@code true} if a layer or the scene used the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        UiSurface current = this.surface;
        InputEvent handed = event;

        if (current != null && !current.isPixelExact() && (event.isPointerEvent() || event.getType() == InputEvent.Type.WHEEL_SCROLLED)) {
            handed = event.createAt(current.toLogicalX(event.getX()), current.toLogicalY(event.getY()));
        }

        return this.layers.handleInput(handed) || this.scenes.handleInput(handed);
    }

    /**
     * Runs one frame: applies the requested scene switch, updates the scenes and draws them on the canvas over a black background, in the
     * logical units of the framebuffer at the client's display scale, lowered where the scenes or the engine minimum need a larger logical
     * area.
     *
     * @param time              the client time in milliseconds
     * @param framebufferWidth  the framebuffer width in pixels
     * @param framebufferHeight the framebuffer height in pixels
     * @return {@link FrameResult#LAST} once a scene asked the client to end, {@link FrameResult#PRESENTED} otherwise
     * @throws IOException if a scene cannot read a resource it draws
     */
    public @NotNull FrameResult runFrame(long time, int framebufferWidth, int framebufferHeight) throws IOException {
        this.time = time;
        this.cursor.setScale(this.displayScale.getWholeScale());
        this.scenes.applyPendingScene(time);

        UiSurface current = UiSurface.of(framebufferWidth, framebufferHeight, this.displayScale)
                                     .fitTo(this.findMinimumWidth(), this.findMinimumHeight());

        this.surface = current;
        this.width   = current.getWidth();
        this.height  = current.getHeight();

        this.music.update(time);
        this.scenes.update(time);
        this.layers.place(this.width, this.height);

        this.canvas.begin(current);
        this.canvas.fillRectangle(0, 0, this.width, this.height, BACKGROUND_COLOR);

        try {
            this.scenes.draw(this.canvas);
            this.layers.draw(this.canvas);
        } finally {
            this.canvas.end();
        }

        return this.quitRequested ? FrameResult.LAST : FrameResult.PRESENTED;
    }

    private int findMinimumWidth() {
        ClientScene current = this.scenes.getScene();
        int width = Math.max(UiSurface.MINIMUM_WIDTH, current != null ? current.getMinimumWidth() : 0);

        return Math.max(width, this.layers.getMinimumWidth());
    }

    private int findMinimumHeight() {
        ClientScene current = this.scenes.getScene();
        int height = Math.max(UiSurface.MINIMUM_HEIGHT, current != null ? current.getMinimumHeight() : 0);

        return Math.max(height, this.layers.getMinimumHeight());
    }

    private void applySetting(@NotNull SettingKey<?> key) {
        SettingValues settings = this.run.getContext().getSettings();

        if (key.equals(EngineSettings.UI_SCALE)) {
            this.setUserScale(DisplayScale.toUserScale(settings.get(EngineSettings.UI_SCALE)));
        } else if (key.equals(EngineSettings.SOUND_VOLUME)) {
            this.audio.getMasterBus().setGain(settings.get(EngineSettings.SOUND_VOLUME) / PERCENT);
        } else if (key.equals(EngineSettings.MUSIC_VOLUME)) {
            this.music.setVolume(settings.get(EngineSettings.MUSIC_VOLUME) / PERCENT);
        }
    }

    /**
     * Disposes resources: closes the layers, then every scene, then stops the music and closes its player, stops following the run's settings
     * and closes an offscreen display the client made.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.layers::close,
                this.scenes::close,
                this.music::close,
                () -> this.run.getContext().getSettings().removeListener(this.settingsListener)
        );

        if (this.ownsDisplay) {
            IgnoreException.execute(
                    this.display::close
            );
        }
    }
}
