package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.replay.ReplayFormat;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.save.SaveFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds what a loaded mod's run is given: the mod's context, the identity computed for the run, the definition of the mod's games, the provider
 * of its resources, the formats of its replays and saved games created with the run's identity, and the services of the run. The mod host
 * creates it once the mod is loaded and hands it to the mod's client, headless runner, application and tools; what to start is the separate
 * {@link LaunchRequest}.
 */
public final class ModRun {
    private final @NotNull ModContext context;
    private final @NotNull ModIdentity identity;

    private final @NotNull GameDefinition gameDefinition;
    private final @Nullable ResourceProvider resourceProvider;
    private final @NotNull List<@NotNull ReplayFormat> replayFormats;
    private final @NotNull List<@NotNull SaveFormat> saveFormats;

    private final @NotNull ModServices services;

    /**
     * Creates a {@link ModRun} instance; the mod host creates it.
     *
     * @param context          the mod's context
     * @param identity         the mod identity of the run
     * @param gameDefinition   the definition the mod registered for its games
     * @param resourceProvider the provider of the mod's resources, or {@code null} if the mod registered none
     * @param replayFormats    the formats of the mod's replays in registration order, copied
     * @param saveFormats      the formats of the mod's saved games in registration order, copied
     * @param services         the services of the run
     */
    public ModRun(@NotNull ModContext context, @NotNull ModIdentity identity,
                  @NotNull GameDefinition gameDefinition, @Nullable ResourceProvider resourceProvider,
                  @NotNull List<@NotNull ReplayFormat> replayFormats, @NotNull List<@NotNull SaveFormat> saveFormats,
                  @NotNull ModServices services) {
        this.context  = context;
        this.identity = identity;

        this.gameDefinition   = gameDefinition;
        this.resourceProvider = resourceProvider;
        this.replayFormats    = List.copyOf(replayFormats);
        this.saveFormats      = List.copyOf(saveFormats);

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
     * @return the provider of the mod's resources, or {@code null} if the mod registered none
     */
    public @Nullable ResourceProvider getResourceProvider() {
        return this.resourceProvider;
    }

    /**
     * @return the formats of the mod's replays in registration order, created with the run's identity; the first is the one the mod records
     */
    public @NotNull List<@NotNull ReplayFormat> getReplayFormats() {
        return this.replayFormats;
    }

    /**
     * @return the formats of the mod's saved games in registration order, created with the run's identity
     */
    public @NotNull List<@NotNull SaveFormat> getSaveFormats() {
        return this.saveFormats;
    }

    /**
     * @return the services of the run, such as its Beacon.Link
     */
    public @NotNull ModServices getServices() {
        return this.services;
    }
}
