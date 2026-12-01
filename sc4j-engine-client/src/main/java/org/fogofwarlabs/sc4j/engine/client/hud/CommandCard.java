package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.command.CancelAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandRefusal;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTranslator;
import org.fogofwarlabs.sc4j.engine.client.command.ConstructAction;
import org.fogofwarlabs.sc4j.engine.client.command.OrderAction;
import org.fogofwarlabs.sc4j.engine.client.command.RallyAction;
import org.fogofwarlabs.sc4j.engine.client.command.TrainAction;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBinding;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.GridLayout;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Icon;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Shows the command buttons of the selection in a HUD rectangle: the engine default command card. The buttons are toolkit {@link Button}s in a {@link
 * GridLayout} of a fixed column and row count, filled row by row, in the theme's {@link HudStyles#BUTTON} boxes on the card's {@link
 * HudStyles#COMMAND_CARD} box; each shows the icon of its action from the theme's {@link IconCatalog} ({@link HudStyles#ICONS}, {@link #findIcon}),
 * else its label. The hovered button shows a {@link Tooltip} over the card's top edge, above the button: its label, the cost of its action ({@link
 * CommandAction#getCost}, {@link CommandAction#getCapacityCost}) and, while the action is refused ({@link CommandAction#findRefusal}), why, or else
 * what its result will wait for ({@link CommandAction#findWarning}).
 * <p>
 * A left press on a button runs its action through the {@link CommandTranslator} (Shift held queues it), the same as its hotkey, which
 * {@link #setButtons} binds in the translator's key bindings; the translator refuses a refused action. The pending targeted action's button is
 * latched (drawn pressed), a refused action's button and every button while nothing is selected are unavailable (drawn disabled). Hotkeys work
 * but are not shown.
 */
public final class CommandCard extends Container {
    private static final float PADDING = 6;
    private static final float BUTTON_GAP = 4;
    private static final @NotNull String COST_SEPARATOR = ", ";

    /**
     * Finds the icon of a command button's action: the order type's icon for an {@link OrderAction}, the made unit type's icon for a
     * {@link TrainAction} or a {@link ConstructAction}, the cancel or rally command icon for a {@link CancelAction} or a {@link RallyAction}.
     *
     * @param icons  the icon catalog
     * @param action the button's action
     * @return the icon, or {@code null} if the catalog has none for the action
     */
    public static @Nullable Icon findIcon(@NotNull IconCatalog icons, @NotNull CommandAction action) {
        return switch (action) {
            case OrderAction order -> icons.find(HudIcons.ORDER, order.getOrderType());
            case TrainAction train -> icons.find(HudIcons.UNIT, train.getUnitType());
            case ConstructAction construct -> icons.find(HudIcons.UNIT, construct.getBuildingType());
            case CancelAction ignored -> icons.find(HudIcons.COMMAND, HudIcons.CANCEL_COMMAND);
            case RallyAction ignored -> icons.find(HudIcons.COMMAND, HudIcons.RALLY_COMMAND);
            default -> null;
        };
    }


    private final @NotNull CommandTranslator translator;
    private final @NotNull Function<UnitType, String> typeNames;
    private final @NotNull Function<ResourceKind, String> resourceNames;
    private final @NotNull Function<CapacityKind, String> capacityNames;
    private final @NotNull GridLayout grid;

    private final @NotNull List<@NotNull CommandButton> buttons;
    private final @NotNull StringBuilder costText;
    private final @NotNull Tooltip tooltip;

    /**
     * Creates a {@link CommandCard} instance without buttons.
     *
     * @param translator    the translator the buttons run their actions through
     * @param font          the font of the tooltip
     * @param typeNames     the shown name of each unit type, for the refusals that name one
     * @param resourceNames the shown name of each resource kind, for the costs and the refusals
     * @param capacityNames the shown name of each capacity kind, for the costs and the refusals
     * @param columns       the number of button columns
     * @param rows          the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    public CommandCard(@NotNull CommandTranslator translator,
                       @NotNull Font font,
                       @NotNull Function<UnitType, String> typeNames,
                       @NotNull Function<ResourceKind, String> resourceNames,
                       @NotNull Function<CapacityKind, String> capacityNames,
                       int columns,
                       int rows) {
        this.translator    = translator;
        this.typeNames     = typeNames;
        this.resourceNames = resourceNames;
        this.capacityNames = capacityNames;
        this.grid          = new GridLayout(columns, rows, PADDING, BUTTON_GAP);

        this.buttons  = new ArrayList<>();
        this.costText = new StringBuilder();
        this.tooltip  = new Tooltip(font);

        this.setLayout(this.grid);
    }

    /**
     * @return a copy of the buttons in grid order
     */
    public @NotNull List<@NotNull CommandButton> getButtons() {
        return List.copyOf(this.buttons);
    }

    /**
     * Sets the buttons, at most the grid's cells: removes the hotkey bindings of the replaced buttons that still bind their actions, binds each
     * new hotkey without modifiers to its action in the translator's key bindings, and builds a toolkit button for each.
     *
     * @param buttons the buttons in grid order
     * @throws IllegalArgumentException if there are more buttons than cells
     */
    public void setButtons(@NotNull List<@NotNull CommandButton> buttons) {
        if (buttons.size() > this.grid.getCellCount()) {
            throw Exceptions.newIllegalArgumentException("{0} buttons do not fit a {1}x{2} command card",
                                                         buttons.size(), this.grid.getColumns(), this.grid.getRows());
        }

        KeyBindingTable<CommandAction> bindings = this.translator.getBindings();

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
            widget.setListener((pressed, modifiers) -> this.translator.run(button.getAction(), (modifiers & KeyModifier.SHIFT.getMask()) != 0));
            this.add(widget);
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
        boolean selected = !this.translator.getSelection().isEmpty();
        IconCatalog icons = theme.get(HudStyles.ICONS);

        theme.get(HudStyles.COMMAND_CARD).draw(canvas, x, y, this.getWidth(), this.getHeight());

        for (int index = 0; index < widgets.size(); index++) {
            Button widget = (Button) widgets.get(index);
            CommandAction action = this.buttons.get(index).getAction();

            widget.setIcon(findIcon(icons, action));
            widget.setLatched(this.translator.getPendingAction() == action);
            widget.setAvailable(selected && action.findRefusal(this.translator) == null);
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
        boolean selected = !this.translator.getSelection().isEmpty();

        for (int index = 0; index < widgets.size(); index++) {
            Widget widget = widgets.get(index);

            if (!widget.isHovered()) {
                continue;
            }

            CommandButton button = this.buttons.get(index);
            CommandRefusal refusal = selected ? button.getAction().findRefusal(this.translator) : null;
            CommandRefusal warning = refusal == null && selected ? button.getAction().findWarning(this.translator) : null;
            Tooltip shown = this.tooltip;

            shown.clear();
            shown.addLine(button.getLabel(), theme.getColor(HudStyles.TEXT_COLOR));
            shown.addLine(this.writeCost(button.getAction()), theme.getColor(HudStyles.COST_COLOR));

            if (refusal != null) {
                shown.addLine(refusal.describe(this.typeNames, this.resourceNames, this.capacityNames), theme.getColor(HudStyles.REFUSAL_COLOR));
            } else if (warning != null) {
                shown.addLine(warning.describe(this.typeNames, this.resourceNames, this.capacityNames), theme.getColor(HudStyles.WARNING_COLOR));
            }

            shown.draw(canvas, theme, x + widget.getX(), y);
        }
    }

    /**
     * Writes the cost of an action, for example {@code 150 Gold, 2 Supply}, into the cost text; an action without cost writes nothing.
     */
    private @NotNull StringBuilder writeCost(@NotNull CommandAction action) {
        ResourceCost cost = action.getCost();
        StringBuilder text = this.costText;

        text.setLength(0);

        for (int index = 0; index < cost.getCount(); index++) {
            if (!text.isEmpty()) {
                text.append(COST_SEPARATOR);
            }

            text.append(cost.getAmount(index)).append(' ').append(this.resourceNames.apply(cost.getKind(index)));
        }

        TypeAmounts<CapacityKind> capacityCost = action.getCapacityCost();

        for (int index = 0; index < capacityCost.getCount(); index++) {
            if (!text.isEmpty()) {
                text.append(COST_SEPARATOR);
            }

            text.append(capacityCost.getAmount(index)).append(' ').append(this.capacityNames.apply(capacityCost.getType(index)));
        }

        return text;
    }
}
