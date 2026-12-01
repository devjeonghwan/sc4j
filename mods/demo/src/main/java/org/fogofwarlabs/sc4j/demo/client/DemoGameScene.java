package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.net.DemoLobby;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.engine.client.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.client.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.command.RallyAction;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderButton;
import org.fogofwarlabs.sc4j.engine.client.hud.StandardCommandCardSource;
import org.fogofwarlabs.sc4j.engine.client.hud.WaitingDialog;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Plays a demo game: the person against the computer in a local session, or the started network game of a room ({@link DemoLobby}) of the
 * people at two machines,
 * shown on the {@link DemoGameScreen} with the engine command card of the selection ({@link StandardCommandCardSource}: move, stop, attack
 * (attack-move on the ground or the minimap), patrol, hold position, gather, what the requirements let the selected worker build or building train,
 * rally for a producer, and cancel) with the queue panel, whose slots cancel on a press, and the demo's right press ({@link DemoSmartAction}). The
 * game runs its ticks through the engine {@link SimulationPacer} at the tick rate of its definition times the game speed, a local game starting at
 * the speed of the options ({@link DemoOptions#getGameSpeed}); a network game runs a tick only once the other machine's turn for it arrived, and
 * while it waits for an overdue
 * machine the screen's waiting dialog names the room's members ({@link WaitingDialog}). The person's notifications play and show after each game
 * tick through the session's effect journal ({@link DemoNotifications}). The replay is recorded through the engine replay format and stored in
 * the replay folder of the mod storage when the game ends or is left, for a network game on every machine with the same contents; then the
 * outcome screen shows.
 * <p>
 * Escape that cancels nothing, or F10, opens the game menu ({@value #MENU_DIALOG}) over the game, which pauses a local game while it is
 * open: Resume closes it, Options opens the options over it ({@link OptionsPopup}; a changed scroll speed applies to the game at once),
 * Leave game stores the replay and returns to the main menu.
 * <p>
 * Slash commands, besides the camera commands: {@code /speed} (game speed) and {@code /pause}, {@code /resume} in a local game, and
 * {@code /leave} (store the replay and return to the main menu); {@code /help} lists them all.
 */
public final class DemoGameScene implements ClientScene {
    /**
     * The ticks between two state hash checkpoints of the recorded replay.
     */
    public static final int CHECKPOINT_INTERVAL = 100;
    /**
     * The game speeds {@code /speed} takes.
     */
    public static final @NotNull List<@NotNull Integer> SPEEDS = List.of(1, 2, 4, 8);
    /**
     * The pack id of the game menu's dialog.
     */
    public static final @NotNull String MENU_DIALOG = "game-menu";
    /**
     * The id of the game menu's resume button, which Escape activates.
     */
    public static final int RESUME_ID = 10;
    /**
     * The id of the game menu's leave button.
     */
    public static final int LEAVE_ID = 11;
    /**
     * The id of the game menu's options button.
     */
    public static final int OPTIONS_ID = 12;

    private static final @NotNull Logger LOGGER = Logger.of(DemoGameScene.class);
    private static final int CARD_CELLS = 9;
    /**
     * The demo's key bindings of the train and build buttons by unit type content name.
     */
    private static final @NotNull Map<@NotNull String, @NotNull Key> UNIT_HOTKEYS = Map.ofEntries(
            Map.entry("tiller", Key.T), Map.entry("hearthstead", Key.E), Map.entry("larder", Key.L), Map.entry("muster-yard", Key.U),
            Map.entry("pikeward", Key.P), Map.entry("longeye", Key.L), Map.entry("grubber", Key.G), Map.entry("ember-lodge", Key.E),
            Map.entry("smokehouse", Key.O), Map.entry("brawl-pit", Key.B), Map.entry("cleaver", Key.C), Map.entry("stonehurler", Key.S)
    );
    private static final @NotNull String REPLAY_PREFIX = "game-";

    /**
     * Finds the name of the room member a participant is; a participant without member is named by its number.
     */
    private static @NotNull String findMemberName(@NotNull List<@NotNull RoomMember> members, @NotNull LockstepPeer peer) {
        for (RoomMember member : members) {
            if (member.getPeer().getNumber() == peer.getNumber()) {
                return member.getName();
            }
        }

        return peer.toString();
    }


    /**
     * Builds the command card hotkeys of the demo's key bindings: the key of each unit type's train or build button by its content name, and
     * the rally key.
     *
     * @param content the demo content
     * @return the created {@link CommandHotkeys} instance
     */
    private static @NotNull CommandHotkeys createHotkeys(@NotNull DemoContent content) {
        CommandHotkeys hotkeys = new CommandHotkeys();

        for (UnitType type : content.getUnitTypes()) {
            hotkeys.setKey(type, UNIT_HOTKEYS.get(type.getId().getName()));
        }

        hotkeys.setRallyKey(Key.R);

        return hotkeys;
    }

    /**
     * Gives the started game of a room.
     *
     * @param room the room
     * @return the started game
     * @throws IllegalStateException if the room's game has not started
     */
    private static @NotNull NetworkGameStart<?> requireStart(@NotNull DemoLobby<?> room) {
        NetworkGameStart<?> start = room.getNetworkGame().getStart();

        if (start == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started.");
        }

        return start;
    }

    /**
     * Answers the other machines of a network game between ticks.
     *
     * @param network the network game
     * @throws java.io.UncheckedIOException if the network fails
     */
    private static void pollNetwork(@NotNull NetworkGame<?> network) {
        try {
            network.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }


    private final @NotNull DemoClient demo;
    private final @NotNull MainMenuScene menu;
    private final @NotNull GameSetup setup;
    private final @Nullable DemoLobby<?> room;
    private final @Nullable NetworkGame<?> network;
    private final @NotNull SimulationPacer pacer;

    private @Nullable Game game;
    private @Nullable GameSession session;
    private @Nullable ReplayRecorder recorder;
    private @Nullable DemoGameScreen screen;
    private @Nullable DemoNotifications notifications;

    private long lastTime;
    private boolean ended;

    /**
     * Creates a {@link DemoGameScene} instance; the game starts when the scene opens.
     *
     * @param demo  the demo's shared services
     * @param menu  the main menu the game returns to
     * @param setup the game's setup, the person in the first slot
     */
    public DemoGameScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull GameSetup setup) {
        this(demo, menu, setup, null);
    }

    /**
     * Creates a {@link DemoGameScene} instance of a room's started network game; the game's first tick runs when the scene opens. The scene
     * closes the room.
     *
     * @param demo the demo's shared services
     * @param menu the main menu the game returns to
     * @param room the room of this machine, whose network game started
     * @throws IllegalStateException if the room's game has not started
     */
    public DemoGameScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull DemoLobby<?> room) {
        this(demo, menu, requireStart(room).getSetup(), room);
    }

    private DemoGameScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull GameSetup setup, @Nullable DemoLobby<?> room) {
        this.demo    = demo;
        this.menu    = menu;
        this.setup   = setup;
        this.room    = room;
        this.network = room == null ? null : room.getNetworkGame();
        this.pacer   = new SimulationPacer(demo.getGames().getDefinition().getTickRate());

        this.game          = null;
        this.session       = null;
        this.recorder      = null;
        this.screen        = null;
        this.notifications = null;

        this.lastTime = -1;
        this.ended    = false;
    }

    /**
     * @return the demo's shared services
     */
    public @NotNull DemoClient getDemo() {
        return this.demo;
    }

    /**
     * @return the game, or {@code null} before the scene opens
     */
    public @Nullable Game getGame() {
        return this.game;
    }

    /**
     * @return the screen of the game, or {@code null} before the scene opens
     */
    public @Nullable DemoGameScreen getScreen() {
        return this.screen;
    }

    /**
     * @return the network game, or {@code null} for a local game
     */
    public @Nullable NetworkGame<?> getNetwork() {
        return this.network;
    }

    /**
     * @return the game speed: ticks per nominal tick duration of the game
     */
    public int getSpeed() {
        return this.pacer.getSpeed();
    }

    /**
     * Opens the scene: loads what it shows. Called once, before the first {@link #update}.
     * <p>
     * Creates the game and its local session with the replay recorder (a network game brings its own), and the screen with its command card
     * and commands, and plays the game music.
     *
     * @param context the client's shared services
     * @throws IOException if the map's tileset cannot be read
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        DemoOrders orders = this.demo.getContent().getOrders();
        DemoLobby<?> networkRoom = this.room;
        NetworkGame<?> networkGame = this.network;
        MapModel map = this.demo.getMaps().require(this.setup);
        Game created;
        Player person;
        GameSession session;
        ReplayRecorder startedRecorder;

        if (networkRoom != null && networkGame != null) {
            Game startedGame = networkGame.getGame();
            GameSession startedSession = networkGame.getSession();
            ReplayRecorder roomRecorder = networkRoom.getRecorder();

            if (startedGame == null || startedSession == null || roomRecorder == null) {
                throw Exceptions.newIllegalStateException("The room's game has not started.");
            }

            created         = startedGame;
            person          = networkGame.getLocalPlayer();
            session         = startedSession;
            startedRecorder = roomRecorder;
        } else {
            created         = this.demo.getGames().createGame(this.setup);
            person          = created.getPlayer(DemoGames.FIRST_SLOT);
            session         = SessionFactory.createLocal(created, person);
            startedRecorder = this.demo.getReplayFormat().createRecorder(created, CHECKPOINT_INTERVAL);

            session.getSimulation().setRecorder(startedRecorder);
        }

        DemoGameScreen startedScreen = new DemoGameScreen(this.demo, session, map, person);
        List<OrderButton> buttons = List.of(new OrderButton(orders.getMove(), null, "Move", Key.M, true, null, UnitTag.STRUCTURE),
                                            new OrderButton(orders.getStop(), null, "Stop", Key.S, false, null, UnitTag.STRUCTURE),
                                            new OrderButton(orders.getAttack(), orders.getAttackMove(), "Attack", Key.A, true, null, UnitTag.STRUCTURE),
                                            new OrderButton(orders.getPatrol(), null, "Patrol", Key.P, true, null, UnitTag.STRUCTURE),
                                            new OrderButton(orders.getHoldPosition(), null, "Hold", Key.H, false, null, UnitTag.STRUCTURE),
                                            new OrderButton(orders.getGather(), null, "Gather", Key.G, true, UnitTag.WORKER, null));

        StandardCommandCardSource commandCard = new StandardCommandCardSource.Builder(created, orders.getOrderCommand(), orders.getCancelCommand(),
                                                                                      DemoClient::getName)
                .setProduction(orders.getTrainCommand(), orders.getConstructCommand())
                .setRallying(orders.getRallyCommand())
                .setOrderButtons(buttons)
                .setHotkeys(createHotkeys(this.demo.getContent()))
                .setLocale(this.demo.getLocale())
                .build();
        RallyAction rally = commandCard.getRallyAction();

        if (rally == null) {
            throw Exceptions.newIllegalStateException("The demo's command card has no rally action.");
        }

        startedScreen.getScreen().setCommandCardSource(commandCard, new DemoSmartAction(created, orders, rally));
        startedScreen.getQueuePanel().setCancelAction(commandCard.getCancelAction());

        WaitingDialog waitingDialog = startedScreen.getScreen().getWaitingDialog();

        if (networkRoom != null && waitingDialog != null) {
            List<RoomMember> members = requireStart(networkRoom).getRoom().getMembers();

            waitingDialog.setPeerNames(peer -> findMemberName(members, peer));
        }

        this.registerCommands(startedScreen);
        startedScreen.addMessage(this.demo.describe(this.setup) + ".");

        this.game          = created;
        this.session       = session;
        this.recorder      = startedRecorder;
        this.screen        = startedScreen;
        this.notifications = person == null ? null : new DemoNotifications(this.demo, startedScreen, person, startedScreen.getView(),
                                                                           session.getSimulation().getEffects());

        if (this.notifications != null) {
            session.getSimulation().addTickListener(this.notifications);
        }

        if (networkGame == null) {
            this.pacer.setSpeed(this.demo.getOptions().getGameSpeed());
        }

        this.demo.playMusic(DemoClient.GAME_MUSIC);
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Runs the ticks the time since the last update allows at the game speed through the pacer (a network game only those whose turns
     * arrived), notifies the person, and stores the replay and shows the outcome once the game is decided.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        Game current = this.requireGame();
        DemoGameScreen shown = this.requireScreen();
        long elapsed = this.lastTime < 0 ? 0 : Math.max(0, time - this.lastTime);

        this.lastTime = time;

        if (this.ended) {
            NetworkGame<?> networkGame = this.network;

            // A network game keeps answering the other machine until this machine's departure is complete.
            if (networkGame != null && !networkGame.isDepartureComplete()) {
                pollNetwork(networkGame);
            }

            return;
        }

        GameSession playing = this.requireSession();

        this.pacer.update(elapsed, () -> !current.getOutcome().isGameOver() && this.runTick(playing));
        shown.update(elapsed);

        NetworkGame<?> networkGame = this.network;

        // A tick-stamped game ends only once the ticks that decided it are confirmed.
        if (current.getOutcome().isGameOver() && (networkGame == null || networkGame.update()) && current.getOutcome().isGameOver()) {
            Player person = this.requireSession().getLocalPlayer();

            this.end(person != null ? person : current.getPlayer(DemoGames.FIRST_SLOT));
        }
    }

    /**
     * Draws the scene: the game screen with the game time, the game speed above normal and the pause in its status line.
     *
     * @param surface the surface
     * @throws IOException if a resource the scene draws cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        Game current = this.requireGame();
        String time = GameTimeUtils.format(current.getClock().getGameTime(), current.getDefinition().getTickRate());
        int speed = this.pacer.getSpeed();
        String status = time + (speed > SimulationPacer.NORMAL_SPEED ? "  x" + speed : "") + (this.pacer.isPaused() ? "  Paused" : "");

        this.requireScreen().draw(surface, status);
    }

    /**
     * Handles an input event the scene's stack hands to it: the screen takes it.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        if (this.requireScreen().handleInput(event)) {
            return true;
        }

        if (event.getType() != InputEvent.Type.KEY_PRESSED || event.getKey() != Key.ESCAPE && event.getKey() != Key.F10 || this.ended) {
            return false;
        }

        this.openMenu();

        return true;
    }

    /**
     * Opens the game menu over the game; a local game pauses while it is open, unless it was paused already.
     */
    private void openMenu() {
        boolean pausing = this.network == null && !this.pacer.isPaused();
        DemoPopup menu;

        try {
            menu = DemoPopup.open(this.demo, MENU_DIALOG);
        } catch (IOException exception) {
            LOGGER.warning("GAME MENU: {0}", exception.getMessage());

            return;
        }

        menu.getController().bind(OPTIONS_ID).onActivated(button -> this.openOptions());
        menu.getController().bind(RESUME_ID).onActivated(button -> this.closeMenu(menu, pausing));
        menu.getController().bind(LEAVE_ID).onActivated(button -> {
            this.closeMenu(menu, pausing);
            this.leave();
        });

        if (pausing) {
            this.pacer.setPaused(true);
        }
    }

    /**
     * Closes the game menu; a local game the menu paused runs again.
     */
    private void closeMenu(@NotNull DemoPopup menu, boolean pausing) {
        menu.close();

        if (pausing) {
            this.pacer.setPaused(false);
        }
    }

    /**
     * Opens the options over the game menu; a changed scroll speed applies to the game's camera at once.
     */
    private void openOptions() {
        try {
            OptionsPopup.open(this.demo, () -> this.demo.getOptions().applyTo(this.requireScreen().getScreen().getCameraDriver().getScrollRate()));
        } catch (IOException exception) {
            LOGGER.warning("OPTIONS: {0}", exception.getMessage());
        }
    }

    private boolean runTick(@NotNull GameSession playing) {
        NetworkGame<?> networkGame = this.network;

        return networkGame != null ? networkGame.runTick() : playing.runTick();
    }

    private void registerCommands(@NotNull DemoGameScreen target) {
        target.getCommands().register(ConsoleCommand.of("/leave", "", "store the replay and return to the main menu")
                                                    .whenEmpty("leave the game", arguments -> this.leave())
                                                    .availability("in a game."));

        if (this.network != null) {
            return;
        }

        target.getCommands().register(ConsoleCommand.of("/speed", "[1|2|4|8]", "show or set the game speed")
                                                    .describe("Sets how many ticks run in the time of one at normal speed.")
                                                    .whenEmpty("show the game speed", arguments -> "Speed x" + this.pacer.getSpeed() + ".")
                                                    .otherwise("<speed>", "set the game speed", this::answerSpeed)
                                                    .availability("in a local game.")
                                                    .example("/speed 4"));
        target.getCommands().register(ConsoleCommand.of("/pause", "", "pause the game")
                                                    .whenEmpty("pause the game", arguments -> this.answerPause(true))
                                                    .availability("in a local game."));
        target.getCommands().register(ConsoleCommand.of("/resume", "", "resume the paused game")
                                                    .whenEmpty("resume the game", arguments -> this.answerPause(false))
                                                    .availability("in a local game."));
    }

    private @NotNull String answerSpeed(@NotNull String @NotNull [] arguments) {
        int chosen;

        try {
            chosen = arguments.length == 1 ? Integer.parseInt(arguments[0]) : 0;
        } catch (NumberFormatException exception) {
            chosen = 0;
        }

        if (!SPEEDS.contains(chosen)) {
            return "Use /speed with one of " + SPEEDS + ".";
        }

        this.pacer.setSpeed(chosen);

        return "Speed x" + chosen + ".";
    }

    private @NotNull String answerPause(boolean paused) {
        this.pacer.setPaused(paused);

        return paused ? "Paused." : "Resumed.";
    }

    private @NotNull String leave() {
        this.storeReplay();
        this.ended = true;
        this.menu.show();

        return "Left the game.";
    }

    private void end(@NotNull Player person) {
        Game current = this.requireGame();
        PlayerOutcome outcome = current.getOutcome().getOutcome(person);
        Faction faction = this.requireScreen().getView().getPlayerView(person).getFaction();
        String replay = this.storeReplay();

        this.ended = true;
        this.demo.getClient().getScenes().replace(new OutcomeScene(this.demo, this.menu, outcome, faction, this.demo.describe(this.setup),
                                                                   current.getClock().getGameTime(), replay));
    }

    /**
     * Stores the replay recorded so far in the replay folder of the mod storage.
     *
     * @return the replay's file name, or an empty text if it cannot be stored
     */
    private @NotNull String storeReplay() {
        ReplayRecorder current = this.recorder;

        if (current == null || this.ended) {
            return "";
        }

        String name = REPLAY_PREFIX + this.setup.getSeed() + "." + EngineReplayFormat.FILE_EXTENSION;
        Path file = this.demo.getClient().getRun().getContext().getFiles().getReplaysDirectory().resolve(name);

        try {
            Files.createDirectories(file.getParent());
            Files.write(file, this.demo.getReplayFormat().write(current.createReplay()));
        } catch (IOException exception) {
            LOGGER.warning("REPLAY NOT STORED: {0} ({1})", file, exception.getMessage());

            return "";
        }

        return name;
    }

    private @NotNull Game requireGame() {
        Game current = this.game;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }

    private @NotNull GameSession requireSession() {
        GameSession current = this.session;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }

    private @NotNull DemoGameScreen requireScreen() {
        DemoGameScreen current = this.screen;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }

    /**
     * Closes the scene: releases what it holds, the screen's pictures and a network game, which this machine leaves; it answers the other
     * machine until the departure is complete ({@link NetworkGame#finish()}) before it closes the room.
     */
    @Override
    public void close() {
        DemoGameScreen shown = this.screen;
        DemoLobby<?> networkRoom = this.room;

        this.screen = null;

        if (networkRoom != null) {
            networkRoom.getNetworkGame().finish();
            networkRoom.close();
        }

        if (shown != null) {
            IgnoreException.execute(
                    shown::close
            );
        }
    }
}
