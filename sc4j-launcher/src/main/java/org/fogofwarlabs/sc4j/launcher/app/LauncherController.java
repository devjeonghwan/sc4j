package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.beaconlink.client.firewall.FirewallState;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListProblem;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListReading;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.fogofwarlabs.sc4j.catalog.mods.ModRelease;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkConnectivity;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.form.SettingsForm;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.install.ModInstaller;
import org.fogofwarlabs.sc4j.launcher.install.ModReleaseState;
import org.fogofwarlabs.sc4j.launcher.install.ModSource;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeCommandLine;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeListener;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeProcess;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeRun;
import org.fogofwarlabs.sc4j.launcher.nodes.NodePingResult;
import org.fogofwarlabs.sc4j.launcher.nodes.NodePinger;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSessionView;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettings;
import org.fogofwarlabs.sc4j.launcher.settings.WindowState;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Holds the state of a running launcher and runs its actions, apart from any view: the launcher settings, the node list (the shipped seed
 * list until the user saves a node list), the mod list and the newer releases of its mods, the logged-in account and its session, the
 * looks for a newer launcher version and the running run. Background work (pings and looks for updates) runs on the background executor of
 * the {@link LauncherServices}; its results, the session's changes and the run's output come to the state on the user interface executor.
 * Every method is called on the user interface thread, and the {@link Listener} is called there too.
 * <p>
 * Updates come from GitHub releases ({@link #startChecks}, at the start and periodically): the Update dialog of a newer launcher version
 * opens by itself once per version and run ({@link #isUpdateOffered}), unless the player skipped the version. Starting a mod that is not
 * known to be its latest release asks first ({@link #findUnconfirmedState}); the confirmation holds for the jar and version until the
 * launcher ends. The first time in a run that the session finds the network restricted ({@link LinkConnectivity#RESTRICTED}), the network
 * warning shows until the user closes it or the session finds direct connections working ({@link LinkConnectivity#DIRECT},
 * {@link LinkConnectivity#OPEN}); while the firewall has no rule for the launcher or blocks it ({@link FirewallState#NO_RULE},
 * {@link FirewallState#BLOCKED}), the firewall warning shows until the user closes it for the run.
 */
public final class LauncherController {
    /**
     * The time between two automatic looks for a newer launcher version and newer mod releases while the launcher runs.
     */
    private static final @NotNull Duration UPDATE_CHECK_PERIOD = Duration.ofMinutes(30);
    /**
     * The time between two tests whether the automatic look is due ({@link #isUpdateCheckDue}); short, so that a look missed while the
     * computer slept follows soon after it wakes.
     */
    private static final @NotNull Duration UPDATE_CHECK_TICK = Duration.ofMinutes(5);
    private static final @NotNull String CONFIRMED_VERSION_SEPARATOR = "@";

    /**
     * Receives the changes of the launcher's state that its view shows, on the user interface thread. Every method does nothing by default.
     */
    public interface Listener {
        /**
         * Called after the session of the logged-in account published new views.
         */
        default void onSessionChanged() {
        }

        /**
         * Called when the launcher's notices changed: a settings file problem, why the last update failed, a newer launcher version, the
         * network warning or the firewall warning.
         */
        default void onNoticesChanged() {
        }

        /**
         * Called after the mods folder was scanned again ({@link #getCatalog}).
         */
        default void onCatalogChanged() {
        }

        /**
         * Called when the newer releases of the installed mods changed ({@link #getModUpdateTags}).
         */
        default void onModUpdatesChanged() {
        }

        /**
         * Called when a look for a newer launcher version started or ended ({@link #isUpdateChecking}).
         */
        default void onUpdateStatusChanged() {
        }

        /**
         * Called when the launcher opens the Update dialog of a newer launcher version.
         *
         * @param release the newer version
         */
        default void onLauncherUpdateOpened(@NotNull LauncherRelease release) {
        }

        /**
         * Called when a game started or ended ({@link #isRunning}).
         */
        default void onRunningChanged() {
        }

        /**
         * Called when the runtime of a run printed a line, after the run recorded it.
         *
         * @param run  the run
         * @param line the line without its line terminator
         */
        default void onRunOutput(@NotNull RuntimeRun run, @NotNull String line) {
        }

        /**
         * Called when the runtime of a run ended, after the run recorded its end.
         *
         * @param run the run
         */
        default void onRunFinished(@NotNull RuntimeRun run) {
        }
    }

    /**
     * Passes the events of a runtime process from its output thread to the user interface thread, in order and in batches, so a fast output
     * does not flood the event queue.
     */
    private final class RunEvents implements RuntimeListener {
        private final @NotNull RuntimeRun run;
        private final @NotNull Queue<@NotNull String> lines;
        private final @NotNull AtomicBoolean scheduled;

        private volatile boolean ended;
        private volatile int status;

        /**
         * Creates a {@link RunEvents} instance.
         *
         * @param run the run the events belong to
         */
        private RunEvents(@NotNull RuntimeRun run) {
            this.run       = run;
            this.lines     = new ConcurrentLinkedQueue<>();
            this.scheduled = new AtomicBoolean(false);

            this.ended  = false;
            this.status = 0;
        }

        /**
         * Called when the runtime prints a line on its standard output or standard error.
         *
         * @param line the line without its line terminator
         */
        @Override
        public void onOutput(@NotNull String line) {
            this.lines.add(line);
            this.schedule();
        }

        /**
         * Called once when the runtime process has ended, after its last output line.
         *
         * @param status the process exit status
         */
        @Override
        public void onExit(int status) {
            this.status = status;
            this.ended  = true;
            this.schedule();
        }

        private void schedule() {
            if (!this.scheduled.getAndSet(true)) {
                LauncherController.this.uiExecutor.execute(this::deliver);
            }
        }

        private void deliver() {
            this.scheduled.set(false);

            String line = this.lines.poll();

            while (line != null) {
                LauncherController.this.showOutput(this.run, line);
                line = this.lines.poll();
            }

            if (this.ended && this.lines.isEmpty() && this.run.isRunning()) {
                LauncherController.this.finishRun(this.run, this.status);
            }
        }
    }


    /**
     * Tells whether the launcher opens the Update dialog of a newer version by itself: once per version and run, while an account is logged in
     * and no game runs, and not for the version the player chose to skip.
     *
     * @param update   the newer version the check found, or {@code null} when the launcher is up to date
     * @param settings the launcher settings, which name the skipped version
     * @param loggedIn whether an account is logged in
     * @param running  whether a game runs
     * @param offered  the version whose dialog was opened in this run already, or {@code null} when none was
     * @return {@code true} if the dialog opens, {@code false} otherwise
     */
    static boolean isUpdateOffered(@Nullable LauncherRelease update, @NotNull LauncherSettings settings, boolean loggedIn, boolean running,
                                   @Nullable SemanticVersion offered) {
        return update != null && loggedIn && !running && (offered == null || !offered.toString().equals(update.getVersion().toString())) &&
               !settings.isSkipped(update.getVersion());
    }

    /**
     * Tells whether the periodic look for a newer launcher version is due: {@link #UPDATE_CHECK_PERIOD} after the last automatic look.
     *
     * @param lastCheck when the last automatic look started, or {@code null} before the first one
     * @param now       the current time
     * @return {@code true} if the look is due, {@code false} otherwise
     */
    static boolean isUpdateCheckDue(@Nullable Instant lastCheck, @NotNull Instant now) {
        return lastCheck == null || !now.isBefore(lastCheck.plus(UPDATE_CHECK_PERIOD));
    }

    /**
     * Names a mod's jar and version for the confirmations of the runs ({@link #confirmVersion}).
     *
     * @param entry the mod
     * @return the jar name and the manifest version
     */
    private static @NotNull String getConfirmedVersion(@NotNull ModEntry entry) {
        ModManifest manifest = entry.getManifest();

        return entry.getJarName() + CONFIRMED_VERSION_SEPARATOR + (manifest == null ? "" : manifest.getVersion().toString());
    }

    /**
     * @return the Java program the runs start the runtime with
     */
    private static @NotNull Path getRuntimeProgram() {
        return RuntimeCommandLine.getJavaProgram(RuntimeCommandLine.getLauncherJavaHome(), RuntimeCommandLine.isWindows());
    }


    private final @NotNull LauncherServices services;
    private final @NotNull Executor uiExecutor;

    private final @NotNull Set<@NotNull String> confirmedVersions;
    private @NotNull Listener listener;

    private @Nullable String settingsProblem;
    private @NotNull LauncherSettings settings;
    private @NotNull LauncherTexts texts;
    private @Nullable NodeListProblem nodesProblem;
    private @NotNull List<@NotNull ConfiguredNode> nodes;
    private @Nullable String catalogProblem;
    private @NotNull ModCatalog catalog;
    private @Nullable String selectedJar;
    private @NotNull Map<@NotNull String, @NotNull ModRelease> modUpdates;

    private @Nullable Account account;
    private @Nullable LauncherSessionView session;
    private boolean networkWarned;
    private boolean networkWarningShown;
    private @NotNull FirewallState shownFirewall;
    private boolean firewallDismissed;

    private @Nullable LauncherRelease launcherUpdate;
    private @Nullable SemanticVersion offeredVersion;
    private @Nullable Instant lastUpdateCheck;
    private @Nullable ScheduledFuture<?> updateCheckTimer;
    private boolean updateChecking;
    private @Nullable ReleaseProblem updateProblem;
    private boolean updateCurrent;
    private @Nullable String updateFailure;

    private @Nullable RuntimeRun run;
    private boolean running;

    /**
     * Creates a {@link LauncherController} instance, reads the install's launcher settings, node list and mods, and gives the translation the
     * device and preset of the launcher settings.
     *
     * @param services   the launcher's services
     * @param uiExecutor runs the results of the background work and the run's output on the user interface thread
     */
    public LauncherController(@NotNull LauncherServices services, @NotNull Executor uiExecutor) {
        this.services   = services;
        this.uiExecutor = uiExecutor;

        this.confirmedVersions = new HashSet<>();
        this.listener          = new Listener() {
        };

        this.settingsProblem = null;
        this.settings        = this.readSettings();
        this.texts           = LauncherTexts.of(UiLanguage.select(this.settings.getLanguage(), Locale.getDefault()));
        this.nodesProblem    = null;
        this.nodes           = this.readNodes();
        this.catalogProblem  = null;
        this.catalog         = this.scanCatalog();
        this.selectedJar     = this.settings.getLastMod();
        this.modUpdates      = new LinkedHashMap<>();

        this.account             = null;
        this.session             = null;
        this.networkWarned       = false;
        this.networkWarningShown = false;
        this.shownFirewall       = FirewallState.CHECKING;
        this.firewallDismissed   = false;

        this.launcherUpdate   = null;
        this.offeredVersion   = null;
        this.lastUpdateCheck  = null;
        this.updateCheckTimer = null;
        this.updateChecking   = false;
        this.updateProblem    = null;
        this.updateCurrent    = false;
        this.updateFailure    = null;

        this.run     = null;
        this.running = false;

        this.services.getTranslation().setDevice(this.settings.getTranslationDevice());
        this.services.getTranslation().choose(this.settings.getTranslationPreset());
    }

    /**
     * @return the launcher's services
     */
    public @NotNull LauncherServices getServices() {
        return this.services;
    }

    /**
     * Sets the listener of the state's changes.
     *
     * @param listener the listener
     */
    public void setListener(@NotNull Listener listener) {
        this.listener = listener;
    }

    /**
     * @return the texts in the language of the launcher settings, or of the operating system when the settings name none
     */
    public @NotNull LauncherTexts getTexts() {
        return this.texts;
    }

    /**
     * @return the launcher settings
     */
    public @NotNull LauncherSettings getSettings() {
        return this.settings;
    }

    /**
     * @return why the launcher settings could not be read or saved, or {@code null} when they could
     */
    public @Nullable String getSettingsProblem() {
        return this.settingsProblem;
    }

    /**
     * @return the node list
     */
    public @NotNull List<@NotNull ConfiguredNode> getNodes() {
        return this.nodes;
    }

    /**
     * @return why the node list could not be read, or {@code null} when it could
     */
    public @Nullable NodeListProblem getNodesProblem() {
        return this.nodesProblem;
    }

    /**
     * @return the mods of the install
     */
    public @NotNull ModCatalog getCatalog() {
        return this.catalog;
    }

    /**
     * @return why the mods folder could not be read, or {@code null} when it could
     */
    public @Nullable String getCatalogProblem() {
        return this.catalogProblem;
    }

    /**
     * @return the jar name of the mod selected last, or {@code null} when none was
     */
    public @Nullable String getSelectedJar() {
        return this.selectedJar;
    }

    /**
     * Sets the jar name of the selected mod, which the launcher selects again when it lists the mods.
     *
     * @param jarName the jar name
     */
    public void setSelectedJar(@NotNull String jarName) {
        this.selectedJar = jarName;
    }

    /**
     * Finds the newer release of a mod installed from a release.
     *
     * @param jarName the mod's jar name
     * @return the newer release, or {@code null} when none is known
     */
    public @Nullable ModRelease getModUpdate(@NotNull String jarName) {
        return this.modUpdates.get(jarName);
    }

    /**
     * @return the tags of the newer releases of the mods installed from releases, by jar name
     */
    public @NotNull Map<@NotNull String, @NotNull String> getModUpdateTags() {
        Map<String, String> tags = new LinkedHashMap<>();

        for (Map.Entry<String, ModRelease> update : this.modUpdates.entrySet()) {
            tags.put(update.getKey(), update.getValue().getTag());
        }

        return tags;
    }

    /**
     * @return the logged-in account, or {@code null} on the login step
     */
    public @Nullable Account getAccount() {
        return this.account;
    }

    /**
     * @return the session of the logged-in account, or {@code null} on the login step
     */
    public @Nullable LauncherSessionView getSession() {
        return this.session;
    }

    /**
     * @return the newer launcher version the last look found, or {@code null} when the launcher is up to date or no look ended yet
     */
    public @Nullable LauncherRelease getLauncherUpdate() {
        return this.launcherUpdate;
    }

    /**
     * @return {@code true} if a look for a newer launcher version runs, {@code false} otherwise
     */
    public boolean isUpdateChecking() {
        return this.updateChecking;
    }

    /**
     * @return why the last look the user asked for failed, or {@code null} when it did not
     */
    public @Nullable ReleaseProblem getUpdateProblem() {
        return this.updateProblem;
    }

    /**
     * @return {@code true} if the last look the user asked for found the launcher up to date, {@code false} otherwise
     */
    public boolean isUpdateCurrent() {
        return this.updateCurrent;
    }

    /**
     * @return why the last update failed, or {@code null} when it did not fail
     */
    public @Nullable String getUpdateFailure() {
        return this.updateFailure;
    }

    /**
     * @return the newer launcher version that the update notice shows: once logged in and unless the player skipped it, or {@code null}
     */
    public @Nullable LauncherRelease getNotifiedUpdate() {
        LauncherRelease available = this.launcherUpdate;

        return available != null && this.account != null && !this.settings.isSkipped(available.getVersion()) ? available : null;
    }

    /**
     * @return {@code true} if the network warning shows, {@code false} otherwise
     */
    public boolean isNetworkWarningShown() {
        return this.networkWarningShown && this.account != null;
    }

    /**
     * @return {@code true} if the firewall warning shows, {@code false} otherwise
     */
    public boolean isFirewallWarningShown() {
        return (this.shownFirewall == FirewallState.NO_RULE || this.shownFirewall == FirewallState.BLOCKED) && this.account != null &&
               !this.firewallDismissed;
    }

    /**
     * @return the last run, or {@code null} before the first one
     */
    public @Nullable RuntimeRun getRun() {
        return this.run;
    }

    /**
     * @return {@code true} if a game runs, {@code false} otherwise
     */
    public boolean isRunning() {
        return this.running;
    }


    /**
     * Finds the display name of a mod of the install by its id, or the id itself when the install has no such mod.
     *
     * @param modId the mod id
     * @return the display name
     */
    public @NotNull String findModName(@NotNull String modId) {
        for (ModEntry entry : this.catalog.getEntries()) {
            ModManifest manifest = entry.getManifest();

            if (manifest != null && manifest.getId().equals(modId)) {
                return this.texts.localize(manifest.getName());
            }
        }

        return modId;
    }

    /**
     * Logs in: opens the account's session, whose changes come to the listener from then on, and opens its chat in the display language.
     *
     * @param loggedIn the account, with its use recorded
     * @param prepare  called with the opened session before its chat opens, to build the views of the session
     * @return the opened session
     */
    public @NotNull LauncherSessionView logIn(@NotNull Account loggedIn, @NotNull Consumer<@NotNull LauncherSessionView> prepare) {
        LauncherSessionView opened = this.services.getOpenSession().apply(loggedIn);

        this.account = loggedIn;
        this.session = opened;

        prepare.accept(opened);
        opened.setOnChanged(this::onSessionChanged);
        opened.openChat(this.texts.getLocale());

        return opened;
    }

    /**
     * Follows the session's new views: updates the network and firewall warnings, then tells the listener.
     */
    private void onSessionChanged() {
        LauncherSessionView opened = this.session;
        LinkConnectivity connectivity = opened == null ? LinkConnectivity.UNKNOWN : opened.getSelf().getConnectivity();
        FirewallState firewall = opened == null ? FirewallState.CHECKING : opened.getSelf().getFirewall();
        boolean noticesChanged = false;

        if (connectivity == LinkConnectivity.RESTRICTED && !this.networkWarned) {
            this.networkWarned       = true;
            this.networkWarningShown = true;
            noticesChanged           = true;
        } else if ((connectivity == LinkConnectivity.DIRECT || connectivity == LinkConnectivity.OPEN) && this.networkWarningShown) {
            this.networkWarningShown = false;
            noticesChanged           = true;
        }

        if (firewall != this.shownFirewall) {
            this.shownFirewall = firewall;
            noticesChanged     = true;
        }

        this.listener.onSessionChanged();

        if (noticesChanged) {
            this.listener.onNoticesChanged();
        }
    }

    /**
     * Logs out: closes the account's session and frees the account. A running game keeps running.
     */
    public void closeSession() {
        LauncherSessionView closed = this.session;

        this.networkWarningShown = false;
        this.shownFirewall       = FirewallState.CHECKING;
        this.session             = null;
        this.account             = null;

        if (closed != null) {
            closed.setOnChanged(null);
            closed.close();
        }
    }

    /**
     * Hides the network warning for the run.
     */
    public void closeNetworkWarning() {
        this.networkWarningShown = false;
        this.listener.onNoticesChanged();
    }

    /**
     * Hides the firewall warning for the run.
     */
    public void closeFirewallWarning() {
        this.firewallDismissed = true;
        this.listener.onNoticesChanged();
    }

    /**
     * Asks the user's approval to allow the launcher through the firewall ({@link LauncherSessionView#requestFirewallAllow()}).
     */
    public void requestFirewallAllow() {
        LauncherSessionView opened = this.session;

        if (opened != null) {
            opened.requestFirewallAllow();
        }
    }


    /**
     * Runs the checks of the launcher's start, once per run: takes why the last update failed, removes what downloads and updates left, and,
     * in the background and quietly on failure, looks for a newer version of the launcher (release builds only,
     * {@link LauncherUpdater#isAutomaticCheckAllowed}) and for newer releases of the mods installed from releases. The two looks are repeated
     * every {@link #UPDATE_CHECK_PERIOD} until {@link #stopChecks}.
     */
    public void startChecks() {
        LauncherUpdater updater = this.services.getLauncherUpdater();
        ScheduledExecutorService executor = this.services.getBackgroundExecutor();
        long tick = UPDATE_CHECK_TICK.toMillis();

        this.updateFailure = updater.takeFailure();
        updater.cleanUp();
        this.listener.onNoticesChanged();
        this.runAutomaticChecks();

        this.updateCheckTimer = executor.scheduleAtFixedRate(() -> this.uiExecutor.execute(this::runAutomaticChecks), tick, tick, TimeUnit.MILLISECONDS);
    }

    /**
     * Stops the periodic looks for updates.
     */
    public void stopChecks() {
        ScheduledFuture<?> timer = this.updateCheckTimer;

        if (timer != null) {
            timer.cancel(false);
            this.updateCheckTimer = null;
        }
    }

    /**
     * Looks for a newer launcher version and newer mod releases when the look is due ({@link #isUpdateCheckDue}) and no look for a newer
     * launcher version runs.
     */
    private void runAutomaticChecks() {
        Instant now = Instant.now();

        if (this.updateChecking || !isUpdateCheckDue(this.lastUpdateCheck, now)) {
            return;
        }

        this.lastUpdateCheck = now;

        if (LauncherUpdater.isAutomaticCheckAllowed(SemanticVersion.parseTag(this.services.getVersion()))) {
            this.checkLauncherUpdate(this.settings.getUpdateRepository(), false);
        }

        this.checkModUpdates();
    }

    /**
     * Looks for a newer launcher version in the background, as the user asked: saves the update source, shows the result and opens the Update
     * dialog of a newer version.
     *
     * @param source the update source as typed
     */
    public void checkLauncherUpdate(@NotNull String source) {
        this.checkLauncherUpdate(source, true);
    }

    /**
     * Looks for a newer launcher version in the background. A check the user asked for saves the update source, shows its result and opens
     * the Update dialog of a newer version; the automatic check fails quietly and offers a newer version ({@link #isUpdateOffered}).
     */
    private void checkLauncherUpdate(@NotNull String source, boolean asked) {
        ReleaseRepository repository = ReleaseRepository.parse(source);

        if (repository == null) {
            this.updateProblem = ReleaseProblem.INVALID_REPOSITORY;
            this.updateCurrent = false;
            this.listener.onUpdateStatusChanged();

            return;
        }

        if (asked) {
            this.settings = this.settings.withUpdateRepository(repository.toString());
            this.saveSettings();
        }

        LauncherUpdater updater = this.services.getLauncherUpdater();
        SemanticVersion runningVersion = SemanticVersion.parseTag(this.services.getVersion());

        this.updateChecking = true;
        this.listener.onUpdateStatusChanged();

        this.services.getBackgroundExecutor().execute(() -> {
            try {
                LauncherRelease found = updater.findUpdate(repository, runningVersion);

                this.uiExecutor.execute(() -> this.finishLauncherUpdateCheck(found, null, asked));
            } catch (ReleaseException exception) {
                this.uiExecutor.execute(() -> this.finishLauncherUpdateCheck(null, exception, asked));
            }
        });
    }

    private void finishLauncherUpdateCheck(@Nullable LauncherRelease found, @Nullable ReleaseException failure, boolean asked) {
        this.updateChecking = false;

        if (failure == null) {
            this.launcherUpdate = found;
            this.updateProblem  = null;
            this.updateCurrent  = found == null && asked;
        } else if (asked) {
            this.updateProblem = failure.getProblem();
            this.updateCurrent = false;
        }

        this.listener.onUpdateStatusChanged();
        this.listener.onNoticesChanged();

        if (asked && found != null) {
            this.openLauncherUpdate();
        } else {
            this.offerLauncherUpdate();
        }
    }

    /**
     * Opens the Update dialog of the newer launcher version by itself when it is offered ({@link #isUpdateOffered}).
     */
    public void offerLauncherUpdate() {
        if (isUpdateOffered(this.launcherUpdate, this.settings, this.account != null, this.running, this.offeredVersion)) {
            this.openLauncherUpdate();
        }
    }

    /**
     * Opens the Update dialog of the newer launcher version, when there is one.
     */
    public void openLauncherUpdate() {
        LauncherRelease available = this.launcherUpdate;

        if (available == null) {
            return;
        }

        this.offeredVersion = available.getVersion();
        this.listener.onLauncherUpdateOpened(available);
    }

    /**
     * Skips a launcher version: its dialog no longer opens by itself and its notice hides.
     *
     * @param skipped the skipped version
     */
    public void skipLauncherUpdate(@NotNull LauncherRelease skipped) {
        this.settings = this.settings.withSkippedVersion(skipped.getVersion());
        this.saveSettings();
        this.listener.onNoticesChanged();
    }


    /**
     * Scans the mods folder again and tells the listener.
     */
    public void refreshCatalog() {
        this.catalog = this.scanCatalog();
        this.listener.onCatalogChanged();
    }

    /**
     * Called after a mod was installed, updated or removed: lists the mods again with that mod selected while it is listed, and looks for
     * newer releases again, as the installed release may be an older one.
     *
     * @param jarName the jar name of the mod
     */
    public void onModChanged(@NotNull String jarName) {
        this.modUpdates.remove(jarName);
        this.selectedJar = jarName;
        this.refreshCatalog();
        this.checkModUpdates();
    }

    /**
     * Finds the release that a mod was installed from.
     *
     * @param entry the mod
     * @return the release source, or {@code null} when the mod was not installed from a release or the record cannot be read
     */
    public @Nullable ModSource findModSource(@NotNull ModEntry entry) {
        try {
            return this.services.getModInstaller().findSource(entry.getJarName());
        } catch (IOException exception) {
            return null;
        }
    }

    /**
     * Looks for newer releases of the mods installed from releases in the background; a repository that cannot be read, or a record that
     * cannot be read, shows none.
     */
    public void checkModUpdates() {
        ModCatalog checked = this.catalog;
        ModInstaller installer = this.services.getModInstaller();

        this.services.getBackgroundExecutor().execute(() -> {
            Map<String, ModRelease> found;

            try {
                found = installer.findUpdates(checked);
            } catch (IOException exception) {
                return;
            }

            this.uiExecutor.execute(() -> {
                this.modUpdates = new LinkedHashMap<>(found);
                this.listener.onModUpdatesChanged();
            });
        });
    }


    /**
     * Changes the UI language and saves it; the view builds its texts again ({@link #getTexts}).
     *
     * @param language the chosen language, or {@code null} to follow the operating system
     */
    public void changeLanguage(@Nullable UiLanguage language) {
        this.settings = this.settings.withLanguage(language);
        this.texts    = LauncherTexts.of(UiLanguage.select(language, Locale.getDefault()));
        this.saveSettings();
    }

    /**
     * Mutes the chat notification sound or turns it on again, and saves it.
     *
     * @param muted whether the chat notification sound is muted
     */
    public void setChatSoundMuted(boolean muted) {
        this.settings = this.settings.withChatSoundMuted(muted);
        this.saveSettings();
    }

    /**
     * Turns the high-performance GPU of games on or off and saves it; turning it off removes the graphics preference that the runs wrote.
     *
     * @param highPerformanceGpu whether games run on the high-performance GPU
     */
    public void setHighPerformanceGpu(boolean highPerformanceGpu) {
        this.settings = this.settings.withHighPerformanceGpu(highPerformanceGpu);
        this.saveSettings();

        if (!highPerformanceGpu) {
            this.services.getGraphicsPreference().removeHighPerformance(getRuntimeProgram());
        }
    }

    /**
     * Chooses the model the chat is translated with and saves it.
     *
     * @param presetId the id of the chosen preset, or {@code null} for Off
     */
    public void setTranslationPreset(@Nullable String presetId) {
        this.settings = this.settings.withTranslationPreset(presetId);
        this.saveSettings();
        this.services.getTranslation().choose(presetId);
    }

    /**
     * Chooses the device the translation model runs on and saves it.
     *
     * @param device the chosen device
     */
    public void setTranslationDevice(@NotNull TranslationDevice device) {
        this.settings = this.settings.withTranslationDevice(device);
        this.saveSettings();
        this.services.getTranslation().setDevice(device);
    }

    /**
     * Saves the window state and the mod selected last.
     *
     * @param window the window state
     */
    public void saveWindow(@NotNull WindowState window) {
        this.settings = this.settings.withWindow(window).withLastMod(this.selectedJar);
        this.saveSettings();
    }

    /**
     * Saves the node list.
     *
     * @param changed the new node list
     * @return the reason the list could not be saved, or {@code null} when it was saved
     */
    public @Nullable String saveNodes(@NotNull List<@NotNull ConfiguredNode> changed) {
        try {
            this.services.getNodesFile().write(changed);
        } catch (IOException exception) {
            return String.valueOf(exception.getMessage());
        }

        this.nodes        = List.copyOf(changed);
        this.nodesProblem = null;

        return null;
    }

    /**
     * Pings nodes in the background; each ping opens its socket only for the ping.
     *
     * @param pinged  the nodes to ping
     * @param results receives one result per node, in the order of the nodes, on the user interface thread
     */
    public void pingNodes(@NotNull List<@NotNull ConfiguredNode> pinged, @NotNull Consumer<@NotNull List<@NotNull NodePingResult>> results) {
        this.services.getBackgroundExecutor().execute(() -> {
            List<NodePingResult> answered = NodePinger.createDefault().ping(pinged);

            this.uiExecutor.execute(() -> results.accept(answered));
        });
    }


    /**
     * Tells whether a mod can start: it has a manifest, an account is logged in and no game runs.
     *
     * @param entry the mod
     * @return {@code true} if the mod can start, {@code false} otherwise
     */
    public boolean canStartRun(@NotNull ModEntry entry) {
        return entry.getManifest() != null && this.account != null && !this.running;
    }

    /**
     * Finds whether a run of a mod asks first: when the mod is not known to be its latest release ({@link ModInstaller#findReleaseState}),
     * players whose versions differ may not play together, unless the user already started this jar and version in this run of the launcher.
     *
     * @param entry the mod, with a manifest
     * @return the release state the run asks about, or {@code null} when the run starts without asking
     */
    public @Nullable ModReleaseState findUnconfirmedState(@NotNull ModEntry entry) {
        ModReleaseState state;

        try {
            state = this.services.getModInstaller().findReleaseState(entry, this.modUpdates.get(entry.getJarName()) != null);
        } catch (IOException exception) {
            state = ModReleaseState.LATEST;
        }

        return state == ModReleaseState.LATEST || this.confirmedVersions.contains(getConfirmedVersion(entry)) ? null : state;
    }

    /**
     * Records that the user starts a mod's jar and version although it is not known to be the latest release; it does not ask again in this run
     * of the launcher.
     *
     * @param entry the mod, with a manifest
     */
    public void confirmVersion(@NotNull ModEntry entry) {
        this.confirmedVersions.add(getConfirmedVersion(entry));
    }

    /**
     * Starts a run of a mod with the logged-in account: saves the mod's settings form, records the account's use, starts the runtime and
     * lists the mods again. A start that fails is recorded in the run.
     *
     * @param entry the mod
     * @param form  the mod's settings form
     * @return the started run, or {@code null} when the mod cannot start ({@link #canStartRun})
     */
    public @Nullable RuntimeRun startRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
        ModManifest manifest = entry.getManifest();
        Account chosen = this.account;

        if (manifest == null || chosen == null || this.running) {
            return null;
        }

        InstallLayout install = this.services.getInstall();
        RuntimeCommandLine commandLine = RuntimeCommandLine.create(install, manifest.getId(), entry.getJar(), chosen.getDirectory(),
                                                                   this.services.getNodeRunner().getSettings().isPortMapping(),
                                                                   this.services.getLauncherLinkAddress(),
                                                                   this.services.getTranslation().getActivePresetId(),
                                                                   this.services.getTranslation().getDevice(), this.texts.getLocale(),
                                                                   RuntimeCommandLine.getLauncherJavaHome(), RuntimeCommandLine.isWindows());
        String failure = null;
        String settingsText = "";

        try {
            form.save(new SettingValueStore(manifest.getRunSettings(), new SettingValuesFile(commandLine.getSettingsFile()),
                                            new SettingValuesFile(install.getSharedSettingsFile())));
            settingsText = Files.readString(commandLine.getSettingsFile(), StandardCharsets.UTF_8);
        } catch (IOException | SettingValuesException exception) {
            failure = this.texts.format("run.settings.failed", commandLine.getSettingsFile(), exception.getMessage());
        }

        try {
            if (failure == null) {
                this.account = this.services.getAccountStore().markUsed(chosen, System.currentTimeMillis());
            }
        } catch (IOException exception) {
            failure = this.texts.format("accounts.failed", exception.getMessage());
        }

        RuntimeRun started = new RuntimeRun(this.texts.localize(manifest.getName()), manifest.getId(), manifest.getVersion().toString(),
                                            commandLine, settingsText, Instant.now());

        this.run         = started;
        this.selectedJar = entry.getJarName();
        this.settings    = this.settings.withLastMod(this.selectedJar);
        this.saveSettings();

        if (failure == null && commandLine.getMissingProgram() != null) {
            failure = this.texts.format("run.program.missing", commandLine.getMissingProgram());
        }

        if (failure == null && this.settings.isHighPerformanceGpu()) {
            this.services.getGraphicsPreference().addHighPerformance(getRuntimeProgram());
        }

        if (failure == null) {
            try {
                started.setProcess(RuntimeProcess.start(commandLine, new RunEvents(started)));
            } catch (IOException exception) {
                failure = String.valueOf(exception.getMessage());
            }
        }

        if (failure != null) {
            started.failStart(failure, Instant.now());
        } else {
            this.running = true;
            this.listener.onRunningChanged();
        }

        this.refreshCatalog();

        return started;
    }

    /**
     * Stops the runtime of a run.
     *
     * @param stopped the run
     */
    public void stopRun(@NotNull RuntimeRun stopped) {
        RuntimeProcess process = stopped.getProcess();

        if (process != null) {
            process.stop();
        }
    }

    private void showOutput(@NotNull RuntimeRun target, @NotNull String line) {
        target.addOutput(line);
        this.listener.onRunOutput(target, line);
    }

    private void finishRun(@NotNull RuntimeRun target, int status) {
        target.finish(status, Instant.now());
        this.running = false;
        this.listener.onRunningChanged();
        this.listener.onRunFinished(target);
    }


    private @NotNull LauncherSettings readSettings() {
        try {
            return this.services.getSettingsFile().read();
        } catch (IOException exception) {
            this.settingsProblem = exception.getMessage();

            return LauncherSettings.DEFAULT;
        }
    }

    private void saveSettings() {
        try {
            this.services.getSettingsFile().write(this.settings);
            this.settingsProblem = null;
        } catch (IOException exception) {
            this.settingsProblem = exception.getMessage();
        }
    }

    private @NotNull List<@NotNull ConfiguredNode> readNodes() {
        NodeListReading reading = this.services.getNodesFile().selectExistingOr(this.services.getSeedsFile()).read();

        this.nodesProblem = reading.getProblem();

        return reading.getNodes();
    }

    private @NotNull ModCatalog scanCatalog() {
        InstallLayout install = this.services.getInstall();

        try {
            this.catalogProblem = null;

            return ModCatalog.scan(install, InstallationRecords.system());
        } catch (IOException exception) {
            this.catalogProblem = exception.getMessage();

            return ModCatalog.createEmpty(install.getModsDirectory());
        }
    }
}
