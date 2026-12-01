package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;

/**
 * A test application that writes its launch request and the player's locale to {@value #LAUNCH_FILE} in the mod's storage, and fails when asked
 * to join {@value #FAILING_JOIN}.
 */
public final class RecordingApplication implements ModApplication {
    /**
     * The storage file written by {@link #run}.
     */
    public static final @NotNull String LAUNCH_FILE = "launch.txt";

    /**
     * The join address that makes {@link #run} fail.
     */
    public static final @NotNull String FAILING_JOIN = "localhost:6113";

    private final boolean headlessCapable;

    /**
     * Creates a {@link RecordingApplication} instance.
     *
     * @param headlessCapable whether the application claims it can run headless
     */
    RecordingApplication(boolean headlessCapable) {
        this.headlessCapable = headlessCapable;
    }

    /**
     * @return {@code true} if the application can run without a window, audio and input ({@code --headless}), {@code false} otherwise
     */
    @Override
    public boolean isHeadlessCapable() {
        return this.headlessCapable;
    }

    /**
     * Runs the application until the user or the launch request ends it.
     *
     * @param run     the mod's run: context, identity, game definition, resources, formats and services
     * @param request what to start: headless or not, a replay to play or a game to join
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) {
        JoinTarget join = request.getJoin();

        if (join != null && FAILING_JOIN.equals(join.toString())) {
            throw Exceptions.newIllegalStateException("The test application fails as asked.");
        }

        ReplayRequest replay = request.getReplay();
        String text = "headless=" + request.isHeadless() + "\nreplay=" + (replay == null ? null : replay.getFile()) + "\njoin=" + join +
                      "\narguments=" + run.getContext().getArguments() + "\nidentity=" + run.getIdentity().getModId() +
                      "\nunits=" + run.getGameDefinition().getCapacities().get(Unit.KIND.getCapacityKey()) +
                      "\nreplayFormat=" + (replay == null ? null : replay.getFormat().getName()) +
                      "\nsaveFormats=" + run.getSaveFormats().size() + "\nlocale=" + run.getContext().getLocale() + "\n";

        try {
            Files.writeString(run.getContext().getFiles().resolve(LAUNCH_FILE), text);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }
}
