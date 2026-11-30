package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.app.FirstSceneFactory;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.replay.ReplayFormatFactory;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.engine.save.SaveFormatFactory;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects what a mod registers during {@link Mod#load} until the host closes the registration.
 */
final class HostModRegistration implements ModRegistration {
    private final @NotNull ModManifest manifest;

    private @Nullable ModApplication application;
    private @Nullable FirstSceneFactory firstScene;
    private @Nullable HeadlessRunner headlessRunner;

    private final @NotNull List<byte @NotNull []> identityData;
    private final GameDefinition.@NotNull Builder simulation;
    private @Nullable ResourceProvider resourceProvider;
    private final @NotNull List<@NotNull ReplayFormatFactory> replayFormats;
    private final @NotNull List<@NotNull SaveFormatFactory> saveFormats;
    private final @NotNull Map<@NotNull String, @NotNull ModTool> tools;

    private boolean closed;

    /**
     * Creates an open {@link HostModRegistration} instance without registrations.
     *
     * @param manifest the manifest of the mod, whose tools the mod may register
     */
    HostModRegistration(@NotNull ModManifest manifest) {
        this.manifest = manifest;

        this.application    = null;
        this.firstScene     = null;
        this.headlessRunner = null;

        this.identityData     = new ArrayList<>();
        this.simulation       = new GameDefinition.Builder();
        this.resourceProvider = null;
        this.replayFormats    = new ArrayList<>();
        this.saveFormats      = new ArrayList<>();
        this.tools            = new LinkedHashMap<>();

        this.closed = false;
    }

    /**
     * @return the registered application, or {@code null} when the mod registered none
     */
    @Nullable ModApplication getApplication() {
        return this.application;
    }

    /**
     * @return the registered factory of the first scene, or {@code null} when the mod registered none
     */
    @Nullable FirstSceneFactory getFirstScene() {
        return this.firstScene;
    }

    /**
     * @return the registered headless runner, or {@code null} when the mod registered none
     */
    @Nullable HeadlessRunner getHeadlessRunner() {
        return this.headlessRunner;
    }

    /**
     * @return the identity data in the order the mod added them
     */
    @NotNull List<byte @NotNull []> getIdentityData() {
        return List.copyOf(this.identityData);
    }

    /**
     * @return the registered resource provider, or {@code null} when the mod registered none
     */
    @Nullable ResourceProvider getResourceProvider() {
        return this.resourceProvider;
    }

    /**
     * @return the factories of the mod's replay formats in registration order
     */
    @NotNull List<@NotNull ReplayFormatFactory> getReplayFormats() {
        return List.copyOf(this.replayFormats);
    }

    /**
     * @return the factories of the mod's save formats in registration order
     */
    @NotNull List<@NotNull SaveFormatFactory> getSaveFormats() {
        return List.copyOf(this.saveFormats);
    }

    /**
     * @return the registered tools by tool id
     */
    @NotNull Map<@NotNull String, @NotNull ModTool> getTools() {
        return Map.copyOf(this.tools);
    }


    /**
     * Registers the application the mod host runs after the registration is closed, for a mod with its own application loop. A
     * mod registers at most one, and then neither a first scene nor a headless runner.
     *
     * @param application the application
     * @throws IllegalStateException if the registration is closed, or an application, a first scene or a headless runner is already registered
     */
    @Override
    public void registerApplication(@NotNull ModApplication application) {
        this.requireOpen();

        if (this.application != null) {
            throw Exceptions.newIllegalStateException("The mod already registered an application.");
        }

        if (this.firstScene != null || this.headlessRunner != null) {
            throw Exceptions.newIllegalStateException("The mod registered its first scene or headless runner; it runs no own application.");
        }

        this.application = application;
    }

    /**
     * Registers the factory of the first scene of the mod's client: the mod host opens the window and the devices, creates the scene and
     * runs its own main loop ({@link org.fogofwarlabs.sc4j.engine.client.app.WindowClient}). A mod registers at most one.
     *
     * @param factory the factory of the first scene
     * @throws IllegalStateException if the registration is closed, or a first scene or an application is already registered
     */
    @Override
    public void registerFirstScene(@NotNull FirstSceneFactory factory) {
        this.requireOpen();

        if (this.firstScene != null) {
            throw Exceptions.newIllegalStateException("The mod already registered its first scene.");
        }

        this.requireNoApplication();
        this.firstScene = factory;
    }

    /**
     * Registers the runner of the mod's {@code --headless} runs. A mod registers at most one; without one it cannot run headless.
     *
     * @param runner the runner
     * @throws IllegalStateException if the registration is closed, or a headless runner or an application is already registered
     */
    @Override
    public void registerHeadlessRunner(@NotNull HeadlessRunner runner) {
        this.requireOpen();

        if (this.headlessRunner != null) {
            throw Exceptions.newIllegalStateException("The mod already registered a headless runner.");
        }

        this.requireNoApplication();
        this.headlessRunner = runner;
    }

    /**
     * Registers the code of a command line tool that the manifest declares ({@code tools}); the mod host runs it on request instead of a
     * client or headless runner.
     *
     * @param toolId the tool id, an entry of the manifest's {@code tools}
     * @param tool   the tool
     * @throws IllegalArgumentException if the manifest declares no tool with the id
     * @throws IllegalStateException    if the registration is closed or a tool with the id is already registered
     */
    @Override
    public void registerTool(@NotNull String toolId, @NotNull ModTool tool) {
        this.requireOpen();

        if (this.manifest.findTool(toolId) == null) {
            throw Exceptions.newIllegalArgumentException("The manifest of {0} declares no tool {1}.", this.manifest.getId(), toolId);
        }

        if (this.tools.containsKey(toolId)) {
            throw Exceptions.newIllegalStateException("The mod already registered its tool {0}.", toolId);
        }

        this.tools.put(toolId, tool);
    }

    /**
     * Adds data to the mod's identity, for example the build number of external data the mod checked. Two runs connect,
     * replay and compare only when their identities are equal; what to add is the mod's choice.
     *
     * @param data the data, copied
     * @throws IllegalStateException if the registration is closed
     */
    @Override
    public void addIdentityData(byte @NotNull [] data) {
        this.requireOpen();
        this.identityData.add(data.clone());
    }

    /**
     * Registers the provider of the mod's resources; the mod host hands it to the mod's run ({@link ModRun#getResourceProvider()}). A mod
     * registers at most one.
     *
     * @param provider the provider
     * @throws IllegalStateException if the registration is closed or a provider is already registered
     */
    @Override
    public void registerResourceProvider(@NotNull ResourceProvider provider) {
        this.requireOpen();

        if (this.resourceProvider != null) {
            throw Exceptions.newIllegalStateException("The mod already registered a resource provider.");
        }

        this.resourceProvider = provider;
    }

    /**
     * Registers a format of the mod's replays: the engine replay format ({@link EngineReplayFormat}) for a mod without its own, or the mod's
     * own. The mod host creates the format with the run's identity once the registration is closed and hands it to the mod's run
     * ({@link ModRun#getReplayFormats()}, in registration order); a requested replay is found among them ({@link ReplayRequest#find}). A mod
     * without replay format plays no replay from the command line.
     *
     * @param factory the factory of the format
     * @throws IllegalStateException if the registration is closed
     */
    @Override
    public void registerReplayFormat(@NotNull ReplayFormatFactory factory) {
        this.requireOpen();
        this.replayFormats.add(factory);
    }

    /**
     * Registers a format of the mod's saved games: the engine save format ({@link EngineSaveFormat}) for a mod without its own, or the mod's
     * own (one per kind of saved game). The mod host creates the format with the run's identity once the registration is closed and hands
     * it to the mod's run ({@link ModRun#getSaveFormats()}, in registration order).
     *
     * @param factory the factory of the format
     * @throws IllegalStateException if the registration is closed
     */
    @Override
    public void registerSaveFormat(@NotNull SaveFormatFactory factory) {
        this.requireOpen();
        this.saveFormats.add(factory);
    }

    /**
     * Returns the definition of the mod's games, open while the registration is open: the mod sets its random generator,
     * limits, slot policies, extension columns, systems and frame phases on it. The mod host builds the definition when
     * the registration is closed and hands it to the mod's run ({@link ModRun#getGameDefinition()}).
     *
     * @return the open definition builder of the mod's games
     * @throws IllegalStateException if the registration is closed
     */
    @Override
    public GameDefinition.@NotNull Builder getSimulation() {
        this.requireOpen();

        return this.simulation;
    }

    /**
     * Builds the definition of the mod's games from what the mod registered; the first call closes the simulation
     * registration.
     *
     * @return the definition
     * @throws IllegalStateException if a frame phase names a system the mod did not register
     */
    @NotNull GameDefinition buildGameDefinition() {
        return this.simulation.build();
    }

    private void requireNoApplication() {
        if (this.application != null) {
            throw Exceptions.newIllegalStateException("The mod registered its own application; it registers no first scene or headless runner.");
        }
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The mod registration is closed.");
        }
    }


    /**
     * Closes the registration: later registrations fail.
     */
    void close() {
        this.closed = true;
    }
}
