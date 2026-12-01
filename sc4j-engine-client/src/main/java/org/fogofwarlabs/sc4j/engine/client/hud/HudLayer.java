package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.ui.Panel;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the HUD of a game screen as one {@link UiLayer} of toolkit widgets: the {@link ConsolePlate}, the {@link ResourceBar}, the {@link Minimap},
 * the {@link SelectionPanel}, a queue region that hosts a panel of the game ({@link #setQueuePanel}, for example a {@link ProductionQueuePanel})
 * and the {@link CommandCard}, drawn in that order. A {@link HudLayout} places them ({@link #layOut}), by default the {@link StandardHudLayout};
 * the widgets' looks come from the layer's theme, their engine texts from the layer's {@link HudTexts} of the run's locale ({@link #getTexts}). The
 * layout tells which rows of the screen the world shows free of the HUD ({@link #getViewTop}, {@link #getViewBottom}).
 */
public final class HudLayer extends UiLayer {
    /**
     * The name of the HUD layer.
     */
    public static final @NotNull String NAME = "hud";

    private final @NotNull HudTexts texts;
    private final @NotNull ConsolePlate consolePlate;
    private final @NotNull ResourceBar resourceBar;
    private final @NotNull Minimap minimap;
    private final @NotNull SelectionPanel selectionPanel;
    private final @NotNull Panel queueRegion;
    private final @NotNull CommandCard commandCard;

    private @NotNull HudLayout hudLayout;
    private @Nullable Widget queuePanel;
    private boolean commanding;

    private float viewTop;
    private float viewBottom;

    /**
     * Creates a {@link HudLayer} instance with the {@link StandardHudLayout} and its command card grid, an empty queue region and a command card
     * that takes room.
     *
     * @param theme          the theme of the HUD
     * @param texts          the engine texts of the run's locale, which the widgets show
     * @param consolePlate   the console plate
     * @param resourceBar    the resource bar
     * @param minimap        the minimap
     * @param selectionPanel the selection panel
     * @param commandCard    the command card
     */
    public HudLayer(@NotNull Theme theme,
                    @NotNull HudTexts texts,
                    @NotNull ConsolePlate consolePlate,
                    @NotNull ResourceBar resourceBar,
                    @NotNull Minimap minimap,
                    @NotNull SelectionPanel selectionPanel,
                    @NotNull CommandCard commandCard) {
        super(NAME, theme, false);

        this.texts          = texts;
        this.consolePlate   = consolePlate;
        this.resourceBar    = resourceBar;
        this.minimap        = minimap;
        this.selectionPanel = selectionPanel;
        this.queueRegion    = new Panel();
        this.commandCard    = commandCard;

        this.hudLayout  = new StandardHudLayout();
        this.queuePanel = null;
        this.commanding = true;

        this.viewTop    = 0;
        this.viewBottom = 0;

        this.queueRegion.setStyleKey(HudStyles.QUEUE_PANEL);
        this.queueRegion.setVisible(false);
        this.commandCard.setGrid(this.hudLayout.getCommandColumns(), this.hudLayout.getCommandRows());

        this.add(consolePlate);
        this.add(resourceBar);
        this.add(minimap);
        this.add(selectionPanel);
        this.add(this.queueRegion);
        this.add(commandCard);
    }

    /**
     * @return the engine texts of the run's locale, for example for a queue panel the game hosts
     */
    public @NotNull HudTexts getTexts() {
        return this.texts;
    }

    /**
     * @return the plate of the bottom console
     */
    public @NotNull ConsolePlate getConsolePlate() {
        return this.consolePlate;
    }

    /**
     * @return the resource bar
     */
    public @NotNull ResourceBar getResourceBar() {
        return this.resourceBar;
    }

    /**
     * @return the minimap
     */
    public @NotNull Minimap getMinimap() {
        return this.minimap;
    }

    /**
     * @return the selection panel
     */
    public @NotNull SelectionPanel getSelectionPanel() {
        return this.selectionPanel;
    }

    /**
     * @return the region that hosts the queue panel, drawn in the theme's {@link HudStyles#QUEUE_PANEL} box while the panel is visible
     */
    public @NotNull Panel getQueueRegion() {
        return this.queueRegion;
    }

    /**
     * @return the command card
     */
    public @NotNull CommandCard getCommandCard() {
        return this.commandCard;
    }

    /**
     * @return the layout that places the widgets
     */
    public @NotNull HudLayout getHudLayout() {
        return this.hudLayout;
    }

    /**
     * Sets the layout that places the widgets from the next {@link #layOut} on, and gives the command card the layout's grid at once.
     *
     * @param hudLayout the layout
     */
    public void setHudLayout(@NotNull HudLayout hudLayout) {
        this.hudLayout = hudLayout;
        this.commandCard.setGrid(hudLayout.getCommandColumns(), hudLayout.getCommandRows());
    }

    /**
     * @return the panel the queue region hosts, or {@code null} for none
     */
    public @Nullable Widget getQueuePanel() {
        return this.queuePanel;
    }

    /**
     * Hosts a panel in the queue region, for example the queue of the selected producer; the layout gives the region its room while the panel is
     * visible ({@link Widget#isVisible}), as wide as the theme's {@link HudStyles#QUEUE_PANEL_WIDTH} at most.
     *
     * @param panel the panel, or {@code null} to leave the region empty
     */
    public void setQueuePanel(@Nullable Widget panel) {
        this.queueRegion.removeAll();
        this.queuePanel = panel;

        if (panel != null) {
            this.queueRegion.add(panel);
        }
    }

    /**
     * @return {@code true} if the command card takes room (a session with a local player), {@code false} otherwise (a replay or an observer)
     */
    public boolean isCommanding() {
        return this.commanding;
    }

    /**
     * Sets whether the command card takes room: a session without local player issues nothing.
     *
     * @param commanding whether the command card takes room
     */
    public void setCommanding(boolean commanding) {
        this.commanding = commanding;
    }

    /**
     * @return the first logical row of the screen the world shows free of the HUD, from the last layout
     */
    public float getViewTop() {
        return this.viewTop;
    }

    /**
     * @return the logical row below the last row of the screen the world shows free of the HUD, from the last layout
     */
    public float getViewBottom() {
        return this.viewBottom;
    }

    /**
     * Sets the rows of the screen the world shows free of the HUD: the layout calls it, and the minimap outlines the camera's free rows.
     *
     * @param viewTop    the first free logical row
     * @param viewBottom the logical row below the last free row
     */
    public void setViewArea(float viewTop, float viewBottom) {
        this.viewTop    = viewTop;
        this.viewBottom = viewBottom;
    }


    /**
     * Lays the HUD out on a screen: makes the layer as large as the screen and lets the layout place the widgets.
     *
     * @param width  the logical width of the screen
     * @param height the logical height of the screen
     */
    public void layOut(float width, float height) {
        this.setBounds(0, 0, width, height);
        this.hudLayout.layOut(this, width, height);
    }
}
