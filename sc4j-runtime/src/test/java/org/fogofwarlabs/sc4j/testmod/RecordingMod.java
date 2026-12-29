package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A test mod that registers a unit pool capacity of {@value #UNIT_LIMIT}, the {@link RecordingTask} as a headless task when its setting
 * {@value #HEADLESS_SETTING} is on, the engine replay and save formats (no command types, no factions or options) and the tools
 * {@value #ECHO_TOOL}, {@value #READ_TOOL} and {@value #RESTART_TOOL}, and writes {@value #CLOSED_FILE} into its storage when it is closed. Its
 * package lies outside the protected engine packages; the runtime loads it from the test jar.
 */
public final class RecordingMod implements Mod {
    /**
     * The storage file written by {@link #close()}.
     */
    public static final @NotNull String CLOSED_FILE = "closed.txt";

    /**
     * The boolean setting that registers the mod's headless task when it is on.
     */
    public static final @NotNull String HEADLESS_SETTING = "headlessCapable";

    /**
     * The unit pool capacity the mod registers for its games.
     */
    public static final int UNIT_LIMIT = 12;

    /**
     * The tool the mod registers: it writes its arguments into {@value #TOOL_FILE} and ends with their count as its status.
     */
    public static final @NotNull String ECHO_TOOL = "echo";
    /**
     * The storage file written by the {@value #ECHO_TOOL} tool.
     */
    public static final @NotNull String TOOL_FILE = "tool.txt";

    /**
     * The tool the mod registers: it reads the file its argument names and writes the text, or {@value #DENIED} if it may not read the file, into
     * {@value #TOOL_FILE}.
     */
    public static final @NotNull String READ_TOOL = "read";
    /**
     * What the {@value #READ_TOOL} tool writes for a file it may not read.
     */
    public static final @NotNull String DENIED = "denied";

    /**
     * The tool the mod registers: it starts the runtime again with its arguments and ends with the exit status of that run.
     */
    public static final @NotNull String RESTART_TOOL = "restart";

    private @Nullable LocalFile closedFile;

    /**
     * Creates a {@link RecordingMod} instance.
     */
    public RecordingMod() {
        this.closedFile = null;
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run ({@link ModRun#getContext()}).
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        this.closedFile = context.getFiles().getFile(CLOSED_FILE);

        registration.addIdentityData(context.getManifest().getId().getBytes(StandardCharsets.UTF_8));
        registration.getGameDefinition().setPoolCapacity(Unit.KIND, UNIT_LIMIT);

        if (context.getSettings().get(SettingKey.of(HEADLESS_SETTING, Boolean.class))) {
            registration.registerHeadlessTask(new TestTask(new RecordingTask()));
        }

        registration.registerTool(ECHO_TOOL, RecordingMod::echo);
        registration.registerTool(READ_TOOL, RecordingMod::read);
        registration.registerTool(RESTART_TOOL, RecordingMod::restart);

        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);
        GameSetupCodec setupCodec = new GameSetupCodec(List.of(), List.of());

        commands.freeze();
        registration.registerReplayFormat(fileContext -> new EngineReplayFormat(fileContext.getIdentity(), commands, setupCodec));
        registration.registerSaveFormat(fileContext -> new EngineSaveFormat(fileContext.getIdentity(), setupCodec));
    }

    private static int echo(@NotNull ModRun run, @NotNull ProgramArguments arguments) throws ModException {
        writeToolFile(run, arguments + " " + run.getContext().getArguments());

        return arguments.getTexts().size();
    }

    private static int read(@NotNull ModRun run, @NotNull ProgramArguments arguments) throws ModException {
        String text;

        try {
            text = arguments.getFile(arguments.getTexts().getFirst()).readText();
        } catch (PermissionDeniedException exception) {
            text = DENIED;
        } catch (IOException exception) {
            throw ModException.create(exception, "The file cannot be read: {0}", exception.getMessage());
        }

        writeToolFile(run, text);

        return 0;
    }

    private static int restart(@NotNull ModRun run, @NotNull ProgramArguments arguments) throws ModException {
        try {
            return run.getContext().getRuntimeStarter().start(arguments.getTexts()).waitFor();
        } catch (IOException | InterruptedException exception) {
            throw ModException.create(exception, "The runtime cannot be started again: {0}", exception.toString());
        }
    }

    private static void writeToolFile(@NotNull ModRun run, @NotNull String text) throws ModException {
        try {
            run.getContext().getFiles().getFile(TOOL_FILE).writeText(text);
        } catch (IOException exception) {
            throw ModException.create(exception, "The tool file cannot be written: {0}", exception.getMessage());
        }
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        LocalFile closed = this.closedFile;

        if (closed == null) {
            return;
        }

        try {
            closed.writeText("closed");
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }
}
