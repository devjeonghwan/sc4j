package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.MenuLayerUtils;
import org.fogofwarlabs.sc4j.engine.app.scene.SessionScene;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardClient;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Watches a game of computer players on the engine's session scene ({@link SessionScene}): a local game without local player
 * ({@link SessionFactory}) in the look's world, every unit shown, at {@value #START_SPEED} times the game's tick rate. The game records its replay
 * ({@link StandardClient#createRecording}) and stores it when it ends or is left. When the game is decided a popup names the winner;
 * continue returns to the title. The game menu pauses the game while it is open; {@code /speed}, {@code /pause}, {@code /resume} and
 * {@code /leave} are the session commands.
 */
public final class WatchScene extends SessionScene {
    /**
     * The speed the watched game starts at, a multiple of its tick rate.
     */
    public static final int START_SPEED = 4;

    private final @NotNull GameSetup setup;
    private final @NotNull SimulationPacer pacer;

    private @Nullable Game game;
    private @Nullable GameRecording recording;
    private @Nullable UiLayer outcomePopup;

    private boolean pausedByMenu;

    /**
     * Creates a {@link WatchScene} instance; the game starts when the scene opens.
     *
     * @param standard the shared services of the scenes
     * @param setup    the game's setup, computer players only
     */
    public WatchScene(@NotNull StandardClient standard, @NotNull GameSetup setup) {
        super(standard);

        this.setup = setup;
        this.pacer = new SimulationPacer(standard.getClient().getRun().getGameDefinition().getTickRate());

        this.game         = null;
        this.recording    = null;
        this.outcomePopup = null;

        this.pausedByMenu = false;

        this.pacer.setSpeed(START_SPEED);
    }

    /**
     * @return the pacer of the game's ticks
     */
    public @NotNull SimulationPacer getPacer() {
        return this.pacer;
    }

    /**
     * @return the game, or {@code null} before the scene opens
     */
    public @Nullable Game getGame() {
        return this.game;
    }

    /**
     * @return the popup that names the winner, or {@code null} while the game is undecided or after it closed
     */
    public @Nullable UiLayer getOutcomePopup() {
        return this.outcomePopup;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Creates the game and its local session without local player with the replay recorder, and the screen. The session of an earlier open is
     * closed.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        StandardClient standard = this.getStandard();
        Game created = standard.getGames().createGame(this.setup);
        GameSession started = SessionFactory.createLocal(context.getWork(), created, standard.getGames().getCommands());
        GameRecording startedRecording = standard.createRecording(RecordingStart.of(created));

        if (startedRecording != null) {
            started.getSimulation().setRecorder(startedRecording);
        }

        this.game      = created;
        this.recording = startedRecording;

        this.pacer.setGameClock(created.getClock());
        this.openScreen(started, this.pacer, this.pacer::setPaused);
        this.addMessage(this.setup.getMap().getName());
    }

    /**
     * Runs the session for the time since the last update.
     * <p>
     * Runs the ticks the time allows at the game speed; once the game is decided, stores the replay and opens the popup that names the winner.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     */
    @Override
    protected void updateSession(long elapsedMilliseconds) {
        Game current = this.requireGame();
        GameSession playing = this.getSession();

        if (this.outcomePopup != null) {
            return;
        }

        this.pacer.update(elapsedMilliseconds, () -> !current.getOutcome().isGameOver() && playing.runTick());

        if (!current.getOutcome().isGameOver()) {
            return;
        }

        this.storeReplay();
        this.openOutcome(current);
    }

    private void openOutcome(@NotNull Game decided) {
        StandardClient standard = this.getStandard();
        AppTexts texts = standard.getTexts();
        String title = texts.get(AppText.OUTCOME_DRAW);

        for (PlayerSlot slot : this.setup.getPlayers()) {
            if (decided.getOutcome().getOutcome(decided.getPlayer(slot.getSlotIndex())) == PlayerOutcome.VICTORY) {
                title = ExampleText.WINNER.format(texts.getLocale(), texts.format(AppText.PLAYER, slot.getSlotIndex() + 1));
            }
        }

        UiLayer shown = MenuLayerUtils.create("outcome", standard.getLook().getTheme(), true, title, List.of(),
                                              List.of(texts.get(AppText.OUTCOME_CONTINUE)));

        shown.getController().bind(MenuLayerUtils.FIRST_BUTTON_ID).onActivated(button -> {
            this.closeOutcome();
            this.leave();
        });

        this.outcomePopup = shown;

        this.getScreen().getHud().cancelPress();
        standard.openPopup(shown);
    }

    private void closeOutcome() {
        UiLayer shown = this.outcomePopup;

        if (shown == null) {
            return;
        }

        this.outcomePopup = null;

        this.getStandard().closePopup(shown);
    }

    /**
     * @return the status line at the top right: the game time and the speed or the playback state
     */
    @Override
    protected @NotNull String describeStatus() {
        Game current = this.requireGame();
        AppTexts texts = this.getStandard().getTexts();
        String time = GameTimeUtils.format(current.getClock().getGameTime(), current.getDefinition().getTickRate());
        String status = time + "  " + texts.format(AppText.STATUS_SPEED, this.pacer.getSpeed());

        return this.pacer.isPaused() ? status + "  " + texts.get(AppText.STATUS_PAUSED) : status;
    }

    /**
     * Called when the game menu opens or closes: the game pauses while it is open, unless it was paused already.
     *
     * @param open {@code true} when the menu opened, {@code false} when it closed
     */
    @Override
    protected void onMenuOpened(boolean open) {
        if (open) {
            this.pausedByMenu = !this.pacer.isPaused();
        }

        if (this.pausedByMenu) {
            this.pacer.setPaused(open);
        }
    }

    /**
     * Called once when the session is left or ended: stores the replay.
     */
    @Override
    protected void onLeft() {
        this.storeReplay();
    }

    private void storeReplay() {
        GameRecording current = this.recording;

        if (current == null) {
            return;
        }

        this.recording = null;

        this.getStandard().storeReplay(current, this.setup.getSeed());
    }

    private @NotNull Game requireGame() {
        Game current = this.game;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The watch scene is not open.");
        }

        return current;
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Closes the popup that names the winner, then releases what the session scene holds.
     */
    @Override
    public void close() {
        this.closeOutcome();
        super.close();
    }
}
