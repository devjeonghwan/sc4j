package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.LongSupplier;

/**
 * Drives the frames of a client without a control: the client time of a frame is the time that the frame loop passes to it, all window input
 * reaches the client, and each frame is drawn unless a scene skips it.
 */
final class HostFrameDriver implements FrameDriver {
    private long time;

    /**
     * Creates a {@link HostFrameDriver} instance at the client time {@code 0}.
     */
    HostFrameDriver() {
        this.time = 0L;
    }

    /**
     * @return the control of the client, or {@code null} if the client has none
     */
    @Override
    public @Nullable ClientControl findControl() {
        return null;
    }

    /**
     * Returns the current client time. In a client with a control, a game that is shown within a frame can change it.
     *
     * @return the client time in milliseconds
     */
    @Override
    public long getTime() {
        return this.time;
    }

    /**
     * Returns whether new window input reaches the client ({@link #acceptWindowInput}).
     *
     * @return {@code true} if window input is accepted, {@code false} otherwise
     */
    @Override
    public boolean isWindowInputAccepted() {
        return true;
    }

    /**
     * Returns whether a drag may clip the pointer of the window.
     *
     * @return {@code true} if a drag may clip the pointer, {@code false} otherwise
     */
    @Override
    public boolean canClipPointer() {
        return true;
    }

    /**
     * Returns how the frame loop waits after the frame that ended.
     *
     * @param minimized {@code true} if the window is minimized and has no framebuffer, {@code false} otherwise
     * @return the wait
     */
    @Override
    public @NotNull Wait getWait(boolean minimized) {
        return minimized ? Wait.EVENTS : Wait.FRAME_LIMIT;
    }


    /**
     * Prepares the driver before the first scene is created.
     */
    @Override
    public void start() {
    }

    /**
     * Opens the script console after the first scene was created and before it opens. Does nothing for a driver without a console.
     */
    @Override
    public void openConsole() {
    }

    /**
     * Begins the opening of a scene.
     */
    @Override
    public void beginOpening() {
    }

    /**
     * Ends the opening of a scene that did not fail.
     */
    @Override
    public void endOpening() {
    }

    /**
     * Ends the opening of a scene that failed.
     *
     * @param failure the exception that the scene threw
     */
    @Override
    public void failOpening(@NotNull Exception failure) {
    }

    /**
     * Begins a frame and sets the client time.
     *
     * @param hostTime          the time in milliseconds that the frame loop passes to the frame
     * @param framebufferWidth  the framebuffer width in pixels, {@code 0} while the window is minimized
     * @param framebufferHeight the framebuffer height in pixels, {@code 0} while the window is minimized
     */
    @Override
    public void beginFrame(long hostTime, int framebufferWidth, int framebufferHeight) {
        this.time = hostTime;
    }

    /**
     * Reads the time that stamps a button press of the window.
     *
     * @param inputClock the input clock of the client in milliseconds
     * @return the time in milliseconds
     */
    @Override
    public long readInputTime(@NotNull LongSupplier inputClock) {
        return inputClock.getAsLong();
    }

    /**
     * Tests whether an event of the window reaches the client. Must be called once for each event.
     *
     * @param event the event
     * @return {@code true} if the event reaches the client, {@code false} otherwise
     */
    @Override
    public boolean acceptWindowInput(@NotNull InputEvent event) {
        return true;
    }

    /**
     * Ends the update of the frame, after the scenes updated.
     */
    @Override
    public void endUpdate() {
    }

    /**
     * Returns whether the frame is drawn. The result is valid between {@link #endUpdate()} and {@link #endFrame}.
     *
     * @param skipped {@code true} if a scene skipped the drawing ({@link SceneClient#skipFrame()}), {@code false} otherwise
     * @return {@code true} if the frame is drawn, {@code false} otherwise
     */
    @Override
    public boolean isFrameDrawn(boolean skipped) {
        return !skipped;
    }

    /**
     * Ends the frame.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    @Override
    public void endFrame(boolean drawn) {
    }

    /**
     * Disposes resources. Called after the scenes closed.
     */
    @Override
    public void close() {
    }
}
