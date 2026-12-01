package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.application.Platform;
import javafx.beans.Observable;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.client.firewall.FirewallState;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountBackup;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.fogofwarlabs.sc4j.catalog.mods.ModRelease;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkConnectivity;
import org.fogofwarlabs.sc4j.launcher.app.LauncherController;
import org.fogofwarlabs.sc4j.launcher.app.LauncherServices;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.catalog.ModStatus;
import org.fogofwarlabs.sc4j.launcher.form.SettingsForm;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.install.ModReleaseState;
import org.fogofwarlabs.sc4j.launcher.install.ModSource;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeRun;
import org.fogofwarlabs.sc4j.launcher.nodes.NodePingResult;
import org.fogofwarlabs.sc4j.launcher.session.FriendCode;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSessionView;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettings;
import org.fogofwarlabs.sc4j.launcher.settings.WindowState;
import org.fogofwarlabs.sc4j.launcher.translation.LauncherTranslation;
import org.fogofwarlabs.sc4j.launcher.ui.accounts.LoginScreen;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModArt;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModReleaseDialogs;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModsScreen;
import org.fogofwarlabs.sc4j.launcher.ui.options.OptionsScreen;
import org.fogofwarlabs.sc4j.launcher.ui.options.UpdateView;
import org.fogofwarlabs.sc4j.launcher.ui.run.RunScreen;
import org.fogofwarlabs.sc4j.launcher.ui.session.*;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.manifest.ModFolder;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Shows the launcher window for a {@link LauncherController}: the login step and, once logged in, the screens in the shell, the launcher's
 * notices above every screen and the dialogs of the window; the controller holds the state and runs the actions.
 * <p>
 * The launcher starts on the login step, with the most recently used account selected; without any account it opens the New account dialog
 * there. Logging in opens the account's session ({@link LauncherSessionView}), whose chat runs from then on whichever screen is shown, and
 * the Chat screen; the account and its menu are at the right end of the app bar, and the Chat screen shows the session's channels and
 * whispers; Whisper in the menu's Friends opens the friend's conversation there. The Chat entry of the navigation shows a dot while a line or
 * a whisper is unread ({@link Conversations#hasUnread()}), and a line or whisper that arrives in a conversation the user is not looking at
 * plays the chat sound unless the launcher settings mute it ({@link ChatAlerts}). While the preset chosen in the launcher settings is
 * installed, the chat lines of other players are translated ({@link LauncherTranslation}, {@link ChatTranslations}). The network warning
 * ({@link LinkConnectivity#RESTRICTED}) shows with its Close button, and the firewall warning ({@link FirewallState#NO_RULE},
 * {@link FirewallState#BLOCKED}) with Allow, which asks the user's approval to allow the launcher, and Close. Log out, from the account menu,
 * closes the session and returns to the login step. Closing the window asks first: Minimize, the default, minimizes the window and keeps the
 * session and its chat running; Quit closes the session and the launcher; Cancel keeps the window. A running game keeps running after a log
 * out or a quit.
 * <p>
 * While the runtime runs, the window is minimized; it comes back when the runtime ends and shows the run's report. Closing the launcher does
 * not stop a running runtime.
 * <p>
 * The Update dialog ({@link LauncherUpdateDialog}) of a newer launcher version opens when the controller offers it, and the version is shown
 * in a notice above every screen, unless the player skipped it, and on the Settings screen, which also checks on demand. Mods are installed,
 * updated, reinstalled and switched to another release from the Mods screen ({@link ModReleaseDialogs}); starting a mod that is not known to
 * be its latest release asks first ({@link ModReleaseState}).
 * <p>
 * Sizes are JavaFX logical units, which grow with the display scale. The window opens at its saved bounds when they are on a screen, else
 * centred on the primary screen; its size and smallest size are cut to the free area of that screen, so that it fits at any display scale.
 * Images are decoded for the largest display scale of the screens ({@link ThemeUtils#getImageScale}). When the display changes while the
 * window is open (a monitor is plugged in or out, a screen's scale changes, or the window moves to a screen of another scale), the images are
 * decoded again for the new scale and the window is fitted to the screen it is on, without a restart ({@link #fitDisplay}).
 */
public final class LauncherWindow {
    private static final @NotNull LauncherShell.Section FIRST_SECTION = LauncherShell.Section.CHAT;
    private static final double DEFAULT_WIDTH = 1280;
    private static final double DEFAULT_HEIGHT = 800;
    private static final double MINIMUM_WIDTH = 1100;
    private static final double MINIMUM_HEIGHT = 720;
    private static final double WINDOW_ICON_SIZE = 64;
    /**
     * The height of the strip along the top of a saved window that must be on a screen for the saved bounds to be used: the title bar.
     */
    private static final double TITLE_BAR_HEIGHT = 32;
    private static final double HALF = 2;
    private static final @NotNull String BACKUP_FILE_PATTERN = "*" + AccountBackup.FILE_EXTENSION;
    private static final @NotNull String KEY_FILE_PATTERN = "*.key";
    private static final @NotNull String ALL_FILES_PATTERN = "*.*";

    /**
     * Shows the controller's changes in the window.
     */
    private final class ControllerEvents implements LauncherController.Listener {
        /**
         * Called after the session of the logged-in account published new views.
         */
        @Override
        public void onSessionChanged() {
            LauncherWindow.this.showSessionChange();
        }

        /**
         * Called when the launcher's notices changed: a settings file problem, why the last update failed, a newer launcher version, the
         * network warning or the firewall warning.
         */
        @Override
        public void onNoticesChanged() {
            LauncherWindow.this.updateNotices();
        }

        /**
         * Called after the mods folder was scanned again.
         */
        @Override
        public void onCatalogChanged() {
            LauncherWindow.this.showCatalog();
        }

        /**
         * Called when the newer releases of the installed mods changed.
         */
        @Override
        public void onModUpdatesChanged() {
            LauncherWindow.this.modsScreen.setUpdates(LauncherWindow.this.controller.getModUpdateTags());
        }

        /**
         * Called when a look for a newer launcher version started or ended.
         */
        @Override
        public void onUpdateStatusChanged() {
            LauncherWindow.this.showUpdateStatus();
        }

        /**
         * Called when the launcher opens the Update dialog of a newer launcher version.
         *
         * @param release the newer version
         */
        @Override
        public void onLauncherUpdateOpened(@NotNull LauncherRelease release) {
            LauncherWindow.this.openLauncherUpdate(release);
        }

        /**
         * Called when a game started or ended.
         */
        @Override
        public void onRunningChanged() {
            LauncherWindow.this.running.set(LauncherWindow.this.controller.isRunning());
        }

        /**
         * Called when the runtime of a run printed a line, after the run recorded it.
         *
         * @param run  the run
         * @param line the line without its line terminator
         */
        @Override
        public void onRunOutput(@NotNull RuntimeRun run, @NotNull String line) {
            RunScreen shown = LauncherWindow.this.runScreen;

            if (shown != null && LauncherWindow.this.controller.getRun() == run) {
                shown.appendOutput(line);
            }
        }

        /**
         * Called when the runtime of a run ended, after the run recorded its end.
         *
         * @param run the run
         */
        @Override
        public void onRunFinished(@NotNull RuntimeRun run) {
            LauncherWindow.this.showRunEnd(run);
        }
    }


    /**
     * Finds the screen whose free area (the visual bounds) the title bar of a saved window touches.
     *
     * @param saved   the saved window state
     * @param screens the visual bounds of the screens, in JavaFX screen coordinates
     * @return the visual bounds of the first such screen, or {@code null} when the saved window is on no screen
     */
    static @Nullable Rectangle2D findScreen(@NotNull WindowState saved, @NotNull List<@NotNull Rectangle2D> screens) {
        for (Rectangle2D screen : screens) {
            if (screen.intersects(saved.getX(), saved.getY(), saved.getWidth(), TITLE_BAR_HEIGHT)) {
                return screen;
            }
        }

        return null;
    }

    /**
     * Places the window on a screen: at the saved bounds, or at the default size centred, cut to the screen's free area and moved inside it.
     *
     * @param saved  the saved window state on this screen, or {@code null} for the default bounds
     * @param screen the free area (visual bounds) of the screen, in JavaFX screen coordinates
     * @return the window bounds
     */
    static @NotNull Rectangle2D placeWindow(@Nullable WindowState saved, @NotNull Rectangle2D screen) {
        double width = Math.min(saved == null ? DEFAULT_WIDTH : Math.max(MINIMUM_WIDTH, saved.getWidth()), screen.getWidth());
        double height = Math.min(saved == null ? DEFAULT_HEIGHT : Math.max(MINIMUM_HEIGHT, saved.getHeight()), screen.getHeight());
        double x = saved == null ? screen.getMinX() + (screen.getWidth() - width) / HALF : saved.getX();
        double y = saved == null ? screen.getMinY() + (screen.getHeight() - height) / HALF : saved.getY();

        return new Rectangle2D(Math.clamp(x, screen.getMinX(), screen.getMaxX() - width), Math.clamp(y, screen.getMinY(), screen.getMaxY() - height),
                               width, height);
    }


    private final @NotNull Stage stage;
    private final @NotNull LauncherController controller;
    private final @NotNull LauncherServices services;
    private final @NotNull Scene scene;
    private final @NotNull VBox notices;
    private final @NotNull SimpleBooleanProperty running;

    private double imageScale;

    private @Nullable Conversations conversations;
    private @Nullable ChatAlerts chatAlerts;
    private @Nullable ChatTranslations chatTranslations;

    private @NotNull LauncherTexts texts;
    private @NotNull LauncherShell shell;
    private @NotNull ModsScreen modsScreen;
    private @NotNull LoginScreen loginScreen;
    private @Nullable AccountMenu accountMenu;
    private @NotNull LauncherShell.Section section;
    private @Nullable UpdateView updateView;
    private @Nullable RunScreen runScreen;
    private @Nullable ChatScreen chatScreen;
    private @Nullable ModalDialog closeDialog;

    /**
     * Creates a {@link LauncherWindow} instance, follows the controller's changes and lays out the login step in the window's scene.
     *
     * @param stage      the primary stage
     * @param controller the launcher's state and actions
     */
    public LauncherWindow(@NotNull Stage stage, @NotNull LauncherController controller) {
        this.stage      = stage;
        this.controller = controller;
        this.services   = controller.getServices();
        this.scene      = new Scene(new StackPane(), DEFAULT_WIDTH, DEFAULT_HEIGHT);
        this.notices    = LayoutUtils.createColumn(Spacing.M);
        this.running    = new SimpleBooleanProperty(controller.isRunning());

        this.imageScale = ThemeUtils.getImageScale();

        this.conversations    = null;
        this.chatAlerts       = null;
        this.chatTranslations = null;

        this.texts       = controller.getTexts();
        this.shell       = this.createShell();
        this.modsScreen  = this.createModsScreen();
        this.loginScreen = this.createLoginScreen();
        this.accountMenu = null;
        this.section     = LauncherShell.Section.MODS;
        this.updateView  = null;
        this.runScreen   = null;
        this.chatScreen  = null;
        this.closeDialog = null;

        this.controller.setListener(new ControllerEvents());
        this.stage.setScene(this.scene);
        this.stage.setOnCloseRequest(event -> {
            event.consume();
            this.openCloseDialog();
        });
        this.installViews();
    }

    /**
     * Shows the window with the saved window state.
     */
    public void show() {
        WindowState saved = this.controller.getSettings().getWindow();
        List<Rectangle2D> screens = new ArrayList<>();

        for (Screen screen : Screen.getScreens()) {
            screens.add(screen.getVisualBounds());
        }

        Rectangle2D savedScreen = saved == null ? null : findScreen(saved, screens);
        WindowState placed = savedScreen == null ? null : saved;
        Rectangle2D area = savedScreen != null ? savedScreen : Screen.getPrimary().getVisualBounds();
        Rectangle2D bounds = placeWindow(placed, area);

        this.stage.getIcons().setAll(ThemeUtils.loadImage(ThemeUtils.SC4J_LOGO, WINDOW_ICON_SIZE, this.imageScale));
        this.stage.setMinWidth(Math.min(MINIMUM_WIDTH, area.getWidth()));
        this.stage.setMinHeight(Math.min(MINIMUM_HEIGHT, area.getHeight()));
        this.stage.setX(bounds.getMinX());
        this.stage.setY(bounds.getMinY());
        this.stage.setWidth(bounds.getWidth());
        this.stage.setHeight(bounds.getHeight());

        if (placed != null) {
            this.stage.setMaximized(placed.isMaximized());
        }

        this.stage.show();

        Screen.getScreens().addListener((Observable changed) -> this.onDisplayChanged());
        this.stage.outputScaleXProperty().addListener((property, oldScale, newScale) -> this.onDisplayChanged());
        this.stage.outputScaleYProperty().addListener((property, oldScale, newScale) -> this.onDisplayChanged());
    }

    /**
     * Fits the window to a changed display: images are decoded again when the image scale changed, and the window's smallest size and,
     * when the window does not fit, its bounds are cut to the free area of the screen it is on.
     *
     * @param imageScale the screen pixels per logical unit the images are decoded for ({@link ThemeUtils#getImageScale})
     * @param screen     the free area (visual bounds) of the screen the window is on, in JavaFX screen coordinates
     */
    void fitDisplay(double imageScale, @NotNull Rectangle2D screen) {
        this.stage.setMinWidth(Math.min(MINIMUM_WIDTH, screen.getWidth()));
        this.stage.setMinHeight(Math.min(MINIMUM_HEIGHT, screen.getHeight()));

        if (!this.stage.isMaximized() && (this.stage.getWidth() > screen.getWidth() || this.stage.getHeight() > screen.getHeight())) {
            WindowState current = new WindowState((int) this.stage.getX(), (int) this.stage.getY(),
                                                  (int) this.stage.getWidth(), (int) this.stage.getHeight(),
                                                  false);
            Rectangle2D bounds = placeWindow(current, screen);

            this.stage.setX(bounds.getMinX());
            this.stage.setY(bounds.getMinY());
            this.stage.setWidth(bounds.getWidth());
            this.stage.setHeight(bounds.getHeight());
        }

        if (imageScale != this.imageScale) {
            this.imageScale = imageScale;
            this.stage.getIcons().setAll(ThemeUtils.loadImage(ThemeUtils.SC4J_LOGO, WINDOW_ICON_SIZE, imageScale));
            this.rebuildViews();
        }
    }

    private void onDisplayChanged() {
        double centerX = this.stage.getX() + this.stage.getWidth() / HALF;
        double centerY = this.stage.getY() + this.stage.getHeight() / HALF;
        List<Screen> screens = Screen.getScreensForRectangle(centerX, centerY, 1, 1);
        Screen screen = screens.isEmpty() ? Screen.getPrimary() : screens.getFirst();

        this.fitDisplay(ThemeUtils.getImageScale(), screen.getVisualBounds());
    }

    private @NotNull List<@NotNull Account> listAccounts() {
        try {
            return this.services.getAccountStore().list();
        } catch (IOException exception) {
            return List.of();
        }
    }

    private @NotNull LauncherShell createShell() {
        return new LauncherShell(this.texts, this.services.getInstall(), this.imageScale, this::showSection, this::showAbout, this::openAccountMenu);
    }

    private @NotNull LoginScreen createLoginScreen() {
        return new LoginScreen(this.services.getAccountStore(), this.texts, new LoginScreen.Actions() {
            /**
             * Called when the user logs in to an account.
             *
             * @param account the account, with its use recorded
             */
            @Override
            public void onLogIn(@NotNull Account account) {
                LauncherWindow.this.logIn(account);
            }

            /**
             * Asks the user for the file to import.
             *
             * @return the chosen file, or {@code null} if the user cancelled
             */
            @Override
            public @Nullable Path chooseImportFile() {
                FileChooser chooser = LauncherWindow.this.createAccountFileChooser(LauncherWindow.this.texts.get("accounts.import.title"));
                String allFiles = LauncherWindow.this.texts.get("accounts.file.all");

                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(allFiles, ALL_FILES_PATTERN));

                File file = chooser.showOpenDialog(LauncherWindow.this.stage);

                return file == null ? null : file.toPath();
            }

            /**
             * Asks the user where to save a backup.
             *
             * @param fileName the suggested file name
             * @return the chosen file, or {@code null} if the user cancelled
             */
            @Override
            public @Nullable Path chooseExportFile(@NotNull String fileName) {
                FileChooser chooser = LauncherWindow.this.createAccountFileChooser(LauncherWindow.this.texts.get("accounts.export.title"));

                chooser.setInitialFileName(fileName);

                File file = chooser.showSaveDialog(LauncherWindow.this.stage);

                return file == null ? null : file.toPath();
            }
        });
    }

    private @NotNull FileChooser createAccountFileChooser(@NotNull String title) {
        FileChooser chooser = new FileChooser();

        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(this.texts.get("accounts.file.backup"),
                                                                          BACKUP_FILE_PATTERN, KEY_FILE_PATTERN));

        return chooser;
    }

    /**
     * Logs in: opens the account's session with the views of its chat, shows the account and its menu in the app bar and opens the Chat
     * screen with the mod selected last on the Mods screen.
     */
    private void logIn(@NotNull Account loggedIn) {
        LauncherTranslation translation = this.services.getTranslation();

        this.controller.logIn(loggedIn, opened -> {
            Conversations openedConversations = new Conversations(opened);
            ChatTranslations openedTranslations = new ChatTranslations(translation, translation::getActivePresetId, Platform::runLater);

            this.conversations    = openedConversations;
            this.chatAlerts       = new ChatAlerts(opened);
            this.chatTranslations = openedTranslations;
            this.accountMenu      = this.createAccountMenu(loggedIn, opened);
            this.section          = FIRST_SECTION;

            openedConversations.setOnRead(this::updateChatDot);
            openedTranslations.setOnChanged(this::updateChatScreen);
        });
        this.showSection(FIRST_SECTION);
        this.selectLastMod();
        this.controller.offerLauncherUpdate();
    }

    /**
     * Shows the session's new views in the account menu, on the Chat screen and in the dot of the Chat entry, and plays the chat sound for
     * what arrived where the user is not looking ({@link ChatAlerts}).
     */
    private void showSessionChange() {
        AccountMenu shownMenu = this.accountMenu;
        ChatScreen shownChat = this.chatScreen;
        ChatAlerts alerts = this.chatAlerts;
        boolean looking = shownChat != null && this.section == LauncherShell.Section.CHAT && this.stage.isFocused();

        if (alerts != null && alerts.decide(looking ? shownChat.getShownChannel() : null, looking ? shownChat.getShownPlayer() : null,
                                            this.controller.getSettings().isChatSoundMuted(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime()))) {
            this.services.getPlayChatSound().run();
        }

        if (shownMenu != null) {
            shownMenu.update();
        }

        if (shownChat != null) {
            shownChat.update();
        }

        this.updateChatDot();
    }

    /**
     * Shows the chat lines again on the Chat screen, when it is shown, after a translation came in or a line switched its text.
     */
    private void updateChatScreen() {
        ChatScreen shownChat = this.chatScreen;

        if (shownChat != null) {
            shownChat.update();
        }
    }

    /**
     * Shows the dot of the Chat entry while a line or a whisper is unread.
     */
    private void updateChatDot() {
        Conversations openedConversations = this.conversations;

        this.shell.setNavigationDotShown(LauncherShell.Section.CHAT, openedConversations != null && openedConversations.hasUnread());
    }

    /**
     * Logs out: closes the account's session and returns to the login step.
     */
    private void logOut() {
        this.closeSession();
        this.showLogin();
    }

    private void closeSession() {
        ChatTranslations closedTranslations = this.chatTranslations;

        this.accountMenu      = null;
        this.chatScreen       = null;
        this.conversations    = null;
        this.chatAlerts       = null;
        this.chatTranslations = null;

        if (closedTranslations != null) {
            closedTranslations.setOnChanged(null);
        }

        this.controller.closeSession();
    }

    private @NotNull AccountMenu createAccountMenu(@NotNull Account loggedIn, @NotNull LauncherSessionView opened) {
        AccountMenu.Actions actions = new AccountMenu.Actions() {
            /**
             * Called when the user logs out.
             */
            @Override
            public void onLogOut() {
                LauncherWindow.this.logOut();
            }

            /**
             * Called when the user copies text, the own friend code.
             *
             * @param text the text for the clipboard
             */
            @Override
            public void onCopy(@NotNull String text) {
                LauncherWindow.this.copy(text);
            }

            /**
             * Called when the user whispers to a friend.
             *
             * @param player     the friend's friend code
             * @param taggedName the friend's name and tag
             */
            @Override
            public void onWhisper(@NotNull FriendCode player, @NotNull String taggedName) {
                LauncherWindow.this.showWhispers(player, taggedName);
            }
        };
        AccountMenu created = new AccountMenu(this.shell, this.texts, loggedIn.getTaggedName(), opened, this.controller::findModName, actions);

        created.update();

        return created;
    }

    /**
     * Shows a player's whisper conversation on the Chat screen, which it shows first if another screen is shown.
     */
    private void showWhispers(@NotNull FriendCode player, @NotNull String taggedName) {
        if (this.section != LauncherShell.Section.CHAT || this.chatScreen == null) {
            this.showSection(LauncherShell.Section.CHAT);
        }

        ChatScreen shown = this.chatScreen;

        if (shown != null) {
            shown.showWhispers(player, taggedName);
        }
    }

    private void openAccountMenu() {
        AccountMenu shown = this.accountMenu;

        if (shown != null) {
            shown.open();
        }
    }

    private @NotNull ModsScreen createModsScreen() {
        ModCatalog catalog = this.controller.getCatalog();
        ModsScreen created = new ModsScreen(this.services.getInstall(), catalog, this.texts, this.imageScale, this.running, new ModsScreen.Actions() {
            /**
             * Called when the user selects a mod.
             *
             * @param entry the mod
             */
            @Override
            public void onSelect(@NotNull ModEntry entry) {
                LauncherWindow.this.controller.setSelectedJar(entry.getJarName());
            }

            /**
             * Called when the user opens the mods folder.
             */
            @Override
            public void onOpenModsFolder() {
                LauncherWindow.this.services.getOpenFolder().accept(catalog.getModsDirectory());
            }

            /**
             * Called when the user asks to scan the mods folder again.
             */
            @Override
            public void onRefresh() {
                LauncherWindow.this.controller.refreshCatalog();
                LauncherWindow.this.controller.checkModUpdates();
            }

            /**
             * Called when the user installs a mod.
             */
            @Override
            public void onInstall() {
                LauncherWindow.this.createModReleaseDialogs().openInstall();
            }

            /**
             * Called when the user updates the mod to its newer release.
             *
             * @param entry the mod
             */
            @Override
            public void onUpdate(@NotNull ModEntry entry) {
                ModRelease release = LauncherWindow.this.controller.getModUpdate(entry.getJarName());

                if (release != null) {
                    LauncherWindow.this.createModReleaseDialogs().openUpdate(entry, release);
                }
            }

            /**
             * Called when the user installs another release of the mod, or the installed one again.
             *
             * @param entry the mod
             */
            @Override
            public void onChangeVersion(@NotNull ModEntry entry) {
                LauncherWindow.this.changeVersion(entry);
            }

            /**
             * Called when the user removes the mod.
             *
             * @param entry the mod
             */
            @Override
            public void onRemove(@NotNull ModEntry entry) {
                LauncherWindow.this.createModReleaseDialogs().openRemove(entry);
            }

            /**
             * Called when the user presses Run with a valid form.
             *
             * @param entry the mod
             * @param form  the mod's settings form, to be saved before the start
             */
            @Override
            public void onRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
                LauncherWindow.this.confirmRun(entry, form);
            }

            /**
             * Called when the user copies text, such as the problems of a mod.
             *
             * @param text the text for the clipboard
             */
            @Override
            public void onCopy(@NotNull String text) {
                LauncherWindow.this.copy(text);
            }

            /**
             * Called when the user opens the mod's website.
             *
             * @param address the website address of the manifest
             */
            @Override
            public void onOpenWebsite(@NotNull String address) {
                LauncherWindow.this.services.getShowDocument().accept(address);
            }

            /**
             * Called when the user opens a folder of the mod's storage that its manifest declares.
             *
             * @param entry  the mod
             * @param folder the folder, an entry of the manifest's folders
             */
            @Override
            public void onOpenFolder(@NotNull ModEntry entry, @NotNull ModFolder folder) {
                ModManifest manifest = entry.getManifest();

                if (manifest != null) {
                    Path storage = LauncherWindow.this.services.getInstall().getModFiles(manifest.getId()).resolveFolder(folder.getPath());

                    LauncherWindow.this.services.getOpenFolder().accept(storage);
                }
            }
        });

        created.setUpdates(this.controller.getModUpdateTags());

        return created;
    }

    private @NotNull ModReleaseDialogs createModReleaseDialogs() {
        return new ModReleaseDialogs(this.shell, this.texts, this.services.getModInstaller(), this.services.getModIndex(), this.controller::getCatalog,
                                     this.controller::onModChanged);
    }

    /**
     * Opens Change version for a mod installed from a release, or Install mod for another mod, whose release then replaces it.
     */
    private void changeVersion(@NotNull ModEntry entry) {
        ModReleaseDialogs dialogs = this.createModReleaseDialogs();
        ModSource source = this.controller.findModSource(entry);

        if (source != null) {
            dialogs.openVersions(entry, source);
        } else {
            dialogs.openInstall();
        }
    }

    /**
     * Shows the mods scanned again: the Mods screen is built again, with the mod selected last, and the status bar counts them.
     */
    private void showCatalog() {
        this.modsScreen = this.createModsScreen();

        this.updateStatus();

        if (this.controller.getAccount() != null && this.section == LauncherShell.Section.MODS) {
            this.showSection(LauncherShell.Section.MODS);
        }

        this.selectLastMod();
    }

    private void showUpdateStatus() {
        UpdateView shown = this.updateView;
        LauncherRelease available = this.controller.getLauncherUpdate();
        ReleaseProblem problem = this.controller.getUpdateProblem();

        if (shown == null) {
            return;
        }

        if (this.controller.isUpdateChecking()) {
            shown.showChecking();
        } else if (available != null) {
            shown.showStatus(this.texts.format("update.available", available.getVersion()), Tone.ACCENT, true);
        } else if (problem != null) {
            shown.showStatus(this.texts.format("update.failed", this.texts.describeReleaseProblem(problem)), Tone.DANGER, false);
        } else if (this.controller.isUpdateCurrent()) {
            shown.showStatus(this.texts.get("update.current"), Tone.SUCCESS, false);
        } else {
            shown.showStatus(null, Tone.NEUTRAL, false);
        }
    }

    private void openLauncherUpdate(@NotNull LauncherRelease available) {
        new LauncherUpdateDialog(this.shell, this.texts, this.imageScale, this.services.getLauncherUpdater(), available, this.services.getVersion(),
                                 this.running, () -> this.controller.skipLauncherUpdate(available), this::closeForUpdate).open();
    }

    /**
     * Closes the launcher for the updater: quits ({@link #quit}) and ends the application.
     */
    private void closeForUpdate() {
        this.quit();
        Platform.exit();
    }

    /**
     * Quits the launcher: stops the automatic update looks, saves the window state, closes the session and closes the window.
     */
    private void quit() {
        this.controller.stopChecks();
        this.controller.saveWindow(new WindowState((int) this.stage.getX(), (int) this.stage.getY(),
                                                   (int) this.stage.getWidth(), (int) this.stage.getHeight(),
                                                   this.stage.isMaximized()));
        this.closeSession();
        this.stage.close();
    }

    /**
     * Opens the dialog of a close request over the window, brought back from the task bar: Minimize, the default action, minimizes the
     * window and keeps the session and its chat running; Quit quits ({@link #quit}); Cancel or Escape keeps the window. A request while the
     * dialog is shown does nothing.
     */
    private void openCloseDialog() {
        ModalDialog shown = this.closeDialog;

        if (shown != null && shown.getRoot().getScene() != null) {
            return;
        }

        ModalDialog dialog = new ModalDialog(this.texts.get("close.title"));
        Button minimize = ButtonUtils.createButton(this.texts.get("close.minimize"), ButtonRole.PRIMARY);
        Button quit = ButtonUtils.createButton(this.texts.get("close.quit"), ButtonRole.TEXT_ONLY);
        Button cancel = ButtonUtils.createButton(this.texts.get("close.cancel"), ButtonRole.SECONDARY);

        dialog.addContent(LabelUtils.createParagraph(this.texts.get("close.text")));
        dialog.setButtons(List.of(quit), cancel, minimize);
        minimize.setOnAction(event -> {
            this.shell.closeDialog(dialog);
            this.stage.setIconified(true);
        });
        quit.setOnAction(event -> {
            this.shell.closeDialog(dialog);
            this.quit();
        });
        cancel.setOnAction(event -> this.shell.closeDialog(dialog));

        this.closeDialog = dialog;
        this.stage.setIconified(false);
        this.shell.showDialog(dialog);
        minimize.requestFocus();
    }

    private void rebuildViews() {
        Account loggedIn = this.controller.getAccount();
        LauncherSessionView opened = this.controller.getSession();

        this.texts       = this.controller.getTexts();
        this.shell       = this.createShell();
        this.modsScreen  = this.createModsScreen();
        this.loginScreen = this.createLoginScreen();
        this.accountMenu = loggedIn == null || opened == null ? null : this.createAccountMenu(loggedIn, opened);

        this.installViews();
    }

    /**
     * Puts the shell into the scene and shows the current view: the login step, or the current screen with the mod selected last.
     */
    private void installViews() {
        this.scene.setRoot(this.shell.getRoot());
        ThemeUtils.apply(this.scene, this.texts.getLanguage());
        this.stage.setTitle(this.texts.get("app.title"));
        this.updateStatus();

        if (this.controller.getAccount() == null) {
            this.showLogin();
        } else {
            this.showSection(this.section);
            this.selectLastMod();
        }
    }

    private void updateStatus() {
        ModCatalog catalog = this.controller.getCatalog();
        String catalogText = this.texts.formatCount("status.mods", catalog.getEntries().size());
        int errors = catalog.countStatus(ModStatus.ERROR);

        if (errors > 0) {
            catalogText = catalogText + ", " + this.texts.formatCount("status.errors", errors);
        }

        this.shell.setStatus(catalogText, this.texts.formatCount("status.nodes", this.controller.getNodes().size()));
    }

    /**
     * Shows the login step; without any account it opens the New account dialog there.
     */
    private void showLogin() {
        this.runScreen = null;
        this.loginScreen.refresh();
        this.shell.showLogin(this.addNotices(this.loginScreen.getRoot()));

        if (this.listAccounts().isEmpty()) {
            this.loginScreen.openNewAccount();
        }
    }

    private void showSection(@NotNull LauncherShell.Section shown) {
        Node content = switch (shown) {
            case MODS -> this.modsScreen.getRoot();
            case RUN -> this.createRunScreen().getRoot();
            case CHAT -> this.createChatScreen().getRoot();
            case SETTINGS -> this.createOptionsScreen().getRoot();
        };

        this.section = shown;

        if (shown != LauncherShell.Section.RUN) {
            this.runScreen = null;
        }

        if (shown != LauncherShell.Section.CHAT) {
            this.chatScreen = null;
        }

        if (shown != LauncherShell.Section.SETTINGS) {
            this.updateView = null;
        }

        this.shell.show(shown, this.addNotices(content));
        this.updateChatDot();
    }

    /**
     * Puts the launcher's notices above a view's content ({@link #updateNotices}).
     */
    private @NotNull Node addNotices(@NotNull Node content) {
        VBox column = LayoutUtils.createColumn(Spacing.M, this.notices, content);

        VBox.setVgrow(content, Priority.ALWAYS);
        this.updateNotices();

        return column;
    }

    /**
     * Shows the launcher's notices: a settings file problem, why the last update failed and, once logged in, a newer launcher version that
     * the player did not skip with its Update button, the network warning with its Close button, the firewall warning with its Allow and
     * Close buttons and, on the Mods screen, a mods folder problem.
     */
    private void updateNotices() {
        List<Node> shown = new ArrayList<>();
        String settingsProblem = this.controller.getSettingsProblem();
        String updateFailure = this.controller.getUpdateFailure();
        LauncherRelease available = this.controller.getNotifiedUpdate();
        String catalogProblem = this.controller.getCatalogProblem();

        if (settingsProblem != null) {
            shown.add(new Notice(Tone.WARNING, this.texts.format("notice.settings", settingsProblem)));
        }

        if (updateFailure != null) {
            shown.add(new Notice(Tone.DANGER, this.texts.format("notice.update.failed", updateFailure)));
        }

        if (available != null) {
            Button update = ButtonUtils.createSmallButton(this.texts.get("update.start"), ButtonRole.PRIMARY);

            update.setOnAction(event -> this.controller.openLauncherUpdate());
            shown.add(new Notice(Tone.ACCENT, this.texts.format("update.available", available.getVersion()), update));
        }

        if (this.controller.isNetworkWarningShown()) {
            Button close = ButtonUtils.createSmallButton(this.texts.get("notice.network.close"), ButtonRole.SECONDARY);

            close.setOnAction(event -> this.controller.closeNetworkWarning());
            shown.add(new Notice(Tone.WARNING, this.texts.get("notice.network"), close));
        }

        if (this.controller.isFirewallWarningShown()) {
            Button allow = ButtonUtils.createSmallButton(this.texts.get("notice.firewall.allow"), ButtonRole.PRIMARY);
            Button close = ButtonUtils.createSmallButton(this.texts.get("notice.firewall.close"), ButtonRole.SECONDARY);

            allow.setOnAction(event -> this.controller.requestFirewallAllow());
            close.setOnAction(event -> this.controller.closeFirewallWarning());
            shown.add(new Notice(Tone.WARNING, this.texts.get("notice.firewall"), allow, close));
        }

        if (catalogProblem != null && this.controller.getAccount() != null && this.section == LauncherShell.Section.MODS) {
            shown.add(new Notice(Tone.DANGER, this.texts.format("notice.catalog", catalogProblem)));
        }

        this.notices.getChildren().setAll(shown);
        this.notices.setVisible(!shown.isEmpty());
        this.notices.setManaged(!shown.isEmpty());
    }

    private @NotNull RunScreen createRunScreen() {
        RunScreen screen = new RunScreen(this.controller.getRun(), this.texts, new RunScreen.Actions() {
            /**
             * Called when the user opens the run's log folder.
             *
             * @param shown the run
             */
            @Override
            public void onOpenLogFolder(@NotNull RuntimeRun shown) {
                LauncherWindow.this.services.getOpenFolder().accept(shown.getCommandLine().getLogDirectory());
            }

            /**
             * Called when the user copies the run's report.
             *
             * @param text the report text
             */
            @Override
            public void onCopy(@NotNull String text) {
                LauncherWindow.this.copy(text);
            }

            /**
             * Called when the user stops the running runtime.
             *
             * @param shown the run
             */
            @Override
            public void onStop(@NotNull RuntimeRun shown) {
                LauncherWindow.this.controller.stopRun(shown);
            }

            /**
             * Called when the user wants to run the mod again; the launcher shows its settings.
             *
             * @param shown the run
             */
            @Override
            public void onRunAgain(@NotNull RuntimeRun shown) {
                LauncherWindow.this.showSection(LauncherShell.Section.MODS);
            }
        });

        this.runScreen = screen;

        return screen;
    }

    /**
     * Creates the Chat screen of the logged-in account and opens its chat.
     */
    private @NotNull ChatScreen createChatScreen() {
        Account loggedIn = this.controller.getAccount();
        LauncherSessionView opened = this.controller.getSession();
        Conversations openedConversations = this.conversations;
        ChatTranslations openedTranslations = this.chatTranslations;

        if (loggedIn == null || opened == null || openedConversations == null || openedTranslations == null) {
            throw Exceptions.newIllegalStateException("The Chat screen needs a logged-in account.");
        }

        ChatScreen.Actions actions = new ChatScreen.Actions() {
            /**
             * Called when the user copies text: a player's name or the selected text of the log.
             *
             * @param text the text for the clipboard
             */
            @Override
            public void onCopy(@NotNull String text) {
                LauncherWindow.this.copy(text);
            }

            /**
             * Called when the user opens a link of the log after confirming it.
             *
             * @param address the {@code http} or {@code https} address
             */
            @Override
            public void onOpenWebsite(@NotNull String address) {
                LauncherWindow.this.services.getShowDocument().accept(address);
            }
        };
        ChatScreen screen = new ChatScreen(this.shell, this.texts, loggedIn.getTaggedName(), opened, openedConversations, openedTranslations,
                                           this.controller::findModName, actions);

        this.chatScreen = screen;
        screen.update();

        return screen;
    }

    private @NotNull OptionsScreen createOptionsScreen() {
        OptionsScreen.Actions actions = new OptionsScreen.Actions() {
            /**
             * Called when the user chooses another UI language.
             *
             * @param language the chosen language, or {@code null} to follow the operating system
             */
            @Override
            public void onLanguageChanged(@Nullable UiLanguage language) {
                LauncherWindow.this.controller.changeLanguage(language);
                LauncherWindow.this.rebuildViews();
            }

            /**
             * Called when the user mutes the chat notification sound or turns it on again.
             *
             * @param muted whether the chat notification sound is muted
             */
            @Override
            public void onChatSoundMutedChanged(boolean muted) {
                LauncherWindow.this.controller.setChatSoundMuted(muted);
            }

            /**
             * Called when the user turns the high-performance GPU of games on or off; turning it off removes the graphics preference that
             * the runs wrote.
             *
             * @param highPerformanceGpu whether games run on the high-performance GPU
             */
            @Override
            public void onHighPerformanceGpuChanged(boolean highPerformanceGpu) {
                LauncherWindow.this.controller.setHighPerformanceGpu(highPerformanceGpu);
            }

            /**
             * Called when the user changes the node list; the launcher saves it.
             *
             * @param changed the new node list
             * @return the reason the list could not be saved, or {@code null} when it was saved
             */
            @Override
            public @Nullable String onNodesChanged(@NotNull List<@NotNull ConfiguredNode> changed) {
                String problem = LauncherWindow.this.controller.saveNodes(changed);

                if (problem == null) {
                    LauncherWindow.this.updateStatus();
                }

                return problem;
            }

            /**
             * Called when the user pings the listed nodes; the launcher pings them away from the user interface thread and delivers
             * the results on it.
             *
             * @param pinged  the nodes to ping
             * @param results receives one result per node, in the order of the nodes, on the user interface thread
             */
            @Override
            public void onPingNodes(@NotNull List<@NotNull ConfiguredNode> pinged,
                                    @NotNull Consumer<@NotNull List<@NotNull NodePingResult>> results) {
                LauncherWindow.this.controller.pingNodes(pinged, results);
            }

            /**
             * Called when the user chooses the model the chat is translated with, and when the chosen model is deleted.
             *
             * @param presetId the id of the chosen preset, or {@code null} for Off
             */
            @Override
            public void onTranslationPresetChanged(@Nullable String presetId) {
                LauncherWindow.this.controller.setTranslationPreset(presetId);
            }

            /**
             * Called when the user chooses the device the translation model runs on.
             *
             * @param device the chosen device
             */
            @Override
            public void onTranslationDeviceChanged(@NotNull TranslationDevice device) {
                LauncherWindow.this.controller.setTranslationDevice(device);
            }

            /**
             * Called when the user opens a web address, such as the licence of a translation preset.
             *
             * @param address the {@code http} or {@code https} address
             */
            @Override
            public void onOpenWebsite(@NotNull String address) {
                LauncherWindow.this.services.getShowDocument().accept(address);
            }
        };
        UpdateView.Actions updateActions = new UpdateView.Actions() {
            /**
             * Called when the user checks for a newer version.
             *
             * @param source the update source as typed
             */
            @Override
            public void onCheck(@NotNull String source) {
                LauncherWindow.this.controller.checkLauncherUpdate(source);
            }

            /**
             * Called when the user updates to the newer version.
             */
            @Override
            public void onUpdate() {
                LauncherWindow.this.controller.openLauncherUpdate();
            }
        };
        LauncherSettings settings = this.controller.getSettings();
        UpdateView shownUpdate = new UpdateView(this.texts, this.services.getVersion(), settings.getUpdateRepository(), updateActions);

        this.updateView = shownUpdate;
        this.showUpdateStatus();

        return new OptionsScreen(this.shell, this.texts, settings.getLanguage(), settings.isChatSoundMuted(),
                                 settings.isHighPerformanceGpu(), this.services.getGraphicsPreference().isSupported(), shownUpdate,
                                 this.controller.getNodes(), this.controller.getNodesProblem(), this.services.getNodeRunner(),
                                 this.services.getTranslation(), actions);
    }

    private void showAbout() {
        List<ModManifest> mods = new ArrayList<>();

        for (ModEntry entry : this.controller.getCatalog().getEntries()) {
            ModManifest manifest = entry.getManifest();

            if (manifest != null) {
                mods.add(manifest);
            }
        }

        new AboutDialog(this.shell, this.texts, this.services.getVersion(), this.imageScale, mods, this.services.getShowDocument()).open();
    }

    private void selectLastMod() {
        ModCatalog catalog = this.controller.getCatalog();
        String selectedJar = this.controller.getSelectedJar();
        ModEntry entry = selectedJar == null ? null : catalog.findByJarName(selectedJar);

        if (entry == null && !catalog.getEntries().isEmpty()) {
            entry = catalog.getEntries().getFirst();
        }

        if (entry != null) {
            this.modsScreen.select(entry);
        }
    }

    /**
     * Starts a run, after a notice when the mod is not known to be its latest release ({@link LauncherController#findUnconfirmedState}):
     * players whose versions differ may not play together. The notice lets the user start anyway.
     */
    private void confirmRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
        ModManifest manifest = entry.getManifest();

        if (manifest == null || !this.controller.canStartRun(entry)) {
            return;
        }

        ModReleaseState state = this.controller.findUnconfirmedState(entry);

        if (state == null) {
            this.startRun(entry, form);

            return;
        }

        ModRelease newer = this.controller.getModUpdate(entry.getJarName());
        boolean older = state == ModReleaseState.OLDER && newer != null;
        ModalDialog dialog = new ModalDialog(this.texts.get(older ? "run.version.older.title" : "run.version.unreleased.title"));
        Button cancel = ButtonUtils.createButton(this.texts.get("mods.cancel"), ButtonRole.SECONDARY);
        Button start = ButtonUtils.createButton(this.texts.get("run.version.start"), ButtonRole.PRIMARY);
        String name = ModArt.getName(entry, this.texts);
        String text = older ? this.texts.format("run.version.older", name, manifest.getVersion(), newer.getTag())
                            : this.texts.format("run.version.unreleased", name, manifest.getVersion());

        dialog.addContent(LabelUtils.createParagraph(text, "text-body"));
        dialog.setButtons(cancel, start);
        cancel.setOnAction(event -> this.shell.closeDialog(dialog));
        start.setOnAction(event -> {
            this.controller.confirmVersion(entry);
            this.shell.closeDialog(dialog);
            this.startRun(entry, form);
        });

        this.shell.showDialog(dialog);
        cancel.requestFocus();
    }

    /**
     * Starts a run and shows the Run screen; the window is minimized while the runtime runs.
     */
    private void startRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
        if (this.controller.startRun(entry, form) == null) {
            return;
        }

        this.showSection(LauncherShell.Section.RUN);

        if (this.controller.isRunning()) {
            this.stage.setIconified(true);
        }
    }

    /**
     * Brings the window back when the runtime of a run ended and shows the run's report, unless the user logged out.
     */
    private void showRunEnd(@NotNull RuntimeRun target) {
        this.stage.setIconified(false);
        this.stage.toFront();

        if (this.controller.getAccount() == null) {
            this.loginScreen.refresh();
        } else if (this.controller.getRun() == target) {
            this.showSection(LauncherShell.Section.RUN);
        }
    }

    private void copy(@NotNull String text) {
        ClipboardContent content = new ClipboardContent();

        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }
}
