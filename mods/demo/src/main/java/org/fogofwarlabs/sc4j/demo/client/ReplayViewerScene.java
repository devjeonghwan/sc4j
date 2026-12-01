package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.engine.client.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.client.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.client.hud.ReplayPanel;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplay;
import org.fogofwarlabs.sc4j.engine.replay.ReplayInputs;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Plays a replay of the engine format back on the {@link DemoGameScreen}: the replay's game in a replay session without local player (every
 * unit shown), driven by the engine {@link ReplayPlayer} at a speed of up to {@value #MAXIMUM_SPEED} times normal, pausable and seekable; the
 * player keeps a state snapshot every {@value #SNAPSHOT_INTERVAL} ticks for the seeks back. The console's queue region holds the engine
 * {@link ReplayPanel}: the game time reached and the replay's end time, the speed, a bar to seek and buttons to pause, change the speed and
 * follow the next player; the top bar shows the followed player's resources and supply, named by its faction. The status line names the
 * checkpoints the playback missed.
 * <p>
 * Slash commands, besides the camera commands: {@code /speed}, {@code /pause}, {@code /resume}, {@code /seek} (a game time) and {@code /leave}
 * (return to the main menu); {@code /help} lists them all.
 */
public final class ReplayViewerScene implements ClientScene, ReplayPanel.Viewer {
    /**
     * The ticks between two state snapshots of the playback.
     */
    public static final int SNAPSHOT_INTERVAL = 1000;
    /**
     * The highest playback speed.
     */
    public static final int MAXIMUM_SPEED = 16;
    /**
     * The playback speeds {@code /speed} takes.
     */
    public static final @NotNull List<@NotNull Integer> SPEEDS = List.of(1, 2, 4, 8, MAXIMUM_SPEED);
    /**
     * The width of the replay panel's region in the console in logical units.
     */
    public static final float REPLAY_PANEL_WIDTH = 420;

    private static final @NotNull String STATUS = "Replay";

    private final @NotNull DemoClient demo;
    private final @NotNull MainMenuScene menu;
    private final @NotNull Path file;

    private @Nullable ReplayInputs inputs;
    private @Nullable ReplayPlayer player;
    private @Nullable DemoGameScreen screen;

    private final @NotNull List<@NotNull Player> players;
    private int viewedPlayer;

    private long lastTime;

    /**
     * Creates a {@link ReplayViewerScene} instance; it reads the replay when it opens.
     *
     * @param demo the demo's shared services
     * @param menu the main menu the viewer returns to
     * @param file the replay file
     */
    public ReplayViewerScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull Path file) {
        this.demo = demo;
        this.menu = menu;
        this.file = file;

        this.inputs = null;
        this.player = null;
        this.screen = null;

        this.players      = new ArrayList<>();
        this.viewedPlayer = 0;

        this.lastTime = -1;
    }

    /**
     * @return the player of the replay
     * @throws IllegalStateException if the scene is not open
     */
    public @NotNull ReplayPlayer getPlayer() {
        ReplayPlayer current = this.player;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The replay viewer is not open.");
        }

        return current;
    }

    /**
     * @return the shown name of the player the viewer follows: its faction's name
     */
    @Override
    public @NotNull String getViewedPlayerName() {
        if (this.players.isEmpty()) {
            return "";
        }

        Faction faction = this.requireScreen().getView().getPlayerView(this.players.get(this.viewedPlayer)).getFaction();

        return faction != null ? DemoClient.getName(faction) : this.players.get(this.viewedPlayer).toString();
    }

    /**
     * @return the screen of the playback, or {@code null} before the scene opens
     */
    public @Nullable DemoGameScreen getScreen() {
        return this.screen;
    }

    /**
     * Opens the scene: loads what it shows. Called once, before the first {@link #update}.
     * <p>
     * Reads the replay, creates its game at the replay's start in a replay session driven by a replay player with the replay's inputs, the
     * screen with the playback commands, and plays the game music.
     *
     * @param context the client's shared services
     * @throws IOException if the replay or the map's tileset cannot be read, the demo has no map of the replay or its start does not restore
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        EngineReplay read = this.demo.getReplayFormat().read(Files.readAllBytes(this.file));
        Game created;
        MapModel map;

        try {
            created = this.demo.getGames().createGame(read.getSetup());
            map     = this.demo.getMaps().require(read.getSetup());
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The replay {0} is of a map the demo does not have.", this.file);
        }

        read.restoreStart(created);

        ReplayInputs started = read.createInputs(null);
        ReplayPlayer playing = new ReplayPlayer(created, started, read.getEndTick(), SNAPSHOT_INTERVAL);
        GameSession session = SessionFactory.createReplay(playing);
        DemoGameScreen shown = new DemoGameScreen(this.demo, session, map, created.getPlayer(DemoGames.FIRST_SLOT));

        this.inputs = started;
        this.player = playing;
        this.screen = shown;

        this.players.clear();

        for (PlayerSlot slot : GameFileSummary.findPlayingSlots(read.getSetup().getPlayers())) {
            this.players.add(created.getPlayer(slot.getSlotIndex()));
        }

        this.viewedPlayer = 0;
        this.showViewedPlayer();
        shown.getScreen().setThemes(this.demo.getSkin().createHudThemes(REPLAY_PANEL_WIDTH));
        shown.getScreen().getHud().setQueuePanel(new ReplayPanel(playing, this, this.demo.getFont()));
        this.registerCommands(shown);
        shown.addMessage("Replay of " + this.demo.describe(read.getSetup()) + ".");
        this.demo.playMusic(DemoClient.GAME_MUSIC);
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Plays the ticks the time since the last update allows at the playback speed through the replay player.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        long elapsed = this.lastTime < 0 ? 0 : Math.max(0, time - this.lastTime);

        this.lastTime = time;

        this.getPlayer().update(elapsed);
        this.requireScreen().update(elapsed);
    }

    /**
     * Draws the scene.
     *
     * @param surface the surface
     * @throws IOException if a resource the scene draws cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        int mismatches = this.requireInputs().getMismatchCount();
        String status = mismatches > 0 ? STATUS + "  " + mismatches + " checkpoints missed" : STATUS;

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
        return this.requireScreen().handleInput(event);
    }

    /**
     * Plays faster: the next of {@link #SPEEDS}, up to {@value #MAXIMUM_SPEED}.
     */
    @Override
    public void increaseSpeed() {
        SimulationPacer pacer = this.getPlayer().getPacer();

        pacer.setSpeed(SPEEDS.get(Math.min(SPEEDS.indexOf(pacer.getSpeed()) + 1, SPEEDS.size() - 1)));
    }

    /**
     * Plays slower: the previous of {@link #SPEEDS}, down to normal speed.
     */
    @Override
    public void decreaseSpeed() {
        SimulationPacer pacer = this.getPlayer().getPacer();

        pacer.setSpeed(SPEEDS.get(Math.max(SPEEDS.indexOf(pacer.getSpeed()) - 1, 0)));
    }

    /**
     * Follows the next player who played: the top bar shows its resources and supply.
     */
    @Override
    public void viewNextPlayer() {
        if (this.players.isEmpty()) {
            return;
        }

        this.viewedPlayer = (this.viewedPlayer + 1) % this.players.size();
        this.showViewedPlayer();
    }

    /**
     * Seeks the playback to a tick, as the replay panel's bar asks; a failed seek is reported in the console.
     *
     * @param tick the tick, within the replay
     */
    @Override
    public void seek(int tick) {
        try {
            this.getPlayer().seek(tick);
        } catch (IOException | IllegalStateException exception) {
            this.requireScreen().addMessage("The seek failed: " + exception.getMessage());
        }
    }

    private void showViewedPlayer() {
        if (this.players.isEmpty()) {
            return;
        }

        this.requireScreen().getScreen().setViewedPlayer(this.players.get(this.viewedPlayer), this.getViewedPlayerName());
    }

    private void registerCommands(@NotNull DemoGameScreen target) {
        target.getCommands().register(ConsoleCommand.of("/speed", "[1|2|4|8|16]", "show or set the playback speed")
                                                    .describe("Sets how many ticks play in the time of one at normal speed.")
                                                    .whenEmpty("show the playback speed",
                                                               arguments -> "Speed x" + this.getPlayer().getPacer().getSpeed() + ".")
                                                    .otherwise("<speed>", "set the playback speed", this::answerSpeed)
                                                    .availability("in the replay viewer.")
                                                    .example("/speed 8"));
        target.getCommands().register(ConsoleCommand.of("/pause", "", "pause the playback")
                                                    .whenEmpty("pause the playback", arguments -> this.answerPause(true))
                                                    .availability("in the replay viewer."));
        target.getCommands().register(ConsoleCommand.of("/resume", "", "resume the paused playback")
                                                    .whenEmpty("resume the playback", arguments -> this.answerPause(false))
                                                    .availability("in the replay viewer."));
        target.getCommands().register(ConsoleCommand.of("/seek", "<time>", "jump to a game time of the replay")
                                                    .describe("Plays forward to the game time at once, or goes back to it from the nearest " +
                                                              "earlier snapshot of the playback. The time is minutes and seconds, or seconds.")
                                                    .otherwise("<time>", "jump to the game time", this::answerSeek)
                                                    .availability("in the replay viewer.")
                                                    .example("/seek 2:30"));
        target.getCommands().register(ConsoleCommand.of("/leave", "", "return to the main menu")
                                                    .whenEmpty("leave the replay", arguments -> this.leave())
                                                    .availability("in the replay viewer."));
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

        this.getPlayer().getPacer().setSpeed(chosen);

        return "Speed x" + chosen + ".";
    }

    private @NotNull String answerPause(boolean paused) {
        this.getPlayer().setPaused(paused);

        return paused ? "Paused." : "Resumed.";
    }

    private @NotNull String answerSeek(@NotNull String @NotNull [] arguments) {
        ReplayPlayer playing = this.getPlayer();
        TickRate tickRate = playing.getSimulation().getGame().getDefinition().getTickRate();
        int target = arguments.length == 1 ? GameTimeUtils.parse(arguments[0], tickRate) : -1;

        if (target < 0) {
            return "Use /seek with a game time, for example /seek 2:30.";
        }

        try {
            playing.seek(target);
        } catch (IOException exception) {
            return "The seek failed: " + exception.getMessage();
        }

        return "At " + GameTimeUtils.format(playing.getTick(), tickRate) + " of " + GameTimeUtils.format(playing.getEndTick(), tickRate) + ".";
    }

    private @NotNull String leave() {
        this.menu.show();

        return "Left the replay.";
    }

    private @NotNull ReplayInputs requireInputs() {
        ReplayInputs current = this.inputs;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The replay viewer is not open.");
        }

        return current;
    }

    private @NotNull DemoGameScreen requireScreen() {
        DemoGameScreen current = this.screen;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The replay viewer is not open.");
        }

        return current;
    }

    /**
     * Closes the scene: releases what it holds, the screen's pictures.
     */
    @Override
    public void close() {
        DemoGameScreen shown = this.screen;

        this.screen = null;

        if (shown != null) {
            IgnoreException.execute(
                    shown::close
            );
        }
    }
}
