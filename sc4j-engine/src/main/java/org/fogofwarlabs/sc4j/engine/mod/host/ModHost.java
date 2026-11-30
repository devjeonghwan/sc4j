package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.app.FirstSceneFactory;
import org.fogofwarlabs.sc4j.engine.client.app.WindowClient;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.ffmpeg.FfmpegVideoDecoder;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.BeaconLink;
import org.fogofwarlabs.sc4j.engine.replay.ReplayFormat;
import org.fogofwarlabs.sc4j.engine.replay.ReplayFormatFactory;
import org.fogofwarlabs.sc4j.engine.save.SaveFormat;
import org.fogofwarlabs.sc4j.engine.save.SaveFormatFactory;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/**
 * Runs one mod in the process: the boot sequence of a mod, its launch and its tools, independent of a command line, a launcher or a window.
 * {@link #open} boots the mod:
 * <ol>
 * <li>check the manifest's engine version;</li>
 * <li>resolve the mod's files ({@link ModHostOptions#getFiles()}, by default the install's) and its pre-run settings (the given values, else
 * the mod's and the shared settings files, an empty directory setting that declares {@code detect} filled from the installation records and
 * saved), validated against the manifest's schema;</li>
 * <li>create the mod's storage folder;</li>
 * <li>create the mod from its source with the class loaders it needs ({@link ModSource}), which becomes the thread's context class loader;</li>
 * <li>{@link Mod#load} with the {@link ModContext} of the run;</li>
 * <li>close the registration, build the game definition and compute the mod identity;</li>
 * <li>create the mod's replay and save formats with the identity and the run's Beacon.Link
 * ({@link ModHostOptions#getBeaconLinkFactory()}), and hand everything to the {@link ModRun}.</li>
 * </ol>
 * Then the caller asks for a launch ({@link #launch}: the mod's application, headless runner or first scene on a window) or a tool
 * ({@link #runTool}), and {@link #close} shuts down in the reverse order of the boot. A failed boot releases what it opened before it throws.
 */
