package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Places the HUD in the engine's arrangement: the engine default {@link HudLayout}. The {@link ResourceBar} runs along the top at
 * {@link #RESOURCE_BAR_HEIGHT}; the console runs along the bottom: its plate ({@link ConsolePlate}) over the whole width at {@link #PANEL_HEIGHT},
 * or at {@link #CONSOLE_HEIGHT_SHARE} of a lower screen ({@link #getConsoleHeight}), and on it, in sections apart by {@link #SECTION_GAP}, the
 * {@link Minimap} at the left (as high as the console's inside and as wide as the map's projected aspect asks, a square from above, at most
 * {@link #MINIMAP_WIDTH_SHARE} of the width, so the map shows undistorted), the {@link CommandCard} at the right in a grid of
 * {@link #COMMAND_COLUMNS} by {@link #COMMAND_ROWS} (at most {@link #COMMAND_CARD_WIDTH} wide and a third of the room right of the minimap; no room
 * while the HUD does not command, a replay), and between them the {@link SelectionPanel} and the queue region, which takes up to the theme's
 * {@link HudStyles#QUEUE_PANEL_WIDTH} (at most half the room) while its panel is visible, else the selection panel takes the whole room. The world
 * shows free between the resource bar and the console.
 */
public final class StandardHudLayout implements HudLayout {
    /**
     * The height of the resource bar in logical units.
     */
    public static final int RESOURCE_BAR_HEIGHT = 24;
    /**
     * The height of the bottom console in logical units on a screen of at least {@code PANEL_HEIGHT / CONSOLE_HEIGHT_SHARE} logical rows.
     */
    public static final int PANEL_HEIGHT = 160;
    /**
     * The largest part of the screen's logical height the console takes, so that the world view keeps the rest on a low screen.
     */
    public static final float CONSOLE_HEIGHT_SHARE = 0.3f;
    /**
     * The gap between the console's sections and between a section and the console's edge, in logical units.
     */
    public static final int SECTION_GAP = 6;
    /**
     * The largest share of the console's inner width the minimap takes.
     */
    public static final float MINIMAP_WIDTH_SHARE = 0.25f;
    /**
     * The number of button columns of the command card.
     */
    public static final int COMMAND_COLUMNS = 3;
    /**
     * The number of button rows of the command card.
     */
    public static final int COMMAND_ROWS = 3;
    /**
     * The width of the command card in logical units on a wide screen.
     */
    public static final float COMMAND_CARD_WIDTH = 300;

    /**
     * The command card takes at most this part of the room right of the minimap.
     */
    private static final float COMMAND_CARD_SHARE = 3;
    /**
     * The gaps across the console with a command card: at both edges and between the minimap, the selection panel and the card.
     */
    private static final int GAPS_WITH_CARD = 4;
    /**
     * The gaps across the console without a command card: at both edges and between the minimap and the selection panel.
     */
    private static final int GAPS_WITHOUT_CARD = 3;

    /**
     * Returns the height of the bottom console on a screen: {@link #PANEL_HEIGHT}, at most {@link #CONSOLE_HEIGHT_SHARE} of the screen's
     * height, rounded to whole units.
     *
     * @param height the logical height of the screen
     * @return the console height in logical units
     */
    public static int getConsoleHeight(float height) {
        return Math.min(PANEL_HEIGHT, Math.round(height * CONSOLE_HEIGHT_SHARE));
    }


    /**
     * @return the number of button columns of the command card: {@link #COMMAND_COLUMNS}
     */
    @Override
    public int getCommandColumns() {
        return COMMAND_COLUMNS;
    }

    /**
     * @return the number of button rows of the command card: {@link #COMMAND_ROWS}
     */
    @Override
    public int getCommandRows() {
        return COMMAND_ROWS;
    }

    /**
     * Lays the HUD out on a screen.
     *
     * @param hud    the HUD layer, already as large as the screen
     * @param width  the logical width of the screen
     * @param height the logical height of the screen
     */
    @Override
    public void layOut(@NotNull HudLayer hud, float width, float height) {
        int consoleHeight = getConsoleHeight(height);
        float consoleTop = height - consoleHeight;
        float sectionTop = consoleTop + SECTION_GAP;
        float sectionHeight = consoleHeight - 2 * SECTION_GAP;
        float innerWidth = Math.max(width - 2 * SECTION_GAP, 0);
        Camera camera = hud.getMinimap().getCamera();
        float mapAspect = (camera.getBoundsRight() - camera.getBoundsLeft()) / (camera.getBoundsBottom() - camera.getBoundsTop());
        float minimapHeight = Math.min(sectionHeight, innerWidth);
        float minimapWidth = Math.min(Math.max(minimapHeight * mapAspect, minimapHeight), Math.max(innerWidth * MINIMAP_WIDTH_SHARE, minimapHeight));
        boolean commanding = hud.isCommanding();
        float cardWidth = commanding
                          ? Math.min(COMMAND_CARD_WIDTH, Math.max(width - minimapWidth - GAPS_WITH_CARD * SECTION_GAP, 0) / COMMAND_CARD_SHARE)
                          : 0;
        float room = Math.max(width - minimapWidth - cardWidth - (commanding ? GAPS_WITH_CARD : GAPS_WITHOUT_CARD) * SECTION_GAP, 0);
        float selectionLeft = minimapWidth + 2 * SECTION_GAP;
        Widget panel = hud.getQueuePanel();

        hud.setViewArea(RESOURCE_BAR_HEIGHT, consoleTop);
        hud.getResourceBar().setBounds(0, 0, width, RESOURCE_BAR_HEIGHT);
        hud.getConsolePlate().setBounds(0, consoleTop, width, consoleHeight);
        hud.getMinimap().setBounds(SECTION_GAP, sectionTop, minimapWidth, minimapHeight);
        hud.getMinimap().setViewInsets(RESOURCE_BAR_HEIGHT, consoleHeight);
        hud.getCommandCard().setBounds(width - SECTION_GAP - cardWidth, sectionTop, cardWidth, commanding ? sectionHeight : 0);

        if (panel == null || !panel.isVisible()) {
            hud.getSelectionPanel().setBounds(selectionLeft, sectionTop, room, sectionHeight);
            hud.getQueueRegion().setBounds(selectionLeft + room, sectionTop, 0, sectionHeight);
            hud.getQueueRegion().setVisible(false);

            if (panel != null) {
                panel.setBounds(0, 0, 0, sectionHeight);
            }

            return;
        }

        float queueWidth = Math.min(hud.getTheme().getSize(HudStyles.QUEUE_PANEL_WIDTH), Math.max(room - SECTION_GAP, 0) / 2);
        float selectionWidth = Math.max(room - SECTION_GAP - queueWidth, 0);

        hud.getSelectionPanel().setBounds(selectionLeft, sectionTop, selectionWidth, sectionHeight);
        hud.getQueueRegion().setBounds(selectionLeft + selectionWidth + SECTION_GAP, sectionTop, queueWidth, sectionHeight);
        hud.getQueueRegion().setVisible(true);
        panel.setBounds(0, 0, queueWidth, sectionHeight);
    }
}
