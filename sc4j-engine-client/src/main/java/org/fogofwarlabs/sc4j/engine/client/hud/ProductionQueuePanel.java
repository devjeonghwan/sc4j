package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.CancelAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandRefusal;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTranslator;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Icon;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * Shows the production queue of the one selected unit in a HUD rectangle: the engine default queue panel, hosted by the game screen's console
 * ({@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen#setQueuePanel}). It is visible while one unit of the local player is selected (any
 * unit in a replay) that has queue entries or stands under construction ({@link #isVisible}). The slots of the unit's queue capacity stand in
 * rows from the top left as toolkit {@link Button}s in the theme's {@link HudStyles#BUTTON} boxes, as many rows as give the largest square slots
 * in the panel, the block of rows and the progress bar under it centred in the panel's height; each entry shows its unit type's icon, and the
 * bar, as wide as the rows, shows the progress of the entry in progress. A front entry that waits for capacity
 * ({@link UnitView#isWaitingForCapacity}) shows unavailable over the waiting bar. A building under construction shows one slot of the same size
 * with its own type, and the bar its construction progress. The hovered filled slot shows a {@link Tooltip} with its unit type's name and, while
 * it waits, the missing capacity. A left press on a filled slot cancels it through the {@link CancelAction} ({@link #setCancelAction}): the entry,
 * or the construction. Empty slots are disabled buttons.
 * <p>
 * The panel draws no box of its own, so the box under it (the console's queue region) shows through. The icon is the theme's catalog's ({@link
 * HudStyles#ICONS}) unit icon ({@link HudIcons#UNIT}), else the unit type's portrait in the owner's team colour ({@link HudIcons#PORTRAIT}), else the
 * unit type's name. Positions are positions of its layer, which for the HUD is the screen.
 */
public final class ProductionQueuePanel extends Container {
    private static final int PROGRESS_COLOR = 0xE0B040FF;
    private static final int WAITING_BAR_COLOR = 0x802018FF;
    private static final float PADDING = 6;
    private static final float SLOT_GAP = 4;
    private static final float BAR_HEIGHT = 8;
    private static final float BAR_GAP = 4;

    private static int getFilledCount(@NotNull UnitView unit) {
        return unit.getConstructionProgress() < UnitView.COMPLETE ? 1 : unit.getQueueLength();
    }

    private static int getSlotCount(@NotNull UnitView unit) {
        return unit.getConstructionProgress() < UnitView.COMPLETE ? 1 : Math.max(unit.getQueueCapacity(), unit.getQueueLength());
    }

    /**
     * Returns the number of slots the rows are laid out for: the queue capacity, also for a building under construction, so its one slot has
     * the size of a queue slot.
     */
    private static int getLayoutCount(@NotNull UnitView unit) {
        return Math.max(Math.max(unit.getQueueCapacity(), unit.getQueueLength()), 1);
    }


    private final @NotNull GameView view;
    private final @NotNull OrderedSelection selection;
    private final @NotNull CommandTranslator translator;
    private final @NotNull Function<UnitType, String> typeNames;
    private final @NotNull Function<CapacityKind, String> capacityNames;
    private final @NotNull Tooltip tooltip;

    private @Nullable CancelAction cancelAction;

    private int columns;
    private int rows;
    private float slotSize;

    /**
     * Creates a {@link ProductionQueuePanel} instance without cancel action.
     *
     * @param view          the game view
     * @param selection     the local player's selection, whose one unit's queue the panel shows
     * @param translator    the translator the cancel action runs through
     * @param font          the font of the tooltip
     * @param typeNames     the shown name of each unit type
     * @param capacityNames the shown name of each capacity kind, for the tooltip of an entry that waits for one
     */
    public ProductionQueuePanel(@NotNull GameView view, @NotNull OrderedSelection selection, @NotNull CommandTranslator translator,
                                @NotNull Font font, @NotNull Function<UnitType, String> typeNames,
                                @NotNull Function<CapacityKind, String> capacityNames) {
        this.view          = view;
        this.selection     = selection;
        this.translator    = translator;
        this.typeNames     = typeNames;
        this.capacityNames = capacityNames;
        this.tooltip       = new Tooltip(font);

        this.cancelAction = null;

        this.columns  = 1;
        this.rows     = 1;
        this.slotSize = 0;
    }

    /**
     * @return the action a press on a slot cancels it with, or {@code null} if a press cancels nothing
     */
    public @Nullable CancelAction getCancelAction() {
        return this.cancelAction;
    }

    /**
     * Sets the action a press on a slot cancels it with, for example the command card's ({@link StandardCommandCardSource#getCancelAction}).
     *
     * @param cancelAction the action, or {@code null} if a press cancels nothing
     */
    public void setCancelAction(@Nullable CancelAction cancelAction) {
        this.cancelAction = cancelAction;
    }

    /**
     * Returns whether the panel shows a queue now: while one unit with a queue or under construction is selected ({@link #findShownUnit}).
     *
     * @return {@code true} if the panel shows a queue, {@code false} otherwise
     */
    @Override
    public boolean isVisible() {
        return super.isVisible() && this.findShownUnit() != null;
    }

    /**
     * @return {@code true} always: every press on the visible panel belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }


    /**
     * Returns the unit whose queue the panel shows.
     *
     * @return the view of the one selected unit, or {@code null} if the panel shows nothing
     */
    public @Nullable UnitView findShownUnit() {
        List<Unit> units = this.selection.getUnits();

        if (units.size() != 1) {
            return null;
        }

        UnitView unit = this.view.getUnitView(units.getFirst());
        Player player = this.view.getLocalPlayer();

        if (unit.getType() == null || player != null && unit.getOwner() != player) {
            return null;
        }

        return unit.getConstructionProgress() < UnitView.COMPLETE || unit.getQueueLength() > 0 ? unit : null;
    }

    /**
     * Returns the filled slot under a position of the layer, after laying the slots out for the shown unit.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the slot index, or {@code -1} if the position shows no filled slot
     */
    public int findSlotAt(float x, float y) {
        UnitView unit = this.findShownUnit();

        if (unit == null) {
            return -1;
        }

        boolean construction = unit.getConstructionProgress() < UnitView.COMPLETE;

        this.updateSlots(unit, construction, !construction && unit.isWaitingForCapacity());

        List<Widget> slots = this.getChildren();

        for (int slot = 0; slot < slots.size(); slot++) {
            Widget button = slots.get(slot);

            if (button.isEnabled() && button.isAt(x, y)) {
                return slot;
            }
        }

        return -1;
    }

    /**
     * Draws the widget itself: lays the slot buttons of the shown unit's queue out and fills them, draws the progress bar under them, or the
     * waiting bar while the front entry waits for capacity; the buttons draw over it, the tooltip of the hovered filled slot is the overlay.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        UnitView unit = this.findShownUnit();

        if (unit == null) {
            return;
        }

        boolean construction = unit.getConstructionProgress() < UnitView.COMPLETE;
        boolean waiting = !construction && unit.isWaitingForCapacity();

        this.updateSlots(unit, construction, waiting);

        StatusBar bar = theme.get(HudStyles.STATUS_BAR);
        float barTop = y + this.getGridTop() + this.getGridHeight() + BAR_GAP;
        int progress = construction ? unit.getConstructionProgress() : unit.getQueueProgress();

        bar.draw(canvas, x + PADDING, barTop, this.getGridWidth(), BAR_HEIGHT, progress, UnitView.COMPLETE, PROGRESS_COLOR,
                 waiting ? WAITING_BAR_COLOR : bar.getEmptyColor());
    }

    /**
     * Draws the tooltip of the hovered filled slot over the panel's top edge, its left side at the slot's left side: the unit type's name and,
     * for a front entry that waits for a capacity, the missing capacity.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        UnitView unit = this.findShownUnit();
        List<Widget> slots = this.getChildren();

        if (unit == null) {
            return;
        }

        boolean construction = unit.getConstructionProgress() < UnitView.COMPLETE;
        boolean waiting = !construction && unit.isWaitingForCapacity();

        for (int slot = 0; slot < slots.size(); slot++) {
            Widget button = slots.get(slot);

            if (!button.isHovered() || !button.isEnabled()) {
                continue;
            }

            UnitType type = construction ? unit.getType() : unit.getQueuedType(slot);
            Tooltip shown = this.tooltip;

            shown.clear();

            if (type != null) {
                shown.addLine(this.typeNames.apply(type), theme.getColor(HudStyles.TEXT_COLOR));
            }

            Player owner = unit.getOwner();
            CapacityKind missing = waiting && slot == 0 && type != null && owner != null ? this.view.findMissingCapacity(owner, type) : null;

            if (missing != null) {
                shown.addLine(CommandRefusal.ofMissingCapacity(missing).describe(this.typeNames, kind -> kind.getId().getName(), this.capacityNames),
                              theme.getColor(HudStyles.REFUSAL_COLOR));
            }

            shown.draw(canvas, theme, x + button.getX(), y);
        }
    }

    /**
     * Lays the slot buttons out for the shown unit and fills them: one button per slot, filled slots enabled with the entry's icon, portrait or
     * name, empty slots disabled, a front entry that waits for capacity unavailable.
     */
    private void updateSlots(@NotNull UnitView unit, boolean construction, boolean waiting) {
        int filled = getFilledCount(unit);
        int count = getSlotCount(unit);
        Player owner = unit.getOwner();
        IconCatalog icons = this.getTheme().get(HudStyles.ICONS);

        this.layOut(getLayoutCount(unit));

        while (this.getChildren().size() > count) {
            this.remove(this.getChildren().getLast());
        }

        while (this.getChildren().size() < count) {
            this.add(this.createSlot(this.getChildren().size()));
        }

        for (int slot = 0; slot < count; slot++) {
            Button button = (Button) this.getChildren().get(slot);
            UnitType type = slot < filled ? (construction ? unit.getType() : unit.getQueuedType(slot)) : null;
            Icon icon = type != null ? icons.find(HudIcons.UNIT, type) : null;
            Icon portrait = type != null && icon == null ? icons.find(HudIcons.PORTRAIT, type) : null;

            button.setBounds(this.getSlotX(slot), this.getGridTop() + (float) (slot / this.columns) * (this.slotSize + SLOT_GAP),
                             this.slotSize, this.slotSize);
            button.setEnabled(slot < filled);
            button.setAvailable(!(waiting && slot == 0));
            button.setIcon(icon != null ? icon : portrait);
            button.setIconTeamColor(portrait != null && owner != null ? this.view.getTeamColor(owner) : PictureRenderer.NO_TEAM_COLOR);
            button.setText(type != null ? this.typeNames.apply(type) : "");
        }
    }

    private @NotNull Button createSlot(int slot) {
        Button button = new Button("");

        button.setStyleKey(HudStyles.BUTTON);
        button.setPressActivated(true);
        button.setListener((pressed, modifiers) -> this.cancelSlot(slot));

        return button;
    }

    private void cancelSlot(int slot) {
        UnitView unit = this.findShownUnit();
        CancelAction action = this.cancelAction;

        if (unit != null && action != null) {
            action.cancelSlot(this.translator, unit.getUnit(), slot);
        }
    }

    /**
     * Lays the slots out for a number of slots: the row count, from one row up to one slot per row, whose square slots are the largest that fit
     * the panel's width and its height without the padding and the progress bar.
     */
    private void layOut(int count) {
        float bestSize = -1;
        int bestRows = 1;

        for (int rowCount = 1; rowCount <= count; rowCount++) {
            int columnCount = (count + rowCount - 1) / rowCount;
            float byWidth = (this.getWidth() - 2 * PADDING - (columnCount - 1) * SLOT_GAP) / columnCount;
            float byHeight = (this.getHeight() - 2 * PADDING - BAR_GAP - BAR_HEIGHT - (rowCount - 1) * SLOT_GAP) / rowCount;
            float size = Math.min(byWidth, byHeight);

            if (size > bestSize) {
                bestSize = size;
                bestRows = rowCount;
            }
        }

        this.columns  = (count + bestRows - 1) / bestRows;
        this.rows     = bestRows;
        this.slotSize = Math.max(bestSize, 0);
    }

    private float getGridWidth() {
        return this.columns * this.slotSize + (this.columns - 1) * SLOT_GAP;
    }

    private float getGridHeight() {
        return this.rows * this.slotSize + (this.rows - 1) * SLOT_GAP;
    }

    /**
     * Returns the top of the rows of slots relative to the panel: the rows and the progress bar under them centred in the panel's height, at
     * least the padding below the panel's top.
     */
    private float getGridTop() {
        return Math.max((this.getHeight() - this.getGridHeight() - BAR_GAP - BAR_HEIGHT) / 2, PADDING);
    }

    private float getSlotX(int slot) {
        return PADDING + slot % this.columns * (this.slotSize + SLOT_GAP);
    }
}
