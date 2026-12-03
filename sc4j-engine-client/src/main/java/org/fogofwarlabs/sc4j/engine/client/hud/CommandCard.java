package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBinding;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.GridLayout;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the command buttons of the selection in a HUD rectangle: the engine default command display ({@link CommandDisplay}). The buttons are toolkit
 * {@link Button}s in a {@link GridLayout} of a column and row count ({@link #setGrid}, from the HUD layout), filled row by row, in the theme's
 * {@link HudStyles#BUTTON} boxes on the card's {@link HudStyles#COMMAND_CARD} box; each shows its icon from the theme's {@link IconCatalog}
 * ({@link HudStyles#ICONS}, {@link CommandButton#findIcon}), else its label. The hovered button shows a {@link Tooltip} over the card's top edge,
 * above the button: its label, the cost of its action ({@link CommandAction#getCost}, {@link CommandAction#getCapacityCost}) and, while the action is
 * refused ({@link CommandAction#findRefusal}), why, or else what its result will wait for ({@link CommandAction#findWarning}), in the engine texts of
 * the run's locale ({@link HudTexts}).
 * <p>
 * A left press on a button runs its action through the {@link CommandIssuer} (Shift held queues it), the same as its hotkey, which
 * {@link #setButtons} binds in the issuer's key bindings; the issuer refuses a refused action. The card binds the activation of its
 * buttons through the {@link org.fogofwarlabs.sc4j.engine.client.ui.LayerController} of each layer it joins, so the layer's other bindings hear
 * the presses too.
 * The pending targeted action's button is latched (drawn pressed), a refused action's button and every button while nothing is selected are
 * unavailable (drawn disabled). Hotkeys work but are not shown.
 */
public final class CommandCard extends Container implements CommandDisplay {
    private static final float PADDING = 6;
    private static final float BUTTON_GAP = 4;

    private final @NotNull CommandIssuer issuer;
    private final @NotNull ContentNames names;
    private final @NotNull HudTexts texts;

    private final @NotNull List<@NotNull CommandButton> buttons;
    private final @NotNull StringBuilder costText;
    private final @NotNull Tooltip tooltip;

    private @NotNull GridLayout grid;

    /**
     * Creates a {@link CommandCard} instance without buttons.
     *
     * @param issuer  the issuer the buttons run their actions through
     * @param font    the font of the tooltip
     * @param names   the shown names of the content, for the costs and the refusals
     * @param texts   the engine texts of the run's locale, for the costs and the refusals
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    public CommandCard(@NotNull CommandIssuer issuer, @NotNull Font font, @NotNull ContentNames names, @NotNull HudTexts texts,
                       int columns, int rows) {
        this.issuer = issuer;
        this.names  = names;
        this.texts  = texts;

        this.buttons  = new ArrayList<>();
        this.costText = new StringBuilder();
        this.tooltip  = new Tooltip(font);

        this.grid = new GridLayout(columns, rows, PADDING, BUTTON_GAP);

        this.setLayout(this.grid);
    }

    /**
     * @return the widget that shows the part in the HUD layer: the card itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return a copy of the shown buttons in grid order
     */
    @Override
    public @NotNull List<@NotNull CommandButton> getButtons() {
        return List.copyOf(this.buttons);
    }

    /**
     * Sets the buttons, at most the grid's cells: removes the hotkey bindings of the replaced buttons that still bind their actions, binds each
     * new hotkey without modifiers to its action in the issuer's key bindings, and builds a toolkit button for each, bound through the
     * card's layer while the card is in one.
     *
     * @param buttons the buttons in grid order
     * @throws IllegalArgumentException if there are more buttons than cells
     */
    @Override
    public void setButtons(@NotNull List<@NotNull CommandButton> buttons) {
        if (buttons.size() > this.grid.getCellCount()) {
            throw Exceptions.newIllegalArgumentException("{0} buttons do not fit a {1}x{2} command card",
                                                         buttons.size(), this.grid.getColumns(), this.grid.getRows());
        }

        KeyBindingTable<CommandAction> bindings = this.issuer.getBindings();
        UiLayer layer = this.getLayer();

        for (CommandButton replaced : this.buttons) {
            Key hotkey = replaced.getHotkey();
            KeyBinding<CommandAction> binding = hotkey != null ? bindings.find(hotkey, 0, false) : null;

            if (hotkey != null && binding != null && binding.getAction() == replaced.getAction()) {
                bindings.unbind(hotkey, 0);
            }
        }

        this.buttons.clear();
        this.buttons.addAll(buttons);
        this.removeAll();

        for (CommandButton button : buttons) {
            Key hotkey = button.getHotkey();
            Button widget = new Button(button.getLabel());

            if (hotkey != null) {
                bindings.bind(hotkey, 0, button.getAction(), false);
            }

            widget.setStyleKey(HudStyles.BUTTON);
            widget.setPressActivated(true);
            this.add(widget);
        }

        if (layer != null) {
            this.bindButtons(layer);
        }
    }

    /**
     * @return the number of button cells: the grid's columns times its rows
     */
    @Override
    public int getCellCount() {
        return this.grid.getCellCount();
    }

    /**
     * Sets the grid of the buttons, for example from the HUD layout; the buttons of a smaller grid are dropped.
     *
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    @Override
    public void setGrid(int columns, int rows) {
        if (columns == this.grid.getColumns() && rows == this.grid.getRows()) {
            return;
        }

        this.grid = new GridLayout(columns, rows, PADDING, BUTTON_GAP);
        this.setLayout(this.grid);

        if (this.buttons.size() > this.grid.getCellCount()) {
            this.setButtons(List.of());
        }
    }

    /**
     * @return {@code true} always: every press on the card belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }


    /**
     * Returns the button under a position of the layer.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the button, or {@code null} if the position shows no button
     */
    public @Nullable CommandButton findButtonAt(float x, float y) {
        List<Widget> widgets = this.getChildren();

        for (int index = 0; index < widgets.size(); index++) {
            if (widgets.get(index).isAt(x, y)) {
                return this.buttons.get(index);
            }
        }

        return null;
    }

    /**
     * Draws the widget itself: the card's box, and brings each button's state up to date (icon, latched while its targeted action waits,
     * unavailable while refused or while nothing is selected); the buttons draw over it.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        List<Widget> widgets = this.getChildren();
        boolean selected = !this.issuer.getSelection().isEmpty();
        IconCatalog icons = theme.get(HudStyles.ICONS);

        theme.get(HudStyles.COMMAND_CARD).draw(canvas, x, y, this.getWidth(), this.getHeight());

        for (int index = 0; index < widgets.size(); index++) {
            Button widget = (Button) widgets.get(index);
            CommandButton button = this.buttons.get(index);
            CommandAction action = button.getAction();

            widget.setIcon(button.findIcon(icons));
            widget.setLatched(this.issuer.getPendingAction() == action);
            widget.setAvailable(selected && action.findRefusal(this.issuer) == null);
        }
    }

    /**
     * Draws the tooltip of the hovered button over the card's top edge, its left side at the button's left side: the label, the action's cost
     * if it has one, and the refusal if the action is refused, else the warning if its result will wait.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        List<Widget> widgets = this.getChildren();
        boolean selected = !this.issuer.getSelection().isEmpty();

        for (int index = 0; index < widgets.size(); index++) {
            Widget widget = widgets.get(index);

            if (!widget.isHovered()) {
                continue;
            }

            CommandButton button = this.buttons.get(index);
            ActionVerdict refusal = selected ? button.getAction().findRefusal(this.issuer) : null;
            ActionVerdict warning = refusal == null && selected ? button.getAction().findWarning(this.issuer) : null;
            Tooltip shown = this.tooltip;

            shown.clear();
            shown.addLine(button.getLabel(), theme.getColor(HudStyles.TEXT_COLOR));
            shown.addLine(this.writeCost(button.getAction()), theme.getColor(HudStyles.COST_COLOR));

            if (refusal != null) {
                shown.addLine(this.texts.describe(refusal, this.names), theme.getColor(HudStyles.REFUSAL_COLOR));
            } else if (warning != null) {
                shown.addLine(this.texts.describe(warning, this.names), theme.getColor(HudStyles.WARNING_COLOR));
            }

            shown.draw(canvas, theme, x + widget.getX(), y);
        }
    }

    /**
     * Called after the widget joined a layer: binds the activation of the buttons through the layer's controller.
     *
     * @param layer the layer the widget joined
     */
    @Override
    protected void onAttached(@NotNull UiLayer layer) {
        this.bindButtons(layer);
    }

    /**
     * Binds the activation of the buttons through the controller of the card's layer.
     */
    private void bindButtons(@NotNull UiLayer layer) {
        for (Widget widget : this.getChildren()) {
            layer.getController().bind(widget).onActivated(this::runButton);
        }
    }

    /**
     * Runs the action of an activated button through the issuer, queued while Shift is held.
     *
     * @param widget the activated button
     */
    private void runButton(@NotNull Widget widget) {
        int index = this.getChildren().indexOf(widget);
        UiLayer layer = this.getLayer();

        if (index < 0 || layer == null) {
            return;
        }

        this.issuer.run(this.buttons.get(index).getAction(), (layer.getModifiers() & KeyModifier.SHIFT.getMask()) != 0);
    }

    /**
     * Writes the cost of an action, for example {@code 150 Gold, 2 Supply}, into the cost text; an action without cost writes nothing.
     */
    private @NotNull StringBuilder writeCost(@NotNull CommandAction action) {
        ResourceCost cost = action.getCost();
        TypeAmounts<CapacityKind> capacityCost = action.getCapacityCost();
        StringBuilder text = this.costText;
        String separator = this.texts.get(HudText.COST_SEPARATOR);

        text.setLength(0);

        for (int index = 0; index < cost.getCount(); index++) {
            if (!text.isEmpty()) {
                text.append(separator);
            }

            text.append(this.texts.format(HudText.COST, cost.getAmount(index), this.names.getName(cost.getKind(index))));
        }

        for (int index = 0; index < capacityCost.getCount(); index++) {
            if (!text.isEmpty()) {
                text.append(separator);
            }

            text.append(this.texts.format(HudText.COST, capacityCost.getAmount(index), this.names.getName(capacityCost.getType(index))));
        }

        return text;
    }
}
