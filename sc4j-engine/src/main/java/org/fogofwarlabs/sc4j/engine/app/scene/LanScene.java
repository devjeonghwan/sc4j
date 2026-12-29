package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Shows the engine default scene of the games on a local network, built in code: the local player's name ({@link StandardClient#getMemberName()}),
 * the map of a hosted room among the mod's maps, the rooms of the network ({@link LanRoomNetwork}) with their maps and
 * members, an address to join and a status line. Join joins the typed address ({@link JoinTarget#parse}), or the selected room without one, and a
 * double press on a room joins that room; Host, turned off for a mod without maps, hosts a room of the chosen map ({@link ModGames#createRoomRules},
 * one member per room slot, the default turn rate) and publishes it. Each shows the room in a {@link RoomScene}, which returns to this scene when it
 * is left. Refresh searches the rooms again at once, or opens the room list again after its network failed, and Back returns to the main menu. The
 * list follows the network while the scene is open; the status line shows why a join or a host failed, why the room list's network failed and when a
 * search could ask no address.
 * <p>
 * The room network is the run's ({@link ModRun#createLanRooms()}). A typed host name is looked up on a worker thread, and the scene joins once the address is
 * known.
 */
public final class LanScene implements ClientScene {
    /**
     * The id of the join button.
     */
    public static final int JOIN_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the host button.
     */
    public static final int HOST_ID = JOIN_ID + 1;
    /**
     * The id of the refresh button.
     */
    public static final int REFRESH_ID = JOIN_ID + 2;
    /**
     * The id of the back button.
     */
    public static final int BACK_ID = JOIN_ID + 3;
    /**
     * The id of the room table.
     */
    public static final int ROOMS_ID = 2;
    /**
     * The id of the status line.
     */
    public static final int STATUS_ID = 3;
    /**
     * The id of the address input.
     */
    public static final int ADDRESS_ID = 4;

    private static final @NotNull String NO_PASSWORD = "";
    private static final @NotNull String NO_ADDRESS = "";
    private static final @NotNull String LOOKUP_LABEL = "lan-address";

    private static final int DIALOG_WIDTH = 520;
    private static final int DIALOG_MARGIN = 16;
    private static final int ROOM_ROWS = 6;
    private static final float @NotNull [] ROOM_COLUMNS = {0.45f, 0.35f, 0.2f};
    private static final int ADDRESS_LENGTH = 64;

    private static final int OPEN_COLOR = 0xFFFFFFFF;
    private static final int CLOSED_COLOR = 0x909090FF;

    /**
     * Returns the text of an exception for the status line: its message, or its class without one.
     */
    static @NotNull String describe(@NotNull Exception exception) {
        String message = exception.getMessage();

        return message != null ? message : exception.getClass().getSimpleName();
    }


    private final @NotNull StandardClient standard;

    private final @NotNull NetworkGameSettings settings;
    private final @NotNull RoomSessionFactory rooms;

    private final @NotNull ComboBox mapList;
    private final @NotNull TableBox roomTable;
    private final @NotNull TextInput addressInput;
    private final @NotNull Label status;
    private final @NotNull UiLayer layer;

    private final @Nullable NetworkAddress hostAddress;
    private @Nullable LanRoomNetwork roomNetwork;
    private @NotNull List<@NotNull FoundRoom<NetworkAddress>> shownRooms;
    private @Nullable CompletableFuture<@NotNull JoinTarget> lookup;

    /**
     * Creates a {@link LanScene} instance over the run's rooms of the local network.
     *
     * @param standard the shared services of the default scenes
     */
    public LanScene(@NotNull StandardClient standard) {
        this(standard, null);
    }

    /**
     * Creates a {@link LanScene} instance whose hosted rooms bind an address of their own, for example another port than the engine's.
     *
     * @param standard    the shared services of the default scenes
     * @param hostAddress the address, or {@code null} for the run's rooms of the local network
     */
    @OpenToMods("Sends only marked packets of the LAN rooms.")
    public LanScene(@NotNull StandardClient standard, @Nullable NetworkAddress hostAddress) {
        AppTexts texts = standard.getTexts();
        MenuLayerBuilder builder = new MenuLayerBuilder("lan", standard.getLook().getTheme(), false, texts.get(AppText.LAN_TITLE), DIALOG_WIDTH);
        List<String> roomHeaders = List.of(texts.get(AppText.LAN_ROOM), texts.get(AppText.FILES_MAP), texts.get(AppText.FILES_PLAYERS));

        this.standard = standard;

        this.settings = new NetworkGameSettings(standard.getClient().getRun().getGameDefinition().getTickRate());
        this.rooms    = standard.createRoomSessionFactory(this.settings);

        builder.addValue(texts.get(AppText.LAN_NAME), standard.getMemberName());

        this.mapList      = builder.addList(texts.get(AppText.SETUP_MAP));
        this.roomTable    = builder.addTable(ROOM_ROWS, ROOM_COLUMNS, roomHeaders, false);
        this.addressInput = builder.addInput(texts.get(AppText.LAN_ADDRESS), ADDRESS_LENGTH);
        this.status       = builder.addText("");

        builder.addButton(texts.get(AppText.LAN_JOIN));
        builder.addButton(texts.get(AppText.LAN_HOST));
        builder.addButton(texts.get(AppText.LAN_REFRESH));
        builder.addButton(texts.get(AppText.BACK));

        this.layer = builder.build();

        this.hostAddress = hostAddress;
        this.roomNetwork = null;
        this.shownRooms  = List.of();
        this.lookup      = null;

        this.roomTable.setId(ROOMS_ID);
        this.addressInput.setId(ADDRESS_ID);
        this.status.setId(STATUS_ID);
        this.layer.setMargin(DIALOG_MARGIN);
        this.fillMaps();

        LayerController controller = this.layer.getController();

        controller.bind(this.roomTable).onActivated(table -> this.joinChosenRoom(NO_ADDRESS));
        controller.bind(JOIN_ID).onActivated(button -> this.joinChosenRoom(this.addressInput.getText().strip()));
        controller.bind(HOST_ID).onActivated(button -> this.hostChosenMap());
        controller.bind(REFRESH_ID).onActivated(button -> this.refresh());
        controller.bind(BACK_ID).onActivated(button -> this.standard.showMenu());
    }

    /**
     * @return the dialog of the scene
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }

    /**
     * @return the rooms the table shows, in its order: the rooms of the last complete search, the joinable ones first
     */
    public @NotNull List<@NotNull FoundRoom<NetworkAddress>> getShownRooms() {
        return this.shownRooms;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Opens the run's rooms of the local network unless they are open; a network that cannot be opened shows in the status line.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        if (this.roomNetwork == null) {
            this.roomNetwork = this.createRoomNetwork();
        }
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Carries out the searches and shows the rooms of a complete search, and in the status line why the network failed or that a search could ask no address.
     * Joins the room of a typed host name once its address is known.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        LanRoomNetwork current = this.roomNetwork;

        if (current == null) {
            return;
        }

        AppTexts texts = this.standard.getTexts();
        boolean completed = current.update();

        this.showRooms(current.getRooms());

        if (current.getState() == RoomNetworkState.FAILED) {
            this.status.setText(texts.format(AppText.LAN_NO_ROOM_LIST, current.describeFailure(texts.getLocale())));
        } else if (completed) {
            this.showSearchResult(current.isSearchFailed());
        }

        this.joinLookedUp();
    }

    /**
     * Hosts a room of the mod's games on a map and publishes it on the local network: the room rules of the mod's
     * games ({@link ModGames#createRoomRules}, whose room publishes its turn rate), one member per room slot
     * ({@link ModRoomRules#createRoom(MapReference, SessionRules)}), the default turn rate, and the local player's name as the host's and the
     * room's name.
     *
     * @param map the room's map, one of the mod's
     * @return the created {@link RoomScene} instance of the room, which returns to this scene when it is left
     * @throws IOException              if the host address cannot be bound or the map cannot be read
     * @throws IllegalArgumentException if the mod has no such map or its setup of the map has no playing slot
     * @throws IllegalStateException    if the room cannot be published
     */
    public @NotNull RoomScene host(@NotNull MapReference map) throws IOException {
        ModRoomRules rules = this.standard.getGames().createRoomRules(this.settings);
        String name = this.standard.getMemberName();
        RoomState room = rules.createRoom(map, this.settings.createTurnBasedRules(this.settings.getDefaultTurnRate()));
        LanRoomNetwork current = this.roomNetwork;

        try (LanRoomNetwork own = current == null ? this.createRoomNetwork() : null) {
            return new RoomScene(this.standard, this.rooms.host(own != null ? own : current, rules, room, name, NO_PASSWORD, name), this);
        }
    }

    /**
     * Joins the room at an address.
     *
     * @param address the address of the room's host
     * @return the created {@link RoomScene} instance of the room, which returns to this scene when it is left
     * @throws IOException           if the network cannot be bound
     * @throws IllegalStateException if the network cannot reach the host
     */
    public @NotNull RoomScene join(@NotNull NetworkAddress address) throws IOException {
        RoomJoin<NetworkAddress> join = RoomJoin.direct(address, NO_PASSWORD);
        LanRoomNetwork current = this.roomNetwork;

        // A launch joins its room before the scene opened.
        try (LanRoomNetwork own = current == null ? this.createRoomNetwork() : null) {
            return new RoomScene(this.standard, this.rooms.join(own != null ? own : current, join, this.standard.getMemberName()), this);
        }
    }

    private @NotNull LanRoomNetwork createRoomNetwork() {
        ModRun run = this.standard.getClient().getRun();

        return this.hostAddress == null ? run.createLanRooms() : new LanRoomNetwork(run.getIdentity(), this.hostAddress);
    }

    private void fillMaps() {
        List<String> names = new ArrayList<>();

        for (MapReference map : this.standard.getGames().getMaps()) {
            names.add(map.getName());
        }

        this.mapList.setEntries(names);
        this.mapList.setSelection(names.isEmpty() ? ComboBox.NO_SELECTION : 0);
        this.layer.getController().get(HOST_ID, Widget.class).setEnabled(!names.isEmpty());
    }

    private void showRooms(@NotNull List<@NotNull FoundRoom<NetworkAddress>> found) {
        List<TableRow> rows = new ArrayList<>(found.size());

        for (FoundRoom<NetworkAddress> room : found) {
            RoomDescription description = room.getDescription();
            String members = description.getMemberCount() + "/" + description.getCapacity();
            int color = room.isJoinable() && description.isOpen() ? OPEN_COLOR : CLOSED_COLOR;

            rows.add(new TableRow(List.of(description.getRoomName(), description.getMapName(), members), color, null));
        }

        this.shownRooms = found;

        if (!rows.equals(this.roomTable.getRows())) {
            this.roomTable.setRows(rows);
        }
    }

    /**
     * Shows in the status line that the search could ask no address, until a search could.
     */
    private void showSearchResult(boolean failed) {
        String searchFailed = this.standard.getTexts().get(AppText.LAN_SEARCH_FAILED);

        if (failed) {
            this.status.setText(searchFailed);
        } else if (this.status.getText().equals(searchFailed)) {
            this.status.setText("");
        }
    }

    /**
     * Joins a typed address, whose host name is looked up first, or the selected room if it is empty.
     */
    private void joinChosenRoom(@NotNull String typed) {
        int selection = this.roomTable.getSelection();

        try {
            if (!typed.isEmpty()) {
                JoinTarget target = JoinTarget.parse(typed);
                NetworkAddress address = target.findAddress();

                if (address != null) {
                    this.standard.getClient().getScenes().replace(this.join(address));

                    return;
                }

                this.lookup = this.standard.getClient().getRun().getContext().getWork().getBlocking().submit(LOOKUP_LABEL, target::lookUp);
            } else if (selection >= 0 && selection < this.shownRooms.size()) {
                FoundRoom<NetworkAddress> room = this.shownRooms.get(selection);
                RoomSession<NetworkAddress> session = this.rooms.join(Objects.requireNonNull(this.roomNetwork), room, NO_PASSWORD, this.standard.getMemberName());

                this.standard.getClient().getScenes().replace(new RoomScene(this.standard, session, this));
            } else {
                this.status.setText(this.standard.getTexts().get(AppText.LAN_NO_ROOM));
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            this.status.setText(this.standard.getTexts().format(AppText.LAN_JOIN_FAILED, describe(exception)));
        }
    }

    /**
     * Joins the room of the typed address once its lookup is done.
     */
    private void joinLookedUp() {
        CompletableFuture<JoinTarget> current = this.lookup;

        if (current == null || !current.isDone()) {
            return;
        }

        this.lookup = null;

        try {
            NetworkAddress address = current.join().findAddress();

            if (address == null) {
                throw Exceptions.newIllegalArgumentException("{0} is no address.", this.addressInput.getText());
            }

            this.standard.getClient().getScenes().replace(this.join(address));
        } catch (CompletionException exception) {
            this.status.setText(this.standard.getTexts().format(AppText.LAN_JOIN_FAILED, exception.getCause().getMessage()));
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            this.status.setText(this.standard.getTexts().format(AppText.LAN_JOIN_FAILED, describe(exception)));
        }
    }

    private void hostChosenMap() {
        List<MapReference> maps = this.standard.getGames().getMaps();
        int selection = this.mapList.getSelection();

        if (selection < 0 || selection >= maps.size()) {
            return;
        }

        try {
            this.standard.getClient().getScenes().replace(this.host(maps.get(selection)));
        } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            this.status.setText(this.standard.getTexts().format(AppText.LAN_HOST_FAILED, describe(exception)));
        }
    }

    private void refresh() {
        LanRoomNetwork current = this.roomNetwork;

        if (current != null) {
            this.status.setText("");
            current.refresh();
        }
    }

    /**
     * Returns the logical width the scene needs to show whole: the dialog's width with a margin on each side.
     *
     * @return the logical width the scene needs
     */
    @Override
    public int getMinimumWidth() {
        return this.layer.getMinimumWidth();
    }

    /**
     * Returns the logical height the scene needs to show whole: the dialog's height with a margin on each side.
     *
     * @return the logical height the scene needs
     */
    @Override
    public int getMinimumHeight() {
        return this.layer.getMinimumHeight();
    }

    /**
     * Draws the scene: the dialog, centered.
     *
     * @param surface the surface
     */
    @Override
    public void draw(@NotNull Canvas surface) {
        this.layer.place(surface.getWidth(), surface.getHeight());
        this.layer.draw(surface);
    }

    /**
     * Handles an input event the scene's stack hands to it: the dialog takes it.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return this.layer.handleInput(event);
    }

    /**
     * Returns whether an edit control of the scene has the focus.
     *
     * @return {@code true} if the address input has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Closes the room network; an open room goes on. Opening the scene again opens a new one.
     */
    @Override
    public void close() {
        LanRoomNetwork current = this.roomNetwork;

        this.roomNetwork = null;
        this.lookup      = null;

        if (current != null) {
            current.close();
        }
    }
}
