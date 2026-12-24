package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.ReplayPanel;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.ReplayStart;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Plays a replay back: the engine default replay scene. The replay's game runs in a replay session without local player, driven by the
 * {@link ReplayPlayer} the replay creates ({@link GamePlayback#createPlayer}), which keeps a state snapshot every {@value #SNAPSHOT_INTERVAL}
 * ticks for the seeks back, or restarts a game that cannot snapshot: the scene then shows the new game from the next update on. The playback
 * runs at the replayed game's current tick rate times its speed. A seek runs over the next updates ({@link ReplayPlayer#requestSeek}) while the
 * scene keeps drawing its frames. The HUD's queue region holds the engine {@link ReplayPanel}; the status line shows the count of state hash
 * checkpoints that did not match, if any. The view starts with every unit shown; the replay panel's player button steps through the playing
 * players, whose sight the view then shows ({@link GameView#setViewedPlayer}), and back to every unit. A followed player shows by the name of
 * its faction ({@link StandardClient#getPlayerName}), and the camera starts on the first playing player's first resource depot. Slash commands:
 * the session commands and {@code /seek} (a game time).
 * <p>
 * A loading scene that prepares the scene ({@link #prepare}) reads the replay and creates its player while it shows; a scene opened without one
 * does it when it opens.
 */
public class StandardReplayScene extends SessionScene implements ReplayPanel.Viewer, ReplayPlayer.Listener {
    /**
     * The ticks between two state snapshots of the playback.
     */
    public static final int SNAPSHOT_INTERVAL = 1000;

    /**
     * The index of the followed playing slot while the view shows every unit.
     */
    private static final int EVERY_UNIT = -1;

    private final @NotNull Path file;
    private final @NotNull List<@NotNull PlayerSlot> slots;

    private @Nullable SceneLoadingTask preparation;
    private @Nullable GamePlayback preparedPlayback;
    private @Nullable ReplayPlayer preparedPlayer;

    private @Nullable ReplayPlayer player;
    private boolean restarted;

    private int viewedPlayer;

    /**
     * Creates a {@link StandardReplayScene} instance; it reads the replay when it is prepared or opens.
     *
     * @param standard the shared services of the default scenes
     * @param file     the replay file, in a replay format of the run that plays games back
     */
    public StandardReplayScene(@NotNull StandardClient standard, @NotNull Path file) {
        super(standard);

        this.file  = file;
        this.slots = new ArrayList<>();

        this.preparation      = null;
        this.preparedPlayback = null;
        this.preparedPlayer   = null;

        this.player    = null;
        this.restarted = false;

        this.viewedPlayer = EVERY_UNIT;
    }

    /**
     * @return the player of the replay
     * @throws IllegalStateException if the scene is not open
     */
    public @NotNull ReplayPlayer getPlayer() {
        ReplayPlayer current = this.player;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The replay scene is not open.");
        }

        return current;
    }

    /**
     * @return the name of the followed player's faction ({@link StandardClient#getPlayerName}), or {@link AppText#REPLAY_EVERYONE} for every unit
     */
    @Override
    public @NotNull String getViewedPlayerName() {
        StandardClient standard = this.getStandard();

        return this.viewedPlayer == EVERY_UNIT ? standard.getTexts().get(AppText.REPLAY_EVERYONE)
                                               : standard.getPlayerName(this.slots.get(this.viewedPlayer));
    }


    /**
     * Prepares what the scene shows before a loading scene switches to it: queues the scene's {@link LoadingTask}s, which the loading scene
     * advances every frame and hands over to the scene once they finished. The scene's next {@link #open} uses what its tasks loaded, and loads
     * it itself when the scene was not prepared. A {@link SceneSwitcher} does not call it. The default queues none.
     * <p>
     * Queues one task that reads the replay and then creates its player at the replay's start of a new game, for the next open.
     *
     * @param loading the loading service of the loading scene
     */
    @Override
    public void prepare(@NotNull LoadingService loading) {
        SceneClient client = this.getStandard().getClient();
        SceneLoadingTask created = new SceneLoadingTask(this.getStandard().getTexts().get(AppText.LOADING_REPLAY), () -> {
            this.preparedPlayback = this.readPlayback(client);

            return true;
        }, () -> {
            GamePlayback read = this.preparedPlayback;

            if (read != null) {
                this.preparedPlayer = this.createPlayer(read);
            }

            return true;
        });

        this.closePreparedPlayer();

        this.preparation = created;

        loading.enqueue(created);
    }

    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Takes the replay's player the preparation created ({@link #prepare}), or reads the replay and creates its player at the replay's start of
     * a new game when the scene was not prepared, and shows it in a replay session with the screen and the replay panel; the player of an
     * earlier open is closed.
     *
     * @param context the client's shared services
     * @throws IOException if the replay cannot be read, the mod has no map of it or its start does not restore
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        StandardClient standard = this.getStandard();
        SceneLoadingTask task = this.preparation;
        GamePlayback read = this.preparedPlayback;
        ReplayPlayer playing = this.preparedPlayer;

        this.preparation      = null;
        this.preparedPlayback = null;
        this.preparedPlayer   = null;

        if (task != null) {
            task.throwFailure();
        }

        if (read == null || playing == null) {
            read    = this.readPlayback(context);
            playing = this.createPlayer(read);
        }

        ReplayPlayer previous = this.player;

        this.player = playing;

        if (previous != null) {
            previous.close();
        }

        playing.addListener(this);
        this.showGame(playing, false);
        this.addMessage(standard.getTexts().format(AppText.REPLAY_OF, standard.describe(read.getSetup())));
    }

    /**
     * Called when a seek back restarted the playback on a new game at the replay's start ({@link ReplayStart.Factory}), before the seek runs the
     * new game's ticks; {@link ReplayPlayer#getSimulation()} returns the new game's simulation. The new journal presents as the previous one did
     * ({@link TickEffects#isPresenting}); effects queued in it until every listener returns are dropped. The player then closes the previous
     * start ({@link ReplayStart#close()}).
     * <p>
     * The scene shows the new game from its next update on.
     *
     * @param restartedPlayer the player
     * @param previousGame    the game the playback ran before
     */
    @Override
    public void onRestarted(@NotNull ReplayPlayer restartedPlayer, @NotNull Game previousGame) {
        this.restarted = true;
    }

    /**
     * Shows the playback's game: the players the viewer follows, the pacing at the game's speed, the screen of its replay session with the replay
     * panel and the players' names, and the followed player; a shown game's screen is replaced, keeping the camera and the followed player, and its
     * session is closed.
     *
     * @param playing   the replay's player
     * @param replacing {@code true} to replace the screen of a shown game, {@code false} to open the first screen
     */
    private void showGame(@NotNull ReplayPlayer playing, boolean replacing) {
        StandardClient standard = this.getStandard();
        Game game = playing.getSimulation().getGame();
        GameSession session = SessionFactory.createReplay(standard.getClient().getWork(), playing, standard.getGames().getCommands());

        this.slots.clear();
        this.slots.addAll(GameFileSummary.findPlayingSlots(game.getSetup().getPlayers()));

        if (this.viewedPlayer >= this.slots.size()) {
            this.viewedPlayer = EVERY_UNIT;
        }

        playing.getPacer().setGameClock(game.getClock());

        if (replacing) {
            this.replaceScreen(session, playing.getPacer(), playing::setPaused);
        } else {
            this.openScreen(session, playing.getPacer(), playing::setPaused);
        }

        GameScreen shown = this.getScreen();

        shown.getHud().setReplayControls(new ReplayPanel(playing, this, standard.getLook().getFont(), shown.getHud().getTexts()));
        shown.setPlayerNames(viewed -> {
            PlayerSlot slot = game.findSlot(viewed);

            return slot != null ? standard.getPlayerName(slot) : "";
        });
        this.showViewedPlayer();
    }

    /**
     * Creates the player of a read replay at the replay's start of a new game.
     *
     * @param read the read replay
     * @return the created {@link ReplayPlayer} instance
     * @throws IOException if the mod has no map of the replay or its start does not restore
     */
    private @NotNull ReplayPlayer createPlayer(@NotNull GamePlayback read) throws IOException {
        try {
            return read.createPlayer(this.getStandard().getGames(), SNAPSHOT_INTERVAL);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The replay {0} is of a map the mod does not have.", this.file);
        }
    }

    /**
     * Reads the replay for playback through the replay format of the run that recognizes its contents.
     *
     * @param context the client the scene runs on
     * @return the read playback
     * @throws IOException if the replay cannot be read or no replay format of the run plays it
     */
    private @NotNull GamePlayback readPlayback(@NotNull SceneClient context) throws IOException {
        byte[] contents = Files.readAllBytes(this.file);
        GameFileFormat<?> format = GameFileFormat.find(context.getRun().getReplayFormats(), contents);
        GamePlayback playback = format != null ? format.readPlayback(contents) : null;

        if (playback == null) {
            throw Exceptions.newIOException("The mod has no replay format that plays {0}.", this.file);
        }

        return playback;
    }

    /**
     * Registers the scene's own slash commands: {@code /seek}.
     *
     * @param commands the registry of the screen's commands
     */
    @Override
    protected void registerCommands(@NotNull ConsoleCommandRegistry commands) {
        commands.register(ConsoleCommand.of("/seek", "<time>", "jump to a game time of the replay")
                                        .describe("Plays forward to the game time over the next frames, or goes back to it from the nearest " +
                                                  "earlier snapshot of the playback, or from the start of the replay for a game without " +
                                                  "snapshots. The time is minutes and seconds, or seconds.")
                                        .otherwise("<time>", "jump to the game time", this::answerSeek)
                                        .availability("in a replay.")
                                        .example("/seek 2:30"));
    }

    /**
     * Runs the session for the time since the last update: shows the new game of a restarted playback, shows the playback's pause and a running
     * seek as a jump in the screen's frame time ({@link GameScreen#setPaused}, {@link GameScreen#reportTimeJump}), then runs the ticks of the
     * seek or plays the ticks the time allows at the playback speed.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     */
    @Override
    protected void updateSession(long elapsedMilliseconds) {
        ReplayPlayer playing = this.getPlayer();

        if (this.restarted) {
            this.restarted = false;

            this.showGame(playing, true);
        }

        GameScreen shown = this.getScreen();

        shown.setPaused(playing.isPaused());

        if (playing.isSeeking()) {
            shown.reportTimeJump();
        }

        playing.update(elapsedMilliseconds);
    }

    /**
     * @return the status line at the top right: the game time and the speed or the playback state
     */
    @Override
    protected @NotNull String describeStatus() {
        ReplayPlayer current = this.player;
        AppTexts texts = this.getStandard().getTexts();
        int mismatches = current == null ? 0 : current.getMismatchCount();

        return mismatches > 0 ? texts.format(AppText.REPLAY_MISSED, mismatches) : texts.get(AppText.REPLAY_STATUS);
    }

    /**
     * Returns the player whose start the camera shows on the first frame.
     *
     * @return the player of the first playing slot, or {@code null} for a replay without playing slots
     * @throws IllegalStateException if the scene is not open
     */
    @Override
    protected @Nullable Player findStartPlayer() {
        return this.slots.isEmpty() ? null : this.getSession().getGame().getPlayer(this.slots.getFirst().getSlotIndex());
    }

    /**
     * Follows the next playing player, or every unit after the last one.
     */
    @Override
    public void viewNextPlayer() {
        this.viewedPlayer = this.viewedPlayer + 1 < this.slots.size() ? this.viewedPlayer + 1 : EVERY_UNIT;

        this.showViewedPlayer();
    }

    /**
     * Seeks the playback to a tick and reports a failed seek.
     * <p>
     * The seek runs over the next updates ({@link ReplayPlayer#requestSeek}).
     *
     * @param tick the tick, within the replay
     */
    @Override
    public void seek(int tick) {
        try {
            this.getPlayer().requestSeek(tick);
        } catch (IOException | IllegalStateException | UnsupportedOperationException exception) {
            this.addMessage(exception.getMessage() == null ? exception.toString() : exception.getMessage());
        }
    }

    private void showViewedPlayer() {
        Game game = this.getSession().getGame();
        Player viewed = this.viewedPlayer == EVERY_UNIT ? null : game.getPlayer(this.slots.get(this.viewedPlayer).getSlotIndex());

        this.getScreen().getView().setViewedPlayer(viewed);
    }

    private @NotNull String answerSeek(@NotNull String @NotNull [] arguments) {
        ReplayPlayer playing = this.getPlayer();
        TickRate tickRate = playing.getSimulation().getGame().getDefinition().getTickRate();
        int target = arguments.length == 1 ? GameTimeUtils.parse(arguments[0], tickRate) : -1;

        if (target < 0) {
            return "Use /seek with a game time, for example /seek 2:30.";
        }

        try {
            playing.requestSeek(target);
        } catch (IOException | UnsupportedOperationException exception) {
            return "The seek failed: " + exception.getMessage();
        }

        String endTime = GameTimeUtils.format(playing.getEndTick(), tickRate);

        if (playing.isSeeking()) {
            return "Seeking to " + GameTimeUtils.format(playing.getSeekTarget(), tickRate) + " / " + endTime;
        }

        return GameTimeUtils.format(playing.getTick(), tickRate) + " / " + endTime;
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Ends the profile's session, then releases the game menu with its options, the screen and the world, then closes the session of the shown game
     * ({@link GameSession#close()}) and the replay's player ({@link ReplayPlayer#close()}), and a player the preparation created that no open
     * took.
     */
    @Override
    public void close() {
        super.close();

        ReplayPlayer current = this.player;

        if (current != null) {
            current.close();
        }

        this.closePreparedPlayer();
    }

    /**
     * Closes the player the preparation created that no open took, if any.
     */
    private void closePreparedPlayer() {
        ReplayPlayer prepared = this.preparedPlayer;

        this.preparedPlayback = null;
        this.preparedPlayer   = null;

        if (prepared != null) {
            prepared.close();
        }
    }
}
