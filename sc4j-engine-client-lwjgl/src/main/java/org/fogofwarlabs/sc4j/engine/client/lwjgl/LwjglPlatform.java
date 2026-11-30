package org.fogofwarlabs.sc4j.engine.client.lwjgl;

import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.MonotonicHostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwClientHost;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwHostWindow;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.openal.OpenAlAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.stb.VorbisSoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsHostTickClock;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsSystemPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.GammaControl;
import org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs a client on the desktop through LWJGL: the {@link ClientPlatform} of a window. Its host is GLFW with OpenGL 3.3 core profile windows and
 * graphics devices, its audio is OpenAL on the default output, its sounds decode as RIFF WAVE and Ogg Vorbis ({@code stb_vorbis}), and its
 * tick clock is the Windows tick count on Windows and the monotonic clock elsewhere. The extras are the Windows pointer speed and the GLFW gamma
 * ramp of a fullscreen window's monitor, where the platform allows them. The video decoder is given, since it is not part of LWJGL.
 */
public final class LwjglPlatform implements ClientPlatform {
    private static final @NotNull String NAME = "LWJGL";

    /**
     * Offers the Windows pointer speed and the GLFW gamma control.
     */
    private static final class LwjglExtras implements PlatformExtras {
        private final @Nullable SystemPointerSpeed pointerSpeed;

        private LwjglExtras() {
            this.pointerSpeed = WindowsSystemPointerSpeed.create();
        }

        @Override
        public @Nullable SystemPointerSpeed findPointerSpeed() {
            return this.pointerSpeed;
        }

        @Override
        public @Nullable GammaControl findGammaControl(@NotNull HostWindow window) {
            return window instanceof GlfwHostWindow glfwWindow ? glfwWindow.findGammaControl() : null;
        }
    }

    private final @NotNull VideoDecoder videoDecoder;
    private final @NotNull SoundDecoder soundDecoder;
    private final @NotNull HostTickClock tickClock;
    private final @NotNull PlatformExtras extras;

    /**
     * Creates a {@link LwjglPlatform} instance; nothing native is loaded until a host or a device is opened, except the Windows system functions
     * of the tick clock and the pointer speed on Windows.
     *
     * @param videoDecoder the video decoder of the platform, {@link VideoDecoder#NONE} without video
     */
    public LwjglPlatform(@NotNull VideoDecoder videoDecoder) {
        HostTickClock windowsClock = WindowsHostTickClock.create();

        this.videoDecoder = videoDecoder;
        this.soundDecoder = new VorbisSoundDecoder();
        this.tickClock    = windowsClock != null ? windowsClock : new MonotonicHostTickClock();
        this.extras       = new LwjglExtras();
    }

    /**
     * @return {@code "LWJGL"}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return the RIFF WAVE and Ogg Vorbis decoder
     */
    @Override
    public @NotNull SoundDecoder getSoundDecoder() {
        return this.soundDecoder;
    }

    /**
     * @return the video decoder given to the platform
     */
    @Override
    public @NotNull VideoDecoder getVideoDecoder() {
        return this.videoDecoder;
    }

    /**
     * @return the Windows tick count on Windows when its system function can be bound, the monotonic clock otherwise
     */
    @Override
    public @NotNull HostTickClock getTickClock() {
        return this.tickClock;
    }

    /**
     * @return the Windows pointer speed and the GLFW gamma control, where the platform allows them
     */
    @Override
    public @NotNull PlatformExtras getExtras() {
        return this.extras;
    }


    /**
     * Creates a GLFW host: installs an error callback that prints the library's errors to the standard error stream and initializes GLFW.
     *
     * @return the created {@link ClientHost} instance, closed by the caller
     * @throws IllegalStateException if GLFW cannot be initialized
     */
    @Override
    public @NotNull ClientHost createHost() {
        return GlfwClientHost.initialize();
    }

    /**
     * Opens OpenAL on the system's default output. HRTF is off: voices are mixed in plain stereo.
     *
     * @return the opened device, closed by the caller
     * @throws IllegalStateException if the device or its context cannot be opened
     */
    @Override
    public @NotNull AudioDevice openAudio() {
        return OpenAlAudioDevice.open();
    }
}
