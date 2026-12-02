package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds what a loaded mod's run is given: the mod's context, the identity computed for the run, the definition of the mod's games and the
 * games the engine creates from it, the provider of its resources, the formats of its replays and saved games created with the run's
 * identity, the values of its in-game options, and the services of the run. The mod host creates it once the mod is loaded and hands it to the
 * mod's client, headless tasks and tools; what to start is the separate {@link LaunchRequest}.
 * <p>
 * The run's settings ({@link ModContext#getSettings()}: the mod's pre-run settings and the engine's) and its options may change while it runs,
 * for example on the mod's options screen; {@link #saveSettings} keeps both in the mod's files.
 */
public final class ModRun {
    private final @NotNull ModContext context;
    private final @NotNull ModIdentity identity;

    private final @NotNull GameDefinition gameDefinition;
    private final @Nullable ModPlaybackGames games;
    private final @Nullable ResourceProvider resourceProvider;
    private final @NotNull List<@NotNull GameFileFormat<?>> replayFormats;
    private final @NotNull List<@NotNull GameFileFormat<?>> saveFormats;

    private final @NotNull SettingValues options;
    private final @NotNull SettingValueStore settingsStore;
    private final @NotNull SettingValuesFile optionsFile;

    private final @NotNull ModServices services;

    /**
     * Creates a {@link ModRun} instance; only the mod host creates it ({@link org.fogofwarlabs.sc4j.engine.mod.host.ModHost}).
     *
     * @param context          the mod's context
     * @param identity         the mod identity of the run
     * @param gameDefinition   the definition the mod registered for its games
     * @param games            the games or the playback games the engine creates for the mod, or {@code null} if the mod registered none
     * @param resourceProvider the provider of the mod's resources, or {@code null} if the mod registered none
     * @param replayFormats    the formats of the mod's replays in registration order, copied
     * @param saveFormats      the formats of the mod's saved games in registration order, copied
     * @param options          the values of the mod's in-game options
     * @param settingsStore    where the run's settings are saved: the mod's settings file and the shared one
     * @param optionsFile      where the run's options are saved
     * @param services         the services of the run
     */
    @ApiStatus.Internal
    public ModRun(@NotNull ModContext context, @NotNull ModIdentity identity,
                  @NotNull GameDefinition gameDefinition, @Nullable ModPlaybackGames games, @Nullable ResourceProvider resourceProvider,
                  @NotNull List<@NotNull GameFileFormat<?>> replayFormats, @NotNull List<@NotNull GameFileFormat<?>> saveFormats,
                  @NotNull SettingValues options, @NotNull SettingValueStore settingsStore, @NotNull SettingValuesFile optionsFile,
                  @NotNull ModServices services) {
        this.context  = context;
        this.identity = identity;

        this.gameDefinition   = gameDefinition;
        this.games            = games;
        this.resourceProvider = resourceProvider;
        this.replayFormats    = List.copyOf(replayFormats);
        this.saveFormats      = List.copyOf(saveFormats);

        this.options       = options;
        this.settingsStore = settingsStore;
        this.optionsFile   = optionsFile;

        this.services = services;
    }

    /**
     * @return the mod's context: manifest, settings, files, locale, arguments, logger and translator
     */
    public @NotNull ModContext getContext() {
        return this.context;
    }

    /**
     * @return the mod identity of the run
     */
    public @NotNull ModIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return the definition the mod registered for its games; the run creates its games from it
     */
    public @NotNull GameDefinition getGameDefinition() {
        return this.gameDefinition;
    }

    /**
     * @return the games the engine creates for the mod ({@link ModRegistration#registerGames}), or {@code null} if the mod registered none or
     *         only playback games
     */
    public @Nullable ModGames findGames() {
        return this.games instanceof ModGames registered ? registered : null;
    }

    /**
     * Returns the games the engine creates for the mod, for a part of the engine that cannot run without them.
     *
     * @return the games
     * @throws ModException if the mod registered none or only playback games
     */
    public @NotNull ModGames requireGames() throws ModException {
        ModGames registered = this.findGames();

        if (registered == null) {
            throw ModException.create("The mod {0} registered no games.", this.context.getManifest().getId());
        }

        return registered;
    }

    /**
     * @return the games the engine creates for the playback of the mod's replays: its games ({@link ModRegistration#registerGames}) or its
     *         playback games ({@link ModRegistration#registerPlaybackGames}), or {@code null} if the mod registered neither
     */
    public @Nullable ModPlaybackGames findPlaybackGames() {
        return this.games;
    }

    /**
     * Returns the games the engine creates for the playback of the mod's replays, for a part of the engine that plays replays back.
     *
     * @return the games or the playback games
     * @throws ModException if the mod registered neither
     */
    public @NotNull ModPlaybackGames requirePlaybackGames() throws ModException {
        ModPlaybackGames registered = this.games;

        if (registered == null) {
            throw ModException.create("The mod {0} registered no games.", this.context.getManifest().getId());
        }

        return registered;
    }

    /**
     * @return the provider of the mod's resources, or {@code null} if the mod registered none
     */
    public @Nullable ResourceProvider getResourceProvider() {
        return this.resourceProvider;
    }

    /**
     * @return the formats of the mod's replays in registration order, created with the run's identity; the first is the one the mod records
     */
    public @NotNull List<@NotNull GameFileFormat<?>> getReplayFormats() {
        return this.replayFormats;
    }

    /**
     * @return the formats of the mod's saved games in registration order, created with the run's identity
     */
    public @NotNull List<@NotNull GameFileFormat<?>> getSaveFormats() {
        return this.saveFormats;
    }

    /**
     * @return the values of the mod's in-game options ({@link ModRegistration#registerOptions}); empty when the mod registered none
     */
    public @NotNull SettingValues getOptions() {
        return this.options;
    }

    /**
     * @return the services of the run, such as its Beacon.Link
     */
    public @NotNull ModServices getServices() {
        return this.services;
    }


    /**
     * Saves the run's settings ({@link ModContext#getSettings()}) to the mod's settings file and, for shared settings, the shared one, and the
     * run's options ({@link #getOptions()}) to the mod's options file, each replaced atomically where the file system allows.
     *
     * @throws IOException if a file cannot be read or written, or the shared settings file is not valid
     */
    public void saveSettings() throws IOException {
        try {
            this.settingsStore.write(this.context.getSettings().toSavedValues());
        } catch (SettingValuesException exception) {
            throw Exceptions.newIOException(exception, "The shared settings file is not valid: {0}", exception.getMessage());
        }

        this.optionsFile.write(this.options.toSavedValues());
    }
}
