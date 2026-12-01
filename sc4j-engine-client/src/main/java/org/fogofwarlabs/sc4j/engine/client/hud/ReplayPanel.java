package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.ReplayEnd;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Shows the playback of a replay in a HUD rectangle and controls it: the engine default replay panel, which a replay viewer hosts in the
 * console's queue region ({@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen#setQueuePanel}). It reads and pauses the engine
 * {@link ReplayPlayer}. Its top line shows the game time reached and the replay's end time ({@link GameTimeUtils}, at the replayed game's
 * {@link TickRate}) at the left and the speed (or that the playback is paused or at its end) at the right; below it a bar shows how far the
 * playback is, and a left press on the bar seeks there (not before the playback's tick when it plays forward only). A replay whose inputs
 * decide its end shows the time reached as its end time until it ends. A row of buttons below pauses or plays, slows down ({@code -} on a
 * narrow panel), speeds up ({@code +}) and follows the next player, whose name the last button shows. The hosting {@link Viewer} chooses the
 * speeds, the followed player and how a seek reports a failure.
 * <p>
 * The panel draws no box of its own: its host draws the theme's queue panel box under it. The buttons are toolkit {@link Button}s in the
 * theme's {@link HudStyles#BUTTON} boxes. Positions are positions of its layer, which for the HUD is the screen.
 */
public final class ReplayPanel extends Container {
    /**
     * The label of the pause button while the playback plays.
     */
    public static final @NotNull String PAUSE_LABEL = "Pause";
    /**
     * The label of the pause button while the playback is paused.
     */
    public static final @NotNull String PLAY_LABEL = "Play";
    /**
     * The label of the slower button.
     */
    public static final @NotNull String SLOWER_LABEL = "Slower";
    /**
     * The label of the faster button.
     */
    public static final @NotNull String FASTER_LABEL = "Faster";
    /**
     * The label of the slower button when {@link #SLOWER_LABEL} does not fit it.
     */
    public static final @NotNull String SLOWER_SHORT_LABEL = "-";
    /**
     * The label of the faster button when {@link #FASTER_LABEL} does not fit it.
     */
    public static final @NotNull String FASTER_SHORT_LABEL = "+";
    /**
     * The number of buttons in the panel's row: pause, slower, faster and the player.
     */
    public static final int BUTTON_COUNT = 4;
    /**
     * The index of the pause button in the row.
     */
    public static final int PAUSE_BUTTON = 0;
    /**
     * The index of the slower button in the row.
     */
    public static final int SLOWER_BUTTON = 1;
    /**
     * The index of the faster button in the row.
     */
    public static final int FASTER_BUTTON = 2;
    /**
     * The index of the player button in the row.
     */
    public static final int PLAYER_BUTTON = 3;
    /**
     * The value of a position that is no button.
     */
    public static final int NO_BUTTON = -1;

    private static final int STATUS_COLOR = 0xC8D2DCFF;
    private static final int PROGRESS_COLOR = 0xE0B040FF;
    private static final float PADDING = 6;
    private static final float GAP = 4;
    private static final float BAR_HEIGHT = 8;
    private static final float BUTTON_MARGIN = 4;
    private static final @NotNull String TIME_SEPARATOR = " / ";
    private static final @NotNull String SPEED_PREFIX = "x";
    private static final @NotNull String PAUSED = "Paused";
    private static final @NotNull String END = "End";

    /**
     * Does what a {@link ReplayPanel} asks of the replay viewer that hosts it.
     */
    public interface Viewer {
        /**
         * Plays faster, up to the viewer's highest speed ({@link SimulationPacer#setSpeed}).
         */
        void increaseSpeed();

        /**
         * Plays slower, down to normal speed.
         */
        void decreaseSpeed();

        /**
         * Seeks the playback to a tick ({@link ReplayPlayer#seek}) and reports a failed seek.
         *
         * @param tick the tick, within the replay
         */
        void seek(int tick);

        /**
         * @return the shown name of the player the viewer follows
         */
        @NotNull String getViewedPlayerName();

        /**
         * Follows the next player.
         */
        void viewNextPlayer();
    }


    private final @NotNull ReplayPlayer player;
    private final @NotNull Viewer viewer;
    private final @NotNull Font font;
    private final @NotNull TickRate tickRate;
    private final @NotNull StringBuilder text;

    /**
     * Creates a {@link ReplayPanel} instance with its row of buttons.
     *
     * @param player the player of the replay the panel shows and pauses
     * @param viewer the viewer that hosts the panel
     * @param font   the font of the texts
     */
    // The buttons' listeners call back into the panel only on input, after construction.
    @SuppressWarnings("this-escape")
    public ReplayPanel(@NotNull ReplayPlayer player, @NotNull Viewer viewer, @NotNull Font font) {
        this.player   = player;
        this.viewer   = viewer;
        this.font     = font;
        this.tickRate = player.getSimulation().getGame().getDefinition().getTickRate();
        this.text     = new StringBuilder();

        for (int index = 0; index < BUTTON_COUNT; index++) {
            Button button = new Button("");
            int pressed = index;

            button.setStyleKey(HudStyles.BUTTON);
            button.setTextAlignment(TextAlignment.CENTER);
            button.setPressActivated(true);
            button.setListener((ignored, modifiers) -> this.press(pressed));
            this.add(button);
        }
    }

    /**
     * @return {@code true} always: every press on the panel belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }

    /**
     * @return {@code true} always: a left press on the bar seeks
     */
    @Override
    public boolean isPressable() {
        return true;
    }


    /**
     * Finds the button at a position of the layer.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the button's index ({@link #PAUSE_BUTTON} to {@link #PLAYER_BUTTON}), or {@link #NO_BUTTON}
     */
    public int findButtonAt(float x, float y) {
        List<Widget> buttons = this.getChildren();

        this.placeButtons();

        for (int index = 0; index < buttons.size(); index++) {
            if (buttons.get(index).isAt(x, y)) {
                return index;
            }
        }

        return NO_BUTTON;
    }

    /**
     * Finds the tick under a position of the layer on the progress bar.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the tick the bar shows there, not before the playback's tick when it plays forward only, or {@code -1} if the position is not on
     *         the bar
     */
    public int findTickAt(float x, float y) {
        float left = this.getLeft() + PADDING;
        float width = Math.max(this.getWidth() - 2 * PADDING, 1);
        float top = this.getTop() + this.getBarTop();

        if (x < left || x >= left + width || y < top - GAP || y >= top + BAR_HEIGHT + GAP) {
            return -1;
        }

        int endTick = this.getShownEndTick();
        int earliest = this.player.canSeekBack() ? 0 : this.player.getTick();

        return Math.clamp(Math.round((x - left) / width * endTick), Math.min(earliest, endTick), endTick);
    }

    /**
     * Called after the bounds changed: places the row of buttons.
     */
    @Override
    protected void onBoundsChanged() {
        this.placeButtons();
    }

    /**
     * Called when a left press goes to the panel beside its buttons: a press on the bar seeks there.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the press activates nothing
     */
    @Override
    protected boolean onPressed(float x, float y) {
        int tick = this.findTickAt(x + this.getLeft(), y + this.getTop());

        if (tick >= 0) {
            this.viewer.seek(tick);
        }

        return false;
    }

    /**
     * Called when the press of the widget is released on it: the press acted already.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always
     */
    @Override
    protected boolean onReleased(float x, float y) {
        return false;
    }

    /**
     * Draws the widget itself: the time line and the progress bar, and sets the button labels; the buttons draw over it.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        SimulationPacer pacer = this.player.getPacer();
        int tick = this.player.getTick();
        int endTick = this.getShownEndTick();
        float left = x + PADDING;
        float right = x + this.getWidth() - PADDING;
        float top = y + PADDING;

        canvas.setClip((int) x, (int) y, (int) Math.ceil(this.getWidth()), (int) Math.ceil(this.getHeight()));
        this.text.setLength(0);
        this.text.append(GameTimeUtils.format(tick, this.tickRate)).append(TIME_SEPARATOR)
                 .append(GameTimeUtils.format(endTick, this.tickRate));
        this.font.draw(canvas, this.text, left, top, theme.getColor(HudStyles.TEXT_COLOR));

        this.text.setLength(0);

        if (this.player.isPaused()) {
            this.text.append(PAUSED);
        } else if (this.player.isFinished()) {
            this.text.append(END);
        } else {
            this.text.append(SPEED_PREFIX).append(pacer.getSpeed());
        }

        this.font.draw(canvas, this.text, right - this.font.measure(this.text), top, STATUS_COLOR);
        theme.get(HudStyles.STATUS_BAR).draw(canvas, left, y + this.getBarTop(), right - left, BAR_HEIGHT,
                                             tick, Math.max(endTick, 1), PROGRESS_COLOR);
        canvas.setClip(0, 0, -1, -1);

        this.placeButtons();
        this.updateLabels();
    }

    private void press(int button) {
        switch (button) {
            case PAUSE_BUTTON -> this.player.setPaused(!this.player.isPaused());
            case SLOWER_BUTTON -> this.viewer.decreaseSpeed();
            case FASTER_BUTTON -> this.viewer.increaseSpeed();
            default -> this.viewer.viewNextPlayer();
        }
    }

    private void updateLabels() {
        List<Widget> buttons = this.getChildren();
        float buttonWidth = this.getButtonWidth();
        boolean wide = this.font.measure(SLOWER_LABEL) + 2 * BUTTON_MARGIN <= buttonWidth;
        boolean fasterWide = this.font.measure(FASTER_LABEL) + 2 * BUTTON_MARGIN <= buttonWidth;

        buttons.get(PAUSE_BUTTON).setText(this.player.isPaused() ? PLAY_LABEL : PAUSE_LABEL);
        buttons.get(SLOWER_BUTTON).setText(wide ? SLOWER_LABEL : SLOWER_SHORT_LABEL);
        buttons.get(FASTER_BUTTON).setText(fasterWide ? FASTER_LABEL : FASTER_SHORT_LABEL);
        buttons.get(PLAYER_BUTTON).setText(this.viewer.getViewedPlayerName());
    }

    private void placeButtons() {
        List<Widget> buttons = this.getChildren();
        float buttonTop = this.getButtonTop();
        float buttonWidth = this.getButtonWidth();
        float buttonHeight = this.getButtonHeight();

        for (int index = 0; index < buttons.size(); index++) {
            buttons.get(index).setBounds(PADDING + index * (buttonWidth + GAP), buttonTop, buttonWidth, buttonHeight);
        }
    }

    /**
     * Returns the end tick the panel shows: the replay's end tick, or the playback's tick while the inputs decide the end.
     */
    private int getShownEndTick() {
        int endTick = this.player.getEndTick();

        return endTick != ReplayEnd.UNKNOWN_TICK ? endTick : this.player.getTick();
    }

    private float getBarTop() {
        return PADDING + this.font.getLineHeight() + GAP;
    }

    private float getButtonTop() {
        return this.getBarTop() + BAR_HEIGHT + PADDING;
    }

    private float getButtonHeight() {
        return Math.max(Math.min(this.font.getLineHeight() + 2 * BUTTON_MARGIN, this.getHeight() - PADDING - this.getButtonTop()), 0);
    }

    private float getButtonWidth() {
        return Math.max((this.getWidth() - 2 * PADDING - (BUTTON_COUNT - 1) * GAP) / BUTTON_COUNT, 0);
    }
}
