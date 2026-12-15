package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Runs the frames of a client on a {@link ClientHost} ({@link ClientHost#run}).
 */
public interface HostApplication {
    /**
     * Called at the start of every frame, before the window events are polled.
     */
    default void beginFrame() {
    }

    /**
     * Runs one frame: input, simulation, drawing and presenting.
     *
     * @return the outcome of the frame
     * @throws IOException if the frame cannot read or write a file it needs
     */
    @NotNull FrameResult runFrame() throws IOException;

    /**
     * Returns the frame rate limit of the frame just run; the host reads it after a presented frame.
     *
     * @return the frames per second the host paces to, or {@code 0} to present without waiting
     */
    int getFrameRateLimit();

    /**
     * Returns the profile of the application's frames, in which the host measures each pass of its loop as a frame with the
     * {@value ClientHost#EVENTS_SECTION} and {@value ClientHost#PACE_SECTION} sections ({@link ClientHost#run}). The default has none.
     *
     * @return the profile, or {@code null} if the frames are not measured
     */
    default @Nullable Profile getProfile() {
        return null;
    }
}
