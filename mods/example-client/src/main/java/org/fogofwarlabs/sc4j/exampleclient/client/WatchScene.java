package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.LocalGameScene;
import org.fogofwarlabs.sc4j.engine.app.scene.MenuLayerUtils;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardClient;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Watches a game of computer players on the engine's local game scene ({@link LocalGameScene}): a local game without local player
 * ({@link SessionFactory}) in the look's world, every unit shown, at {@value #START_SPEED} times the game's tick rate. When the game is decided
 * a popup names the winner; continue returns to the title.
 */
public final class WatchScene extends LocalGameScene {
    /**
     * The speed the watched game starts at, a multiple of its tick rate.
     */
    public static final int START_SPEED = 4;

    private @Nullable UiLayer outcomePopup;

    /**
     * Creates a {@link WatchScene} instance; the game starts when the scene opens.
     *
     * @param standard the shared services of the scenes
     * @param setup    the game's setup, computer players only
     */
    public WatchScene(@NotNull StandardClient standard, @NotNull GameSetup setup) {
        super(standard, setup);

        this.outcomePopup = null;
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
     * Opens the local game ({@link LocalGameScene#open}) at {@value #START_SPEED} times the game's tick rate.
     *
     * @param context the client's shared services
     * @throws IOException if the game cannot be created
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        super.open(context);

        this.getPacer().setSpeed(START_SPEED);
    }

    /**
     * Creates the local session of the game the scene opens ({@link SessionFactory}), for example with the player of the person at this
     * machine.
     * <p>
     * Creates a session without local player.
     *
     * @param context the client's shared services
     * @param game    the created or loaded game, ready for its next tick
     * @return the created {@link GameSession} instance, owned by the scene
     */
    @Override
    protected @NotNull GameSession createSession(@NotNull SceneClient context, @NotNull Game game) {
        return SessionFactory.createLocal(context.getWork(), game, this.getStandard().getGames().getCommands());
    }

    /**
     * Called once when the game is decided, after its replay is stored, for example to show the outcome.
     * <p>
     * Opens the popup that names the winner, or the draw.
     *
     * @param game   the decided game
     * @param replay the stored replay's file name, or an empty text if none was stored
     */
    @Override
    protected void onDecided(@NotNull Game game, @NotNull String replay) {
        StandardClient standard = this.getStandard();
        AppTexts texts = standard.getTexts();
        String title = texts.get(AppText.OUTCOME_DRAW);

        for (PlayerSlot slot : game.getSetup().getPlayers()) {
            if (game.getOutcome().getOutcome(game.getPlayer(slot.getSlotIndex())) == PlayerOutcome.VICTORY) {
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
