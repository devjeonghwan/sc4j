package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextCutUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Icon;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.fogofwarlabs.sc4j.engine.client.view.CombatView;
import org.fogofwarlabs.sc4j.engine.client.view.ConstructionView;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.ResearchView;
import org.fogofwarlabs.sc4j.engine.client.view.ResourceView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Shows the selected units in a HUD rectangle: the engine default selection panel. One selected unit shows its type name across the top, its portrait
 * below it at the left, and at the right, from the facets of its view, its hit points as text and a bar, each damage layer as its name and points and
 * a bar, its armour, its weapon damage with the unit's kill count ({@link UnitFacets#COMBAT}) and, while it stands under construction or researches,
 * the progress as text and a bar ({@link UnitFacets#CONSTRUCTION}, {@link UnitFacets#RESEARCH}); a unit without hit points (such as a resource
 * container that cannot be attacked) shows no stats. Beside the stats when the panel is wide enough, else under them, follows what the unit does: its
 * current order's text from the {@link OrderTexts} ({@link #setOrderTexts}), with the type name of the order's target unit when the text names it,
 * and the resources it carries ({@code Carrying 8 Gold}) or, for a resource container, holds ({@code 1500 Gold}, {@link UnitFacets#RESOURCES}).
 * Several show grouped by unit type, the types in the order of their first selected unit and each type's units in selection order. When the panel
 * holds every unit as a card, a portrait at least as large as a cell with a column of texts beside it at least {@value #CARD_TEXT_WIDTH} logical
 * units wide, each unit shows as a card in the fewest rows that fit: its portrait as high as the row and beside it its unit type's name, its hit
 * point bar, its hit points and its current order, as many as the row's height holds, each text cut at the card's edge ({@link TextCutUtils}).
 * Otherwise the units show as a grid of cells, each with the unit's portrait in its owner's team colour and its hit point bar; the cells take the
 * theme's slot size ({@link HudStyles#SLOT_SIZE}), smaller when the selection needs more cells than the panel holds at that size, and the hovered
 * cell shows a {@link Tooltip} over the panel's top edge with its unit type's name and hit points. Hit point bars take the colour of their share
 * ({@link StatusBar#findHitPointColor}). A left press on a cell or card selects that unit alone, with Shift held it removes the unit from the
 * selection.
 * <p>
 * With nothing selected the panel shows the forces of its player ({@link #setOverviewPlayer}, by default the local player): one cell or card per unit
 * type the player owns, in the order of the type's first unit in the game, with the type's portrait and the number of the player's units of it (on a
 * card under the type's name; on a cell at its lower right, the hovered cell's tooltip naming the type); a left press on one selects the player's
 * units of that type, up to the selection's capacity.
 * <p>
 * Its look is the theme's {@link #SKIN}; the plain skin draws what this description says, the engine texts in the theme's locale ({@link
 * HudStyles#LOCALE}). The plain skin draws in the theme's {@link HudStyles#SELECTION_PANEL} box, the cells as the theme's {@link
 * HudStyles#SELECTION_SLOT} slots (team colour squares without a slot box), and portraits from the theme's icon catalog ({@link HudStyles#ICONS},
 * {@link HudIcons#PORTRAIT}). Positions are positions of its layer, which for the HUD is the screen. The portrait of one unit takes at most a third
 * of the panel's width; the texts and bars of one unit take at most 240 logical units across, however wide the panel is, and everything is cut at the
 * panel's edge.
 */
public final class SelectionPanel extends Widget {
    /**
     * The skin of the selection panel: what it draws for the selection (portraits, stats, cards and cells) and for the overview.
     */
    public static final @NotNull StyleKey<WidgetSkin<SelectionPanel>> SKIN = StyleKey.of("hud-selection-panel-skin", SelectionPanel::drawPlain);
    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int STAT_COLOR = 0xC8D2DCFF;
    private static final int PROGRESS_COLOR = 0xE0B040FF;
    private static final int ACTIVITY_COLOR = 0xF0DC96FF;
    private static final int CELL_ALPHA = 0xC0;
    private static final float PADDING = 6;
    private static final float CELL_GAP = 4;
    private static final float SMALLEST_CELL = 16;
    private static final float PORTRAIT_INSET = 2;
    private static final float BAR_HEIGHT = 6;
    private static final float CELL_BAR_HEIGHT = 4;
    private static final float LINE_GAP = 2;
    private static final float DETAILS_WIDTH = 240;
    private static final float PORTRAIT_SHARE = 3;
    /**
     * The least room right of the stats in logical units that takes the activity lines beside the stats instead of under them.
     */
    private static final float ACTIVITY_WIDTH = 160;
    /**
     * The least width in logical units of the texts beside a card's portrait.
     */
    private static final float CARD_TEXT_WIDTH = 120;
    private static final float PERCENT = 100;
    /**
     * The count of a cell that shows one selected unit rather than a unit type of the overview.
     */
    private static final int NO_COUNT = -1;
    private static final int OVERVIEW_TYPES = 16;

    /**
     * Draws a selection panel in the engine's plain look.
     */
    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull SelectionPanel panel, float x, float y) {
        panel.drawContent(canvas, theme, x, y);
    }

    private static int getHitPoints(@NotNull UnitView unitView) {
        CombatView combat = unitView.find(UnitFacets.COMBAT);

        return combat != null ? combat.getHitPoints() : 0;
    }

    private static int getMaximumHitPoints(@NotNull UnitView unitView) {
        CombatView combat = unitView.find(UnitFacets.COMBAT);

        return combat != null ? combat.getMaximumHitPoints() : 0;
    }

    private final @NotNull GameView view;
    private final @NotNull OrderedSelection selection;
    private final @NotNull Font font;
    private final @NotNull ContentNames names;
    private final @NotNull StringBuilder text;
    private final @NotNull Tooltip tooltip;
    private final @NotNull List<@NotNull Unit> cells;

    private final @NotNull List<@NotNull Unit> overview;
    private final @NotNull List<@NotNull Unit> overviewSelection;
    private int @NotNull [] overviewCounts;

    private @Nullable OrderTexts orderTexts;
    private @Nullable Player overviewPlayer;

    private @NotNull StatusBar statusBar;
    private float pointerX;
    private float pointerY;

    private float cellSize;
    private float cellWidth;
    private int columnCount;

    /**
     * Creates a {@link SelectionPanel} instance without order texts.
     *
     * @param view      the game view
     * @param selection the local player's selection
     * @param font      the font of the texts
     * @param names     the shown names of the content
     */
    public SelectionPanel(@NotNull GameView view, @NotNull OrderedSelection selection, @NotNull Font font, @NotNull ContentNames names) {
        this.view      = view;
        this.selection = selection;
        this.font      = font;
        this.names     = names;
        this.text      = new StringBuilder();
        this.tooltip   = new Tooltip(font);
        this.cells     = new ArrayList<>();

        this.overview          = new ArrayList<>();
        this.overviewSelection = new ArrayList<>();
        this.overviewCounts    = new int[OVERVIEW_TYPES];

        this.orderTexts     = null;
        this.overviewPlayer = null;

        this.statusBar = StatusBar.DEFAULT;
        this.pointerX  = -1;
        this.pointerY  = -1;

        this.cellSize    = 0;
        this.cellWidth   = 0;
        this.columnCount = 1;
    }

    /**
     * @return the game view the panel shows
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * @return the local player's selection the panel shows
     */
    public @NotNull OrderedSelection getSelection() {
        return this.selection;
    }

    /**
     * @return the texts of the current orders, or {@code null} if the panel shows no order
     */
    public @Nullable OrderTexts getOrderTexts() {
        return this.orderTexts;
    }

    /**
     * Sets the texts of the current order of one selected unit.
     *
     * @param orderTexts the order texts, or {@code null} to show no order
     */
    public void setOrderTexts(@Nullable OrderTexts orderTexts) {
        this.orderTexts = orderTexts;
    }

    /**
     * @return the player whose forces the panel shows while nothing is selected, or {@code null} for the local player
     */
    public @Nullable Player getOverviewPlayer() {
        return this.overviewPlayer;
    }

    /**
     * Sets the player whose forces the panel shows while nothing is selected, for example the viewed player of a replay.
     *
     * @param player the player, or {@code null} for the local player
     */
    public void setOverviewPlayer(@Nullable Player player) {
        this.overviewPlayer = player;
    }

    /**
     * Returns the selected unit of the cell under a framebuffer position.
     *
     * @param pointerX the framebuffer column
     * @param pointerY the framebuffer row
     * @return the unit, or {@code null} if the position shows no cell or card (or one unit is selected)
     */
    public @Nullable Unit findUnitAt(float pointerX, float pointerY) {
        List<Unit> units = this.arrangeCells();

        return units.size() > 1 ? this.findCellAt(units, pointerX, pointerY) : null;
    }

    /**
     * Returns the unit of the cell under a framebuffer position among the panel's cells laid out for their number.
     */
    private @Nullable Unit findCellAt(@NotNull List<@NotNull Unit> units, float pointerX, float pointerY) {
        if (units.isEmpty() || !this.isAt(pointerX, pointerY)) {
            return null;
        }

        this.layOutCells(units.size());

        float pitchX = this.cellWidth + CELL_GAP;
        float pitchY = this.cellSize + CELL_GAP;
        int columns = this.columnCount;
        int column = (int) Math.floor((pointerX - this.getLeft() - PADDING) / pitchX);
        int row = (int) Math.floor((pointerY - this.getTop() - PADDING) / pitchY);

        if (column < 0 || column >= columns || row < 0 || pointerX - this.getLeft() - PADDING - column * pitchX >= this.cellWidth ||
            pointerY - this.getTop() - PADDING - row * pitchY >= this.cellSize) {
            return null;
        }

        int index = row * columns + column;

        return index < units.size() ? units.get(index) : null;
    }

    /**
     * Draws the widget itself through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }

    /**
     * Draws the plain look: the background and the one unit's details, the cards or the cells (the overview of the player's forces while nothing
     * is selected), then the tooltip of the hovered cell.
     */
    private void drawContent(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        this.statusBar = theme.get(HudStyles.STATUS_BAR);

        theme.get(HudStyles.SELECTION_PANEL).draw(canvas, x, y, this.getWidth(), this.getHeight());

        List<Unit> units = this.selection.getUnits();

        if (units.isEmpty()) {
            this.drawOverview(canvas);

            return;
        }

        canvas.setClip((int) this.getLeft(), (int) this.getTop(), (int) this.getWidth(), (int) this.getHeight());

        if (units.size() == 1) {
            this.drawDetails(canvas, this.view.getUnitView(units.getFirst()), theme.get(HudStyles.LOCALE));
        } else {
            this.drawCells(canvas, this.arrangeCells(), null);
        }

        canvas.setClip(0, 0, -1, -1);

        Unit hovered = this.isHovered() ? this.findUnitAt(this.pointerX, this.pointerY) : null;

        if (hovered != null && this.cellWidth == this.cellSize) {
            this.drawTooltip(canvas, this.view.getUnitView(hovered));
        }
    }

    /**
     * Draws the overview of the player's forces while nothing is selected, then the tooltip of a hovered cell: the unit type's name and the number
     * of the player's units of it.
     */
    private void drawOverview(@NotNull Canvas canvas) {
        List<Unit> types = this.collectOverview();

        if (types.isEmpty()) {
            return;
        }

        canvas.setClip((int) this.getLeft(), (int) this.getTop(), (int) this.getWidth(), (int) this.getHeight());
        this.drawCells(canvas, types, this.overviewCounts);
        canvas.setClip(0, 0, -1, -1);

        Unit hovered = this.isHovered() ? this.findCellAt(types, this.pointerX, this.pointerY) : null;
        UnitType type = hovered != null ? this.view.getUnitView(hovered).getType() : null;

        if (type != null && this.cellWidth == this.cellSize) {
            Tooltip shown = this.tooltip;

            shown.clear();
            shown.addLine(this.names.getName(type), TEXT_COLOR);
            this.text.setLength(0);
            this.text.append(this.overviewCounts[types.indexOf(hovered)]);
            shown.addLine(this.text, STAT_COLOR);
            shown.draw(canvas, this.getTheme(), this.pointerX, this.getTop());
        }
    }

    /**
     * Collects the overview of the player's forces: the first unit of each unit type the player owns, in the order of the game's units, and in
     * {@link #overviewCounts} the number of the player's units of each.
     *
     * @return the first unit of each type, a list the panel reuses; empty without player
     */
    private @NotNull List<@NotNull Unit> collectOverview() {
        Player player = this.overviewPlayer != null ? this.overviewPlayer : this.view.getLocalPlayer();
        List<Unit> types = this.overview;

        types.clear();

        if (player == null) {
            return types;
        }

        List<Unit> units = this.view.getUnits();

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            UnitView unitView = this.view.getUnitView(unit);
            UnitType type = unitView.getType();

            if (unitView.getOwner() != player || type == null) {
                continue;
            }

            int typeIndex = this.findOverviewType(type);

            if (typeIndex >= 0) {
                this.overviewCounts[typeIndex]++;
            } else {
                if (types.size() == this.overviewCounts.length) {
                    this.overviewCounts = Arrays.copyOf(this.overviewCounts, this.overviewCounts.length * 2);
                }

                this.overviewCounts[types.size()] = 1;
                types.add(unit);
            }
        }

        return types;
    }

    private int findOverviewType(@NotNull UnitType type) {
        for (int index = 0; index < this.overview.size(); index++) {
            if (this.view.getUnitView(this.overview.get(index)).getType() == type) {
                return index;
            }
        }

        return -1;
    }

    /**
     * Draws the tooltip of a hovered cell over the panel's top edge, its left side at the pointer: the unit type's name and the hit points.
     */
    private void drawTooltip(@NotNull Canvas canvas, @NotNull UnitView unitView) {
        UnitType type = unitView.getType();
        Tooltip shown = this.tooltip;

        shown.clear();

        if (type != null) {
            shown.addLine(this.names.getName(type), TEXT_COLOR);
        }

        this.text.setLength(0);
        this.text.append(getHitPoints(unitView)).append('/').append(getMaximumHitPoints(unitView));
        shown.addLine(this.text, STAT_COLOR);
        shown.draw(canvas, this.getTheme(), this.pointerX, this.getTop());
    }

    /**
     * Arranges the selected units into the panel's cells: grouped by unit type, the types in the order of their first selected unit and each
     * type's units in selection order.
     *
     * @return the units of the cells in their order, a list the panel reuses
     */
    private @NotNull List<@NotNull Unit> arrangeCells() {
        List<Unit> units = this.selection.getUnits();
        List<Unit> arranged = this.cells;

        arranged.clear();

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);

            if (arranged.contains(unit)) {
                continue;
            }

            UnitType type = this.view.getUnitView(unit).getType();

            for (int other = index; other < units.size(); other++) {
                Unit candidate = units.get(other);

                if (candidate == unit || this.view.getUnitView(candidate).getType() == type && !arranged.contains(candidate)) {
                    arranged.add(candidate);
                }
            }
        }

        return arranged;
    }

    /**
     * Lays the cells out for a number of selected units: cards in the fewest rows in which every unit gets a card whose portrait is at least the
     * cell size and whose texts get at least {@value #CARD_TEXT_WIDTH} logical units, else square cells of {@link #getCellSize}.
     */
    private void layOutCells(int count) {
        float size = this.getCellSize(count);
        float innerWidth = this.getWidth() - 2 * PADDING;
        float innerHeight = this.getHeight() - 2 * PADDING;

        this.cellSize    = size;
        this.cellWidth   = size;
        this.columnCount = this.getColumnCount(size);

        for (int rows = 1; rows <= count; rows++) {
            float height = (innerHeight - (rows - 1) * CELL_GAP) / rows;

            if (height < size) {
                return;
            }

            int columns = (count + rows - 1) / rows;
            float width = Math.min((innerWidth - (columns - 1) * CELL_GAP) / columns, height + PADDING + DETAILS_WIDTH);

            if (width - height - PADDING >= CARD_TEXT_WIDTH) {
                this.cellSize    = height;
                this.cellWidth   = width;
                this.columnCount = columns;

                return;
            }
        }
    }

    /**
     * Draws the cells or cards of units: selected units with their hit points and orders, or with counts the overview's unit types.
     */
    private void drawCells(@NotNull Canvas canvas, @NotNull List<@NotNull Unit> units, int @Nullable [] counts) {
        this.layOutCells(units.size());

        float cellSize = this.cellSize;
        float cellWidth = this.cellWidth;
        float pitchX = cellWidth + CELL_GAP;
        float pitchY = cellSize + CELL_GAP;
        int columns = this.columnCount;

        for (int index = 0; index < units.size(); index++) {
            UnitView unitView = this.view.getUnitView(units.get(index));
            float x = this.getLeft() + PADDING + index % columns * pitchX;
            float y = this.getTop() + PADDING + (float) (index / columns) * pitchY;

            if (y + cellSize > this.getTop() + this.getHeight()) {
                break;
            }

            int count = counts != null ? counts[index] : NO_COUNT;

            this.drawSlot(canvas, unitView, x, y, cellSize);

            if (cellWidth > cellSize) {
                this.drawCardTexts(canvas, unitView, count, x + cellSize + PADDING, y, cellWidth - cellSize - PADDING, y + cellSize);
            } else if (count != NO_COUNT) {
                this.text.setLength(0);
                this.text.append(count);
                this.font.draw(canvas, this.text, x + cellSize - PORTRAIT_INSET - this.font.measure(this.text),
                               y + cellSize - PORTRAIT_INSET - this.font.getLineHeight(), TEXT_COLOR);
            } else {
                int hitPoints = getHitPoints(unitView);
                int maximumHitPoints = getMaximumHitPoints(unitView);

                this.statusBar.draw(canvas, x, y + cellSize - CELL_BAR_HEIGHT, cellSize, CELL_BAR_HEIGHT, hitPoints, maximumHitPoints,
                                    this.statusBar.findHitPointColor(hitPoints, maximumHitPoints), this.statusBar.getEmptyColor());
            }
        }
    }

    /**
     * Draws the texts of a card beside its portrait from the top down, as many as fit above the card's bottom: the unit type's name, then for an
     * overview's unit type the number of the player's units of it, else the hit point bar, the hit points and the current order, each text cut
     * at the card's edge.
     */
    private void drawCardTexts(@NotNull Canvas canvas, @NotNull UnitView unitView, int count, float x, float y, float width, float bottom) {
        UnitType type = unitView.getType();
        int hitPoints = getHitPoints(unitView);
        int maximumHitPoints = getMaximumHitPoints(unitView);
        float lineHeight = this.font.getLineHeight() + LINE_GAP;
        float lineY = y;

        if (type != null) {
            this.text.setLength(0);
            this.text.append(this.names.getName(type));
            TextCutUtils.cut(this.font, this.text, width);
            this.font.draw(canvas, this.text, x, lineY, TEXT_COLOR);
            lineY += lineHeight;
        }

        if (count != NO_COUNT) {
            if (lineY + this.font.getLineHeight() <= bottom) {
                this.text.setLength(0);
                this.text.append(count);
                this.font.draw(canvas, this.text, x, lineY, STAT_COLOR);
            }

            return;
        }

        if (maximumHitPoints > 0 && lineY + BAR_HEIGHT <= bottom) {
            this.statusBar.draw(canvas, x, lineY, width, BAR_HEIGHT, hitPoints, maximumHitPoints,
                                this.statusBar.findHitPointColor(hitPoints, maximumHitPoints), this.statusBar.getEmptyColor());
            lineY += BAR_HEIGHT + LINE_GAP;

            if (lineY + this.font.getLineHeight() <= bottom) {
                this.text.setLength(0);
                this.text.append(hitPoints).append('/').append(maximumHitPoints);
                this.font.draw(canvas, this.text, x, lineY, STAT_COLOR);
                lineY += lineHeight;
            }
        }

        if (lineY + this.font.getLineHeight() <= bottom && this.appendOrderText(unitView)) {
            TextCutUtils.cut(this.font, this.text, width);
            this.font.draw(canvas, this.text, x, lineY, ACTIVITY_COLOR);
        }
    }

    /**
     * Draws the slot of a unit: the theme's slot, or without one a square in the owner's team colour, and over it the unit type's portrait in
     * the owner's team colour when the icon catalog has one.
     */
    private void drawSlot(@NotNull Canvas canvas, @NotNull UnitView unitView, float x, float y, float size) {
        BoxStyle slot = this.getTheme().find(HudStyles.SELECTION_SLOT);
        Player owner = unitView.getOwner();
        UnitType type = unitView.getType();
        Icon portrait = type != null ? this.getTheme().get(HudStyles.ICONS).find(HudIcons.PORTRAIT, type) : null;
        int teamColor = owner != null ? this.view.getPlayerView(owner).getColor() : PictureRenderer.NO_TEAM_COLOR;

        if (slot != null) {
            slot.draw(canvas, x, y, size, size);
        } else if (owner != null) {
            canvas.fillRectangle(x, y, size, size, teamColor << Byte.SIZE | CELL_ALPHA);
        }

        if (portrait != null) {
            portrait.draw(canvas, x + PORTRAIT_INSET, y + PORTRAIT_INSET, size - 2 * PORTRAIT_INSET, size - 2 * PORTRAIT_INSET, teamColor,
                          PictureRenderer.OPAQUE_WHITE);
        }
    }

    /**
     * Draws the details of one unit: the name across the top, the portrait below it at the left and the stats at its right.
     */
    private void drawDetails(@NotNull Canvas canvas, @NotNull UnitView unitView, @NotNull Locale locale) {
        UnitType type = unitView.getType();
        CombatView combat = unitView.find(UnitFacets.COMBAT);
        float lineHeight = this.font.getLineHeight() + LINE_GAP;
        float x = this.getLeft() + PADDING;
        float y = this.getTop() + PADDING;
        float right = this.getLeft() + this.getWidth() - PADDING;

        if (type != null) {
            this.font.draw(canvas, this.names.getName(type), x, y, TEXT_COLOR);
        }

        y += lineHeight;

        if (type != null && this.getTheme().get(HudStyles.ICONS).find(HudIcons.PORTRAIT, type) != null) {
            float size = Math.max(Math.min(this.getTop() + this.getHeight() - PADDING - y, (right - x) / PORTRAIT_SHARE), 0);

            this.drawSlot(canvas, unitView, x, y, size);
            x += size + PADDING;
        }

        float width = Math.max(Math.min(right - x, DETAILS_WIDTH), 0);
        float top = y;
        int hitPoints = getHitPoints(unitView);
        int maximumHitPoints = getMaximumHitPoints(unitView);

        if (combat == null || maximumHitPoints <= 0) {
            this.drawActivity(canvas, unitView, locale, x, y);

            return;
        }

        this.text.setLength(0);
        this.text.append(hitPoints).append('/').append(maximumHitPoints);
        this.font.draw(canvas, this.text, x, y, TEXT_COLOR);
        y += this.font.getLineHeight();
        this.statusBar.draw(canvas, x, y, width, BAR_HEIGHT, hitPoints, maximumHitPoints,
                            this.statusBar.findHitPointColor(hitPoints, maximumHitPoints), this.statusBar.getEmptyColor());
        y += BAR_HEIGHT + LINE_GAP;

        for (int layer = 0; layer < combat.getDamageLayerCount(); layer++) {
            int layerPoints = combat.getDamageLayerPoints(layer);
            int maximumLayerPoints = combat.getMaximumDamageLayerPoints(layer);

            if (maximumLayerPoints <= 0) {
                continue;
            }

            this.text.setLength(0);
            this.text.append(combat.getDamageLayerName(layer)).append(' ').append(layerPoints).append('/').append(maximumLayerPoints);
            this.font.draw(canvas, this.text, x, y, TEXT_COLOR);
            y += this.font.getLineHeight();
            this.statusBar.draw(canvas, x, y, width, BAR_HEIGHT, layerPoints, maximumLayerPoints, this.statusBar.getDamageLayerColor(),
                                this.statusBar.getEmptyColor());
            y += BAR_HEIGHT + LINE_GAP;
        }

        ConstructionView construction = unitView.find(UnitFacets.CONSTRUCTION);

        if (construction != null) {
            int percent = Math.round(construction.getProgress() * PERCENT);

            this.font.draw(canvas, HudText.SELECTION_BUILDING.format(locale, percent), x, y, STAT_COLOR);
            y += this.font.getLineHeight();
            this.statusBar.drawProgress(canvas, x, y, width, BAR_HEIGHT, construction.getProgress(), PROGRESS_COLOR, this.statusBar.getEmptyColor());

            return;
        }

        this.font.draw(canvas, HudText.SELECTION_ARMOR.format(locale, combat.getArmor()), x, y, STAT_COLOR);
        y += lineHeight;

        if (combat.getWeaponDamage() > 0) {
            this.font.draw(canvas, HudText.SELECTION_DAMAGE.format(locale, combat.getWeaponDamage(), combat.getKillCount()), x, y, STAT_COLOR);
            y += lineHeight;
        }

        ResearchView research = unitView.find(UnitFacets.RESEARCH);
        ContentType researched = research != null ? research.getResearchedType() : null;

        if (research != null && researched != null) {
            int percent = Math.round(research.getProgress() * PERCENT);

            this.font.draw(canvas, HudText.SELECTION_RESEARCH.format(locale, this.names.getName(researched), percent), x, y, STAT_COLOR);
            y += this.font.getLineHeight();
            this.statusBar.drawProgress(canvas, x, y, width, BAR_HEIGHT, research.getProgress(), PROGRESS_COLOR, this.statusBar.getEmptyColor());
            y += BAR_HEIGHT + LINE_GAP;
        }

        float besideX = x + width + 2 * PADDING;

        if (right - besideX >= ACTIVITY_WIDTH) {
            this.drawActivity(canvas, unitView, locale, besideX, top);
        } else {
            this.drawActivity(canvas, unitView, locale, x, y);
        }
    }

    /**
     * Draws what one unit does from a position down: its current order's text, then the resources it carries or holds.
     */
    private void drawActivity(@NotNull Canvas canvas, @NotNull UnitView unitView, @NotNull Locale locale, float x, float y) {
        ResourceView resources = unitView.find(UnitFacets.RESOURCES);
        ResourceKind carriedKind = resources != null ? resources.getCarriedKind() : null;
        ResourceKind heldKind = resources != null ? resources.getHeldKind() : null;
        float lineY = y;

        if (this.appendOrderText(unitView)) {
            this.font.draw(canvas, this.text, x, lineY, ACTIVITY_COLOR);
            lineY += this.font.getLineHeight() + LINE_GAP;
        }

        if (resources == null) {
            return;
        }

        if (carriedKind != null && resources.getCarriedAmount() > 0) {
            this.font.draw(canvas, HudText.SELECTION_CARRYING.format(locale, resources.getCarriedAmount(), this.names.getName(carriedKind)), x, lineY,
                           STAT_COLOR);
        } else if (heldKind != null && resources.getHeldAmount() > 0) {
            this.font.draw(canvas, HudText.SELECTION_HOLDING.format(locale, resources.getHeldAmount(), this.names.getName(heldKind)), x, lineY,
                           STAT_COLOR);
        }
    }

    /**
     * Puts the text of a unit's current order into the panel's text: the order's text from the {@link OrderTexts}, followed by the type name of
     * the order's target unit when the text names it.
     *
     * @return {@code true} if the unit's order has a text, {@code false} otherwise (the panel's text is then unchanged)
     */
    private boolean appendOrderText(@NotNull UnitView unitView) {
        OrderTexts texts = this.orderTexts;
        OrderType orderType = unitView.getOrderType();
        String orderText = texts != null ? texts.findText(orderType) : null;

        if (texts == null || orderType == null || orderText == null) {
            return false;
        }

        Unit target = unitView.getOrderTarget();
        UnitType targetType = target != null && texts.isTargetNamed(orderType) ? this.view.getUnitView(target).getType() : null;

        this.text.setLength(0);
        this.text.append(orderText);

        if (targetType != null) {
            this.text.append(' ').append(this.names.getName(targetType));
        }

        return true;
    }

    /**
     * @return {@code true} always: every press on the panel belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }

    /**
     * @return {@code true} always: a left press selects
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * Called when the pointer moves over the widget: remembers the pointer for the hovered cell.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    @Override
    protected void onPointerMoved(float x, float y) {
        this.pointerX = x + this.getLeft();
        this.pointerY = y + this.getTop();
    }

    /**
     * Called when a left press goes to the widget: a press on a cell or card selects its unit alone, or removes it with Shift held; while
     * nothing is selected a press on a unit type of the overview selects the player's units of it.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the press activates nothing
     */
    @Override
    protected boolean onPressed(float x, float y) {
        UiLayer layer = this.getLayer();
        float pressX = x + this.getLeft();
        float pressY = y + this.getTop();
        boolean shift = layer != null && (layer.getModifiers() & KeyModifier.SHIFT.getMask()) != 0;

        if (this.selection.isEmpty()) {
            Unit first = this.findCellAt(this.collectOverview(), pressX, pressY);

            if (first != null) {
                this.selectType(first);

                return false;
            }
        }

        Unit unit = this.findUnitAt(pressX, pressY);

        if (unit == null) {
            return false;
        }

        if (shift) {
            this.selection.remove(unit);
        } else {
            this.selection.select(unit);
        }

        return false;
    }

    /**
     * Called when the press of the widget is released on it: the press selected already.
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
     * Selects the units of a unit's owner and type in the order of the game's units, up to the selection's capacity.
     */
    private void selectType(@NotNull Unit first) {
        UnitView firstView = this.view.getUnitView(first);
        List<Unit> units = this.view.getUnits();
        List<Unit> selected = this.overviewSelection;

        selected.clear();

        for (int index = 0; index < units.size(); index++) {
            UnitView unitView = this.view.getUnitView(units.get(index));

            if (unitView.getOwner() == firstView.getOwner() && unitView.getType() == firstView.getType()) {
                selected.add(units.get(index));
            }
        }

        this.selection.select(selected);
    }

    /**
     * Returns the side of a cell for a number of selected units: the theme's slot size if the panel holds that many cells of it, else the
     * largest size, at least {@value #SMALLEST_CELL}, at which it holds them.
     */
    private float getCellSize(int count) {
        float size = this.getTheme().getSize(HudStyles.SLOT_SIZE);

        while (size > SMALLEST_CELL && this.getColumnCount(size) * this.getRowCount(size) < count) {
            size--;
        }

        return size;
    }

    private int getColumnCount(float cellSize) {
        return Math.max((int) ((this.getWidth() - 2 * PADDING + CELL_GAP) / (cellSize + CELL_GAP)), 1);
    }

    private int getRowCount(float cellSize) {
        return Math.max((int) ((this.getHeight() - 2 * PADDING + CELL_GAP) / (cellSize + CELL_GAP)), 1);
    }
}
