package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the optional services the process offers a mod's run: its Beacon.Link, the status of the engine's check for a newer SC4J release and the
 * script inspector. A service the run does not offer is absent; nothing of a service is opened before the mod asks it.
 */
public final class ModServices {
    private static final @NotNull Logger LOGGER = Logger.of(ModServices.class);

    /**
     * The services of a run that offers none.
     */
    public static final @NotNull ModServices NONE = new Builder().build();

    /**
     * Builds {@link ModServices} instances.
     */
    public static final class Builder {
        private @Nullable BeaconLink beaconLink;
        private @Nullable ReleaseStatus releaseStatus;

        private @Nullable ScriptInspector scriptInspector;
        private int scriptInspectorPort;

        /**
         * Creates a {@link Builder} instance without services.
         */
        public Builder() {
            this.beaconLink    = null;
            this.releaseStatus = null;

            this.scriptInspector     = null;
            this.scriptInspectorPort = 0;
        }

        /**
         * Sets the run's Beacon.Link.
         *
         * @param beaconLink the Beacon.Link, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setBeaconLink(@Nullable BeaconLink beaconLink) {
            this.beaconLink = beaconLink;

            return this;
        }

        /**
         * Sets the run's release status.
         *
         * @param releaseStatus the release status, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setReleaseStatus(@Nullable ReleaseStatus releaseStatus) {
            this.releaseStatus = releaseStatus;

            return this;
        }

        /**
         * Sets the run's script inspector, which opens its port when the mod first asks for it.
         *
         * @param scriptInspector the inspector, not started, or {@code null} for none
         * @param port            the port of this computer it listens on, or {@code 0} for a free one
         * @return this instance for chaining
         */
        public @NotNull Builder setScriptInspector(@Nullable ScriptInspector scriptInspector, int port) {
            this.scriptInspector     = scriptInspector;
            this.scriptInspectorPort = port;

            return this;
        }

        /**
         * Builds a {@link ModServices} instance with the services set.
         *
         * @return the created {@link ModServices} instance
         */
        public @NotNull ModServices build() {
            return new ModServices(this);
        }
    }


    private final @Nullable BeaconLink beaconLink;
    private final @Nullable ReleaseStatus releaseStatus;

    private @Nullable ScriptInspector scriptInspector;
    private final int scriptInspectorPort;

    /**
     * Creates a {@link ModServices} instance.
     *
     * @param builder the builder
     */
    private ModServices(@NotNull Builder builder) {
        this.beaconLink    = builder.beaconLink;
        this.releaseStatus = builder.releaseStatus;

        this.scriptInspector     = builder.scriptInspector;
        this.scriptInspectorPort = builder.scriptInspectorPort;
    }

    /**
     * Finds the run's Beacon.Link, which opens sessions of the run's mod identity at the nodes the process was given.
     *
     * @return the run's Beacon.Link, or {@code null} if the run offers none (no seed source, a test or a tool)
     */
    public @Nullable BeaconLink findBeaconLink() {
        return this.beaconLink;
    }

    /**
     * Finds the run's release status: how the running SC4J version stands against the latest SC4J release. The engine reads the latest release
     * once per run, on its own thread, when the status is first asked for; a mod shows the status and runs no check of its own.
     *
     * @return the run's release status, or {@code null} if the run offers none (a test or a tool)
     */
    public @Nullable ReleaseStatus findReleaseStatus() {
        return this.releaseStatus;
    }

    /**
     * Finds the run's script inspector, which gives Chrome and Edge DevTools a console and a debugger on the scripts of the mod. It listens on this
     * computer from the first call on, until the run ends.
     *
     * @return the listening inspector, or {@code null} if the run was started without {@code --script-inspector} or its port cannot be used
     */
    @OpenToMods("The user started the run with the inspector.")
    public synchronized @Nullable ScriptInspector findScriptInspector() {
        if (this.scriptInspector != null && !this.scriptInspector.isRunning()) {
            try {
                int port = this.scriptInspector.start(this.scriptInspectorPort);

                LOGGER.info("SCRIPT INSPECTOR: port {0}", port);
            } catch (IOException exception) {
                LOGGER.warning("SCRIPT INSPECTOR: port {0} cannot be used: {1}", this.scriptInspectorPort, exception.getMessage());
                this.scriptInspector = null;
            }
        }

        return this.scriptInspector;
    }
}
