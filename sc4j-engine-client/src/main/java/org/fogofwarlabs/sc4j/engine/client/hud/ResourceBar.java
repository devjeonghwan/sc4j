package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Icon;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * Shows the local player's resources in a HUD rectangle: the engine default resource bar. From the right edge leftwards it draws each capacity kind
 * as {@code used/provided} and then each resource kind as {@code name amount}, in the game's order of the kinds, in the theme's {@link
 * HudStyles#RESOURCE_BAR} box; the mod names the kinds. Where the theme's icon catalog ({@link HudStyles#ICONS}) has an icon of a capacity kind or of
 * a resource kind ({@link HudIcons#CAPACITY}, {@link HudIcons#RESOURCE}), the icon stands before the numbers instead of the name; a faction's theme
 * holds its faction's icons. A session without local player (a replay or an observer) shows the entries of the viewed player
 * ({@link #setViewedPlayer}), with that player's name in its team colour at the left edge; without one the bar is empty.
 */
public final class ResourceBar extends Widget {
    private static final float PADDING = 6;
    private static final float ENTRY_GAP = 16;
    private static final float ICON_INSET = 2;
    private static final float ICON_GAP = 4;
    private static final int OPAQUE_ALPHA = 0xFF;

    private final @NotNull GameView view;
    private final @NotNull Font font;
    private final @NotNull Function<ResourceKind, String> resourceNames;
    private final @NotNull Function<CapacityKind, String> capacityNames;

    private final @NotNull StringBuilder text;

    private @Nullable Player viewedPlayer;
    private @NotNull String viewedName;

    /**
     * Creates a {@link ResourceBar} instance.
     *
     * @param view          the game view
     * @param font          the font of the entries
     * @param resourceNames the shown name of each resource kind
     * @param capacityNames the shown name of each capacity kind
     */
    public ResourceBar(@NotNull GameView view, @NotNull Font font,
                       @NotNull Function<ResourceKind, String> resourceNames,
                       @NotNull Function<CapacityKind, String> capacityNames) {
        this.view          = view;
        this.font          = font;
        this.resourceNames = resourceNames;
        this.capacityNames = capacityNames;

        this.text = new StringBuilder();

        this.viewedPlayer = null;
        this.viewedName   = "";
    }

    /**
     * @return the player whose entries a session without local player shows, or {@code null} for none
     */
    public @Nullable Player getViewedPlayer() {
        return this.viewedPlayer;
    }

    /**
     * Sets the player whose entries a session without local player shows, for example the player a replay's viewer follows.
     *
     * @param player the player, or {@code null} for an empty bar
     * @param name   the player's shown name, drawn at the bar's left edge
     */
    public void setViewedPlayer(@Nullable Player player, @NotNull String name) {
        this.viewedPlayer = player;
        this.viewedName   = name;
    }

    /**
     * @return {@code true} always: every press on the bar belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }


    /**
     * Draws the widget itself: the background and the entries of the local player, or of the viewed player with its name.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        int color = theme.getColor(HudStyles.TEXT_COLOR);
        IconCatalog icons = theme.get(HudStyles.ICONS);

        theme.get(HudStyles.RESOURCE_BAR).draw(canvas, x, y, this.getWidth(), this.getHeight());

        Player localPlayer = this.view.getLocalPlayer();
        Player player = localPlayer != null ? localPlayer : this.viewedPlayer;

        if (player == null) {
            return;
        }

        float textY = y + (this.getHeight() - this.font.getLineHeight()) / 2;

        if (localPlayer == null) {
            this.font.draw(canvas, this.viewedName, x + PADDING, textY, this.view.getTeamColor(player) << Byte.SIZE | OPAQUE_ALPHA);
        }

        float right = x + this.getWidth() - PADDING;
        List<CapacityKind> capacities = this.view.getCapacityKinds();

        for (int index = capacities.size() - 1; index >= 0; index--) {
            CapacityKind kind = capacities.get(index);
            Icon icon = icons.find(HudIcons.CAPACITY, kind);

            this.text.setLength(0);

            if (icon == null) {
                this.text.append(this.capacityNames.apply(kind)).append(' ');
            }

            this.text.append(this.view.getCapacityUsed(player, kind)).append('/').append(this.view.getCapacityProvided(player, kind));
            right = this.drawEntry(canvas, right, y, textY, icon, color);
        }

        List<ResourceKind> kinds = this.view.getResourceKinds();

        for (int index = kinds.size() - 1; index >= 0; index--) {
            ResourceKind kind = kinds.get(index);
            Icon icon = icons.find(HudIcons.RESOURCE, kind);

            this.text.setLength(0);

            if (icon == null) {
                this.text.append(this.resourceNames.apply(kind)).append(' ');
            }

            this.text.append(this.view.getResourceAmount(player, kind));
            right = this.drawEntry(canvas, right, y, textY, icon, color);
        }
    }

    /**
     * Draws {@link #text} ending at a right edge, after its icon if it has one: a square of the bar's height less the inset at both sides.
     *
     * @param canvas the canvas
     * @param right  the right edge of the entry
     * @param top    the top edge of the bar on the canvas
     * @param textY  the top of the text line
     * @param icon   the icon of the entry, or {@code null} for none
     * @param color  the packed text colour
     * @return the right edge of the next entry to the left
     */
    private float drawEntry(@NotNull Canvas canvas, float right, float top, float textY, @Nullable Icon icon, int color) {
        float left = right - this.font.measure(this.text);

        this.font.draw(canvas, this.text, left, textY, color);

        if (icon != null) {
            float iconSize = Math.max(this.getHeight() - 2 * ICON_INSET, 0);

            left -= ICON_GAP + iconSize;
            icon.draw(canvas, left, top + ICON_INSET, iconSize, iconSize, PictureRenderer.NO_TEAM_COLOR, PictureRenderer.OPAQUE_WHITE);
        }

        return left - ENTRY_GAP;
    }
}