public final class ModHost implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(ModHost.class);

    /**
     * The width of the client window of an engine-only mod, in logical units of its monitor.
     */
    private static final int WINDOW_WIDTH = 1280;
    /**
     * The height of the client window of an engine-only mod, in logical units of its monitor.
     */
    private static final int WINDOW_HEIGHT = 720;

    /**
     * Boots a mod.
     *
     * @param source  the mod
     * @param options what the mod runs with
     * @return the created {@link ModHost} instance with the mod's run
     * @throws ModException           if the mod needs another engine, a required mod is missing, the mod cannot be created or loaded, refuses
     *                                the run or registers an invalid simulation
     * @throws IOException            if the settings files cannot be read or written, or the storage folder cannot be created
     * @throws SettingValuesException if the saved settings are missing or invalid; every problem is logged
     */
    public static @NotNull ModHost open(@NotNull ModSource source, @NotNull ModHostOptions options) throws ModException, IOException,
                                                                                                         SettingValuesException {
        Deque<IgnoreException.Callback> shutdownSteps = new ArrayDeque<>();

        try {
            return boot(source, options, shutdownSteps);
        } catch (ModException | IOException | SettingValuesException | RuntimeException | Error exception) {
            release(shutdownSteps);

            throw exception;
        }
    }

    private static @NotNull ModHost boot(@NotNull ModSource source, @NotNull ModHostOptions options,
                                         @NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps) throws ModException, IOException,
                                                                                                                 SettingValuesException {
        ModManifest manifest = source.getManifest();
        ValidationResult engine = manifest.checkEngine(EngineVersion.CURRENT);

        if (!engine.isValid()) {
            logProblems("MANIFEST", engine);

            throw ModException.create("The mod {0} needs an unsupported engine version.", manifest.getId());
        }

        ModFiles files = resolveFiles(options, manifest);

        LOGGER.info("MOD: {0} {1} (engine {2}, entry {3})", manifest.getId(), manifest.getVersion(), manifest.getEngine(), manifest.getEntry());

        SettingValues settings = options.getSettings() != null ? options.getSettings() : readSettings(options, files, manifest);

        Files.createDirectories(files.getStorageDirectory());
        LOGGER.info("STORAGE: {0}", files.getStorageDirectory());

        LoadedMod loaded = source.load(options);
        Mod mod = loaded.getMod();
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();

        shutdownSteps.push(loaded::close);
        thread.setContextClassLoader(loaded.getClassLoader());
        shutdownSteps.push(() -> thread.setContextClassLoader(previous));

        ModContext context = new ModContext(manifest, settings, files, options.getLocale(), options.getArguments(), Logger.of(mod.getClass()),
                                            options.getTranslator());
        HostModRegistration registration = loadMod(mod, context, manifest);

        shutdownSteps.push(mod::close);

        GameDefinition gameDefinition = buildGameDefinition(registration);
        List<byte[]> identityData = new ArrayList<>(loaded.getRequirementData());

        identityData.addAll(registration.getIdentityData());

        ModIdentity identity = ModIdentity.create(EngineVersion.CURRENT, manifest, source.computeContentDigest(), identityData);

        LOGGER.info("IDENTITY: {0}", identity.describe());

        List<ReplayFormat> replayFormats = new ArrayList<>();
        List<SaveFormat> saveFormats = new ArrayList<>();

        try {
            for (ReplayFormatFactory factory : registration.getReplayFormats()) {
                replayFormats.add(factory.createReplayFormat(identity));
            }

            for (SaveFormatFactory factory : registration.getSaveFormats()) {
                saveFormats.add(factory.createSaveFormat(identity));
            }
        } catch (RuntimeException | LinkageError exception) {
            throw ModException.create(exception, "The mod failed to create its formats: {0}", exception.toString());
        }

        ModHostOptions.BeaconLinkFactory beaconLinkFactory = options.getBeaconLinkFactory();
        BeaconLink beaconLink = beaconLinkFactory == null ? null : beaconLinkFactory.create(identity);
        ModServices services = new ModServices.Builder().setBeaconLink(beaconLink).build();
        ModRun run = new ModRun(context, identity, gameDefinition, registration.getResourceProvider(), replayFormats, saveFormats, services);

        return new ModHost(shutdownSteps, run, registration, options.getClientPlatform());
    }

    private static @NotNull ModFiles resolveFiles(@NotNull ModHostOptions options, @NotNull ModManifest manifest) throws ModException {
        ModFiles files = options.getFiles();

        if (files == null) {
            return options.getInstall().getModFiles(manifest.getId());
        }

        if (!files.getModId().equals(manifest.getId())) {
            throw ModException.create("The files of the mod {0} are given for the mod {1}.", manifest.getId(), files.getModId());
        }

        return files;
    }

    private static @NotNull SettingValues readSettings(@NotNull ModHostOptions options, @NotNull ModFiles files,
                                                       @NotNull ModManifest manifest) throws IOException, SettingValuesException {
        InstallLayout install = options.getInstall();
        SettingValueStore store = new SettingValueStore(manifest.getSettings(), new SettingValuesFile(files.getSettingsFile()),
                                                        new SettingValuesFile(install.getSharedSettingsFile()));

        LOGGER.info("SETTINGS: {0}, shared {1}", store.getModFile().getPath(), store.getSharedFile().getPath());

        try {
            return SettingValues.resolve(manifest.getSettings(), store.resolve(options.getInstallationRecords()));
        } catch (SettingValuesException exception) {
            logProblems("SETTING", exception.getResult());

            throw exception;
        }
    }

    private static @NotNull HostModRegistration loadMod(@NotNull Mod mod, @NotNull ModContext context, @NotNull ModManifest manifest) throws ModException {
        HostModRegistration registration = new HostModRegistration(manifest);

        try {
            mod.load(context, registration);
        } catch (ModException exception) {
            Throwable cause = exception.getCause();

            throw cause == null ? ModException.create("The mod refused the run: {0}", exception.getMessage())
                                : ModException.create(cause, "The mod refused the run: {0}", exception.getMessage());
        } catch (RuntimeException | LinkageError exception) {
            throw ModException.create(exception, "The mod failed to load: {0}", exception.toString());
        } finally {
            registration.close();
        }

        return registration;
    }

    private static @NotNull GameDefinition buildGameDefinition(@NotNull HostModRegistration registration) throws ModException {
        try {
            return registration.buildGameDefinition();
        } catch (IllegalStateException exception) {
            throw ModException.create(exception, "The mod registered an invalid simulation: {0}", exception.getMessage());
        }
    }

    private static float readUserScale(@NotNull SettingValues settings) throws ModException {
        if (!settings.hasValue(DisplayScale.SETTING_KEY)) {
            return 1;
        }

        try {
            return DisplayScale.parseUserScale(settings.getChoice(DisplayScale.SETTING_KEY));
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "The interface scale setting is invalid: {0}", exception.getMessage());
        }
    }

    private static void logProblems(@NotNull String subject, @NotNull ValidationResult result) {
        for (ValidationProblem problem : result.getProblems()) {
            LOGGER.error("{0}: {1}", subject, problem.describe());
        }
    }

    private static void release(@NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps) {
        while (!shutdownSteps.isEmpty()) {
            IgnoreException.execute(
                    shutdownSteps.pop()
            );
        }
    }


    private final @NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps;
    private final @NotNull ModRun run;

    private final @Nullable ModApplication application;
    private final @Nullable FirstSceneFactory firstScene;
    private final @Nullable HeadlessRunner headlessRunner;
    private final @NotNull Map<@NotNull String, @NotNull ModTool> tools;

    private final @Nullable ClientPlatform clientPlatform;

    /**
     * Creates a {@link ModHost} instance of a booted mod.
     *
     * @param shutdownSteps  the steps that release what the boot opened, the last one first
     * @param run            the mod's run
     * @param registration   the closed registration of the mod
     * @param clientPlatform the client platform of a windowed launch, or {@code null} for the desktop platform
     */
    private ModHost(@NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps, @NotNull ModRun run,
                    @NotNull HostModRegistration registration, @Nullable ClientPlatform clientPlatform) {
        this.shutdownSteps = shutdownSteps;
        this.run           = run;

        this.application    = registration.getApplication();
        this.firstScene     = registration.getFirstScene();
        this.headlessRunner = registration.getHeadlessRunner();
        this.tools          = registration.getTools();

        this.clientPlatform = clientPlatform;
    }

    /**
     * @return the mod's run
     */
    public @NotNull ModRun getRun() {
        return this.run;
    }

    /**
     * @return the validated manifest of the mod
     */
    public @NotNull ModManifest getManifest() {
        return this.run.getContext().getManifest();
    }

    /**
     * Finds the factory of the first scene the mod registered, for a client the caller runs itself, such as an offscreen client of a test
     * ({@link org.fogofwarlabs.sc4j.engine.client.app.SceneClient#start}).
     *
     * @return the factory, or {@code null} if the mod registered no first scene
     */
    public @Nullable FirstSceneFactory findFirstScene() {
        return this.firstScene;
    }


    /**
     * Launches the mod and returns when its run ends: the mod's application when it registered one, its headless runner for a headless request,
     * else its first scene on a window of the engine's client ({@link WindowClient}) on the options' client platform (the desktop platform of
     * LWJGL and FFmpeg by default), titled with the manifest's name in the player's locale and drawn at the user's interface scale of the mod's
     * settings.
     *
     * @param request what to start
     * @throws ModException if the mod has nothing that runs the request (no client for a windowed request, no headless runner or headless
     *                      application for a headless one) or refuses the request
     * @throws IOException  if the client cannot read a resource it opens or draws
     */
    public void launch(@NotNull LaunchRequest request) throws ModException, IOException {
        ModApplication modApplication = this.application;
        FirstSceneFactory factory = this.firstScene;
        HeadlessRunner runner = this.headlessRunner;
        String modId = this.getManifest().getId();
        boolean headless = request.isHeadless();

        if (modApplication == null && factory == null && runner == null) {
            throw ModException.create("The mod registered no first scene, headless runner or application.");
        }

        if (modApplication != null) {
            if (headless && !modApplication.isHeadlessCapable()) {
                throw ModException.create("The mod {0} cannot run headless (--headless).", modId);
            }

            modApplication.run(this.run, request);
        } else if (headless) {
            if (runner == null) {
                throw ModException.create("The mod {0} cannot run headless (--headless).", modId);
            }

            runner.run(this.run, request);
        } else {
            if (factory == null) {
                throw ModException.create("The mod {0} has no client; run it with --headless.", modId);
            }

            ModContext context = this.run.getContext();
            WindowSettings window = WindowSettings.builder(this.getManifest().getName().get(context.getLocale().toLanguageTag()), WINDOW_WIDTH,
                                                           WINDOW_HEIGHT)
                                                  .setScaledToMonitor(true)
                                                  .build();

            ClientPlatform platform = this.clientPlatform != null ? this.clientPlatform : new LwjglPlatform(new FfmpegVideoDecoder());

            WindowClient.run(platform, this.run, request, window, readUserScale(context.getSettings()), factory);
        }
    }

    /**
     * Runs a tool of the mod: the code the mod registered for an entry of its manifest's {@code tools}.
     *
     * @param toolId    the tool id
     * @param arguments the tool's arguments
     * @return the tool's exit status
     * @throws ModException if the manifest declares no such tool, the mod registered no code for it, or the tool refuses its arguments or fails
     */
    public int runTool(@NotNull String toolId, @NotNull List<@NotNull String> arguments) throws ModException {
        ModToolEntry entry = this.getManifest().findTool(toolId);
        ModTool tool = this.tools.get(toolId);

        if (entry == null) {
            throw ModException.create("The mod {0} has no tool {1}.", this.getManifest().getId(), toolId);
        }

        if (tool == null) {
            throw ModException.create("The mod {0} registered no code for its tool {1}.", this.getManifest().getId(), toolId);
        }

        LOGGER.info("TOOL: {0} {1}", toolId, arguments);

        return tool.run(this.run, List.copyOf(arguments));
    }

    /**
     * Shuts the mod down in the reverse order of the boot: closes the mod, restores the thread's context class loader and releases the mod's
     * class loaders. The translator, the Beacon.Link and the log stay the caller's.
     */
    @Override
    public void close() {
        release(this.shutdownSteps);
    }
}
