package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * A test mod whose tool {@value #SAVE_TOOL} starts a durable task and shuts the JVM down. The task writes {@value #SAVED_FILE} into the mod's
 * storage once the work scope of the mod closes.
 */
public final class SavingMod implements Mod {
    /**
     * The tool the mod registers.
     */
    public static final @NotNull String SAVE_TOOL = "save";
    /**
     * The storage file written by the durable task.
     */
    public static final @NotNull String SAVED_FILE = "saved.txt";

    private static final long POLL_NANOSECONDS = TimeUnit.MILLISECONDS.toNanos(1);

    private static void saveOnClose(@NotNull WorkScope work, @NotNull Path file) {
        while (!work.isClosed()) {
            LockSupport.parkNanos(POLL_NANOSECONDS);
        }

        try {
            Files.writeString(file, "saved");
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }


    /**
     * Creates a {@link SavingMod} instance.
     */
    public SavingMod() {
        // The test mod has no state.
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run.
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        WorkScope work = context.getWork();
        Path file = context.getFiles().resolve(SAVED_FILE);

        registration.registerTool(SAVE_TOOL, (run, arguments) -> {
            work.getBlocking().executeDurable(SAVE_TOOL, () -> saveOnClose(work, file));
            System.exit(0);

            return 0;
        });
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        // The test mod opened nothing.
    }
}
