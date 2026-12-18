package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows that a game is loading, in text: the map's name and below it the players of the playing slots by their shown names
 * ({@link StandardClient#getPlayerName}), two of them as {@code A vs B}, over the look's loading picture ({@link ClientLook#drawLoadingPicture}).
 * Once a frame of it is drawn it hands over to the scene of the game, which creates or loads the game when it opens; the loading text stays on
 * the screen until the game's first frame. If the scene of the game fails to open, the loading scene closes it and shows the main menu again
 * ({@link StandardClient#showMenu}).
 */
public final class StandardLoadingScene implements ClientScene {
    private static final float TITLE_SCALE = 2;
    private static final float LINE_GAP = 12;
    private static final float HALF = 0.5f;

    /**
     * The stage of the hand-over to the scene of the game.
     */
    private enum Stage {
        /**
         * The loading scene holds the scene of the game and closes it when it closes.
         */
        LOADING,
        /**
         * The switch to the scene of the game is requested; the switcher opens it.
         */
        HANDING_OVER,
        /**
         * The loading scene is closed or the scene of the game failed to open; the loading scene does nothing more.
         */
        ENDED
    }

    private static @Nullable Faction findPersonFaction(@NotNull List<@NotNull PlayerSlot> players) {
        for (PlayerSlot slot : players) {
            if (slot.getControllerKind() == ControllerKind.HUMAN) {
                return slot.getFaction();
            }
        }

        return null;
    }


    private final @NotNull StandardClient standard;

    private final @NotNull String title;
    private final @NotNull String players;
    private final @Nullable Faction faction;
    private final @NotNull TextStyle titleStyle;

    private final @NotNull ClientScene next;

    private boolean drawn;
    private @NotNull Stage stage;

    /**
     * Creates a {@link StandardLoadingScene} instance for a new game.
     *
     * @param standard the shared services of the default scenes
     * @param setup    the game's setup
     * @param next     the scene of the game, shown next
     */
    public StandardLoadingScene(@NotNull StandardClient standard, @NotNull GameSetup setup, @NotNull ClientScene next) {
        this(standard, setup.getMap().getName(), setup.getPlayers(), next);
    }

    /**
     * Creates a {@link StandardLoadingScene} instance.
     *
     * @param standard the shared services of the default scenes
     * @param mapName  the name of the game's map
     * @param players  the game's player slots, the local player in the first human slot; an empty list shows no players
     * @param next     the scene of the game, shown next
     */
    public StandardLoadingScene(@NotNull StandardClient standard, @NotNull String mapName, @NotNull List<@NotNull PlayerSlot> players,
                                @NotNull ClientScene next) {
        List<String> names = new ArrayList<>();

        for (PlayerSlot slot : GameFileSummary.findPlayingSlots(players)) {
            names.add(standard.getPlayerName(slot));
        }

        this.standard = standard;

        this.title      = mapName;
        this.players    = standard.getTexts().joinPlayers(names);
        this.faction    = findPersonFaction(players);
        this.titleStyle = TextStyle.builder(standard.getLook().getFont().getDefaultStyle()).setScale(TITLE_SCALE).build();

        this.next = next;

        this.drawn = false;
        this.stage = Stage.LOADING;
    }

    /**
     * @return the scene of the game, shown next
     */
    public @NotNull ClientScene getNext() {
        return this.next;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * The texts are made with the scene; opening loads nothing.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Hands over to the scene of the game once a frame of the loading scene is drawn. If the loading scene is still shown after the switch to the
     * scene of the game was applied, that scene failed to open: closes it once and shows the main menu again ({@link StandardClient#showMenu}).
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        if (!this.drawn || this.stage == Stage.ENDED) {
            return;
        }

        SceneSwitcher<SceneClient, Canvas, ClientScene> scenes = this.standard.getClient().getScenes();

        if (this.stage == Stage.LOADING) {
            this.stage = Stage.HANDING_OVER;

            scenes.replace(this.next);

            return;
        }

        if (scenes.getScene() != this || scenes.getPendingScene() != null) {
            return;
        }

        this.stage = Stage.ENDED;

        IgnoreException.execute(
                this.next::close
        );
        this.standard.showMenu();
    }

    /**
     * Draws the scene: the look's loading picture, then the map's name and the players, centered.
     *
     * @param surface the surface
     * @throws IOException if the look's picture cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        ClientLook look = this.standard.getLook();
        Font font = look.getFont();
        int color = look.getTheme().getColor(Widget.TEXT_COLOR);
        float width = surface.getWidth();
        float titleHeight = font.getLineHeight() * TITLE_SCALE;
        float top = (surface.getHeight() - titleHeight - LINE_GAP - font.getLineHeight()) * HALF;

        look.drawLoadingPicture(surface, this.faction);
        font.draw(surface, this.title, (width - font.measure(this.title, this.titleStyle)) * HALF, top, color, this.titleStyle);
        font.draw(surface, this.players, (width - font.measure(this.players)) * HALF, top + titleHeight + LINE_GAP, color);

        this.drawn = true;
    }

    /**
     * Handles an input event the scene's stack hands to it: the loading scene takes none.
     *
     * @param event the event
     * @return {@code false}, the scene uses no event
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return false;
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Closes the scene of the game if the loading scene has not handed over to it, also when the switch to it is still requested
     * ({@link SceneSwitcher#getPendingScene}) because the switcher closes; a scene of the game that failed to open is closed already.
     */
    @Override
    public void close() {
        Stage closed = this.stage;

        this.stage = Stage.ENDED;

        boolean waiting = closed == Stage.HANDING_OVER && this.standard.getClient().getScenes().getPendingScene() == this.next;

        if (closed != Stage.LOADING && !waiting) {
            return;
        }

        IgnoreException.execute(
                this.next::close
        );
    }
}
