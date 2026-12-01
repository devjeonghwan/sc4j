package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the root of one widget tree on a {@link UiLayerStack}: a dialog, a popup, the in-game HUD. It places itself on the surface
 * ({@link Placement}), draws its widgets in its {@link Theme}, and runs its input: the pointer, the focus, Enter, Escape and hotkeys.
 * <p>
 * A left press goes to the topmost shown, enabled widget that takes presses at the pointer (an open list first) and focuses it when it takes the
 * focus; its release on the same widget activates it. A press of another button on a solid widget ({@link Widget#isSolid}) is taken without an
 * action. Keys and characters go to the focused widget first. Tab moves the focus through the focusable widgets in drawing order; Enter activates
 * the focused widget, else the default widget; Escape activates the cancel widget, else reports a cancel; a typed hotkey activates the first
 * widget with it. Activations, value changes, each widget the pointer moves onto and cancels go to the layer's {@link DialogController}
 * ({@link #getController}), which runs the handlers bound to them. A modal layer takes all pointer input and every key while it is on a stack.
 * <p>
 * A game whose layers follow other rules extends this class: {@link #findWidgetAt} chooses the widget a press or the pointer goes to and
 * {@link #isFocusedOnPress} whether a press moves the focus; its own key routing can replace {@link #handleKey} and {@link #handleCharacter}.
 * Widgets are addressed as objects; {@link #findWidget(int)} and {@link #findWidget(String)} find one by id or name, for content that names
 * widgets.
 */
public class UiLayer extends Container {
    /**
     * The colour a stack fills the surface with under a modal layer; transparent by default.
     */
    public static final @NotNull StyleKey<Integer> MODAL_BACKDROP_COLOR = StyleKey.of("modal-backdrop-color", 0);

    private static final float HALF = 2;

    /**
     * Names how a layer places itself on the surface of its stack ({@link UiLayerStack#place}).
     */
    public enum Placement {
        /**
         * The layer keeps the position it is given ({@link #setPosition}).
         */
        FIXED,
        /**
         * The layer stands at the centre of the surface.
         */
        CENTERED,
        /**
         * The layer covers the whole surface, for example a HUD.
         */
        FILL
    }

    private final boolean modal;
    private @NotNull Placement placement;
    private float margin;

    private @NotNull Theme theme;
    private final @NotNull DialogController controller;

    private @Nullable Widget hovered;
    private @Nullable Widget pressed;
    private @Nullable Widget focused;
    private int modifiers;

    /**
     * Creates an empty {@link UiLayer} instance at the origin with the fixed placement and a controller without bindings.
     *
     * @param name  the layer name, its widget name ({@link #getName}), for diagnostics
     * @param theme the theme its widgets draw in
     * @param modal {@code true} if the layer takes all input while on a stack
     */
    @SuppressWarnings("this-escape")
    public UiLayer(@NotNull String name, @NotNull Theme theme, boolean modal) {
        this.modal     = modal;
        this.placement = Placement.FIXED;
        this.margin    = 0;

        this.theme      = theme;
        this.controller = new DialogController(this);

        this.hovered   = null;
        this.pressed   = null;
        this.focused   = null;
        this.modifiers = 0;

        this.setName(name);
    }

    /**
     * @return {@code true} if the layer takes all input while on a stack, {@code false} otherwise
     */
    public final boolean isModal() {
        return this.modal;
    }

    /**
     * @return how the layer places itself on the surface
     */
    public final @NotNull Placement getPlacement() {
        return this.placement;
    }

    /**
     * Sets how the layer places itself on the surface.
     *
     * @param placement the placement
     */
    public final void setPlacement(@NotNull Placement placement) {
        this.placement = placement;
    }

    /**
     * @return the room a centred or fixed layer keeps from the surface's edges, for the smallest surface it fits ({@link #getMinimumWidth})
     */
    public final float getMargin() {
        return this.margin;
    }

    /**
     * Sets the room a centred or fixed layer keeps from the surface's edges.
     *
     * @param margin the margin in logical units
     */
    public final void setMargin(float margin) {
        this.margin = margin;
    }

    /**
     * @return the smallest surface width the layer fits: its width and margins, {@code 0} for a layer that fills the surface
     */
    public final int getMinimumWidth() {
        return this.placement == Placement.FILL ? 0 : (int) Math.ceil(this.getWidth() + 2 * this.margin);
    }

    /**
     * @return the smallest surface height the layer fits: its height and margins, {@code 0} for a layer that fills the surface
     */
    public final int getMinimumHeight() {
        return this.placement == Placement.FILL ? 0 : (int) Math.ceil(this.getHeight() + 2 * this.margin);
    }

    /**
     * @return the theme its widgets draw in
     */
    @Override
    public final @NotNull Theme getTheme() {
        return this.theme;
    }

    /**
     * Sets the theme its widgets draw in, for example the theme of the viewed player's faction.
     *
     * @param theme the theme
     */
    public final void setTheme(@NotNull Theme theme) {
        this.theme = theme;
    }

    /**
     * @return the controller that runs the handlers bound to the layer's widgets
     */
    public final @NotNull DialogController getController() {
        return this.controller;
    }

    /**
     * Moves the layer.
     *
     * @param left the left edge on the surface
     * @param top  the top edge on the surface
     */
    public final void setPosition(float left, float top) {
        this.setBounds(left, top, this.getWidth(), this.getHeight());
    }

    /**
     * @return {@code true} if a widget of the layer holds a press, {@code false} otherwise
     */
    public final boolean hasPressedWidget() {
        return this.pressed != null;
    }

    /**
     * @return the hovered widget, or {@code null}
     */
    public final @Nullable Widget getHovered() {
        return this.hovered;
    }

    /**
     * Sets the hovered widget; a widget that was not hovered before is reported to the controller.
     *
     * @param widget the hovered widget, or {@code null} for none
     */
    public final void setHovered(@Nullable Widget widget) {
        Widget previous = this.hovered;

        if (previous != null) {
            previous.setHovered(false);
        }

        this.hovered = widget;

        if (widget != null) {
            widget.setHovered(true);

            if (widget != previous) {
                this.controller.reportHovered(widget);
            }
        }
    }

    /**
     * @return the widget holding the press, or {@code null}
     */
    public final @Nullable Widget getPressed() {
        return this.pressed;
    }

    /**
     * @return the focused widget, or {@code null}
     */
    public final @Nullable Widget getFocused() {
        return this.focused;
    }

    /**
     * Moves the focus.
     *
     * @param widget the widget that takes the focus, or {@code null} to clear it; a widget that does not take the focus clears it too
     */
    public final void setFocused(@Nullable Widget widget) {
        Widget next = widget != null && widget.isFocusable() ? widget : null;

        if (this.focused == next) {
            return;
        }

        if (this.focused != null) {
            this.focused.setFocused(false);
        }

        this.focused = next;

        if (next != null) {
            next.setFocused(true);
        }
    }

    /**
     * @return the modifier mask ({@link org.fogofwarlabs.sc4j.engine.client.input.KeyModifier#getMask()} bits) of the input event the layer
     *         handles, for a widget that acts on modifiers; {@code 0} outside input handling
     */
    public final int getModifiers() {
        return this.modifiers;
    }


    /**
     * Places the layer on a surface as its placement says: a fixed layer stays, a centred layer moves to the centre, a filling layer takes the
     * whole surface.
     *
     * @param surfaceWidth  the surface width
     * @param surfaceHeight the surface height
     */
    public final void place(float surfaceWidth, float surfaceHeight) {
        switch (this.placement) {
            case FIXED -> {
                // A fixed layer keeps its position.
            }
            case CENTERED -> this.setPosition((surfaceWidth - this.getWidth()) / HALF, (surfaceHeight - this.getHeight()) / HALF);
            case FILL -> this.setBounds(0, 0, surfaceWidth, surfaceHeight);
        }
    }

    /**
     * @return every widget of the layer, depth first in drawing order
     */
    public final @NotNull List<@NotNull Widget> getAllWidgets() {
        List<Widget> widgets = new ArrayList<>();

        this.collect(widgets);

        return widgets;
    }

    /**
     * Finds a widget by its id, for content that names widgets by id.
     *
     * @param id the id
     * @return the first top-level widget with the id in drawing order, else the first descendant with it, or {@code null} if no widget has it
     */
    public @Nullable Widget findWidget(int id) {
        for (Widget child : this.getChildren()) {
            if (child.getId() == id) {
                return child;
            }
        }

        for (Widget widget : this.getAllWidgets()) {
            if (widget.getId() == id) {
                return widget;
            }
        }

        return null;
    }

    /**
     * Finds a widget by its name, for content that names widgets.
     *
     * @param name the name
     * @return the first widget with the name, depth first in drawing order, or {@code null} if no widget has it
     */
    public @Nullable Widget findWidget(@NotNull String name) {
        for (Widget widget : this.getAllWidgets()) {
            if (name.equals(widget.getName())) {
                return widget;
            }
        }

        return null;
    }

    /**
     * Puts a widget in the place of a widget of this layer: content that turns a built widget into a richer one (a list its screen fills, a
     * widget a game attaches) uses it instead of a factory. The replacement takes the replaced widget's place in drawing order, its id, name, bounds,
     * shown, enabled and text state, its children (a container's), and the hover, press and focus it held (the focus only when the replacement
     * takes it); then {@link Widget#onReplacing} lets the replacement take over its own state. The replaced widget leaves the layer.
     *
     * @param <T>         the class of the replacement
     * @param widget      a widget of this layer
     * @param replacement the new widget: in no container, without children, a container if the replaced widget has children
     * @return the replacement, now a widget of this layer
     * @throws IllegalArgumentException if the widget is not one of this layer's, or the replacement is in a container, has children, or cannot
     *                                  take the replaced widget's children
     */
    public final <T extends Widget> @NotNull T replaceWidget(@NotNull Widget widget, @NotNull T replacement) {
        Container parent = widget.getParent();
        boolean replacedChildren = widget instanceof Container container && !container.getChildren().isEmpty();

        if (widget.getLayer() != this || parent == null) {
            throw Exceptions.newIllegalArgumentException("The widget {0} is not a widget of the layer {1}.", widget.getId(), this.getName());
        }

        if (replacement.getParent() != null || replacement instanceof Container target && !target.getChildren().isEmpty() ||
            replacedChildren && !(replacement instanceof Container)) {
            throw Exceptions.newIllegalArgumentException("The replacement of the widget {0} must be in no container and take its children.",
                                                         widget.getId());
        }

        boolean wasHovered = this.hovered == widget;
        boolean wasPressed = this.pressed == widget;
        boolean wasFocused = this.focused == widget;

        this.dropState(widget);

        replacement.setId(widget.getId());
        replacement.setName(widget.getName());
        replacement.setBounds(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
        replacement.setVisible(widget.isVisible());
        replacement.setEnabled(widget.isEnabled());
        replacement.setText(widget.getText());
        parent.replaceChild(widget, replacement);

        if (widget instanceof Container source && replacement instanceof Container target) {
            source.moveChildrenTo(target);
            target.arrange();
        }

        replacement.onReplacing(widget);

        if (wasHovered) {
            this.hovered = replacement;
            replacement.setHovered(true);
        }

        if (wasPressed) {
            this.pressed = replacement;
            replacement.setPressed(true);
        }

        if (wasFocused) {
            this.setFocused(replacement);
        }

        return replacement;
    }

    /**
     * Drops the hover, the press and the focus a widget or one of its descendants holds, and the bindings of the widget and its descendants,
     * for a widget that leaves the layer.
     *
     * @param widget the widget
     */
    final void dropState(@NotNull Widget widget) {
        if (this.hovered != null && isWithin(this.hovered, widget)) {
            this.setHovered(null);
        }

        if (this.pressed != null && isWithin(this.pressed, widget)) {
            this.cancelPress();
        }

        if (this.focused != null && isWithin(this.focused, widget)) {
            this.setFocused(null);
        }

        this.controller.forget(widget);
    }

    private static boolean isWithin(@NotNull Widget widget, @NotNull Widget ancestor) {
        for (Widget current = widget; current != null; current = current.getParent()) {
            if (current == ancestor) {
                return true;
            }
        }

        return false;
    }

    /**
     * Finds the widget a press at a point goes to: an open list first, else the topmost shown, enabled widget that takes presses there.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the widget, or {@code null}
     */
    public @Nullable Widget findWidgetAt(float x, float y) {
        Widget overlay = this.findOverlayAt(x, y);

        return overlay != null ? overlay : this.findWidgetAt(x, y, false);
    }

    /**
     * Finds the topmost shown widget at a point that takes every press on it ({@link Widget#isSolid}).
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the widget, or {@code null}
     */
    public final @Nullable Widget findSolidAt(float x, float y) {
        return this.findWidgetAt(x, y, true);
    }

    /**
     * Checks whether a pointer press at a point belongs to the layer: a widget takes it, or the layer is modal.
     *
     * @param x the x on the surface
     * @param y the y on the surface
     * @return {@code true} if the layer takes the press, {@code false} if it belongs to what lies under the layer
     */
    public final boolean takesPointerAt(float x, float y) {
        float layerX = x - this.getX();
        float layerY = y - this.getY();

        return this.modal || this.findWidgetAt(layerX, layerY) != null || this.findSolidAt(layerX, layerY) != null;
    }

    /**
     * Presses at a point: finds the widget there ({@link #findWidgetAt}) and presses it.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the pressed widget, or {@code null} for the layer's empty area
     */
    public final @Nullable Widget pressAt(float x, float y) {
        Widget widget = this.findWidgetAt(x, y);

        this.press(widget, x, y);

        return widget;
    }

    /**
     * Marks a widget pressed and focuses it, or presses the empty area; a widget its press activates is reported to the controller.
     *
     * @param widget the widget the press went to, or {@code null} for the layer's empty area
     * @param x      the x of the press relative to the layer
     * @param y      the y of the press relative to the layer
     */
    public final void press(@Nullable Widget widget, float x, float y) {
        if (this.pressed != null) {
            this.pressed.setPressed(false);
        }

        this.pressed = widget;

        if (widget == null) {
            return;
        }

        widget.setPressed(true);

        if (this.isFocusedOnPress(widget)) {
            this.setFocused(widget);
        }

        if (widget.onPressed(x - widget.getLeft(), y - widget.getTop())) {
            this.controller.reportActivated(widget);
        }
    }

    /**
     * Checks whether a press moves the focus to the pressed widget.
     *
     * @param widget the pressed widget
     * @return {@code true} if the widget takes the focus ({@link Widget#isFocusable}), {@code false} otherwise
     */
    protected boolean isFocusedOnPress(@NotNull Widget widget) {
        return widget.isFocusable();
    }

    /**
     * Ends the held press without a release, so nothing activates, for example when the pressed widget starts a pointer drag of its own.
     */
    public final void cancelPress() {
        Widget widget = this.pressed;

        this.pressed = null;

        if (widget != null) {
            widget.setPressed(false);
        }
    }

    /**
     * Moves the pointer while a widget holds the press.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     */
    public final void drag(float x, float y) {
        Widget widget = this.pressed;

        if (widget != null) {
            widget.onDragged(x - widget.getLeft(), y - widget.getTop());
        }
    }

    /**
     * Releases the held press; the widget activates when the pointer is still on it and is reported to the controller.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the activated widget, or {@code null}
     */
    public final @Nullable Widget release(float x, float y) {
        Widget widget = this.pressed;

        this.pressed = null;

        if (widget == null) {
            return null;
        }

        widget.setPressed(false);

        if (this.findWidgetAt(x, y) != widget || !widget.onReleased(x - widget.getLeft(), y - widget.getTop())) {
            return null;
        }

        this.controller.reportActivated(widget);

        return widget;
    }

    /**
     * Takes a key: the focused widget first, then Tab, Enter and Escape.
     *
     * @param key the key
     * @return {@code true} if the layer used the key, {@code false} otherwise
     */
    public boolean handleKey(@NotNull UiKey key) {
        Widget current = this.focused;

        if (current != null && current.isInteractive() && current.handleKey(key)) {
            return true;
        }

        return switch (key) {
            case TAB -> this.focusNext();
            case ENTER -> this.enter();
            case ESCAPE -> this.escape();
            default -> false;
        };
    }

    private boolean enter() {
        Widget current = this.focused;

        if (current != null && current.isInteractive() && current.activate()) {
            this.controller.reportActivated(current);

            return true;
        }

        for (Widget widget : this.getAllWidgets()) {
            if (widget.isDefault() && widget.isInteractive()) {
                return this.activate(widget);
            }
        }

        return false;
    }

    private boolean escape() {
        for (Widget widget : this.getAllWidgets()) {
            if (widget.isCancel() && widget.isInteractive()) {
                return this.activate(widget);
            }
        }

        this.controller.reportCancelled();

        return true;
    }

    private boolean activate(@NotNull Widget widget) {
        if (widget.activate()) {
            this.controller.reportActivated(widget);
        }

        return true;
    }

    /**
     * Moves the focus to the next shown, enabled, focusable widget in drawing order, wrapping around.
     *
     * @return {@code true} if a widget took the focus, {@code false} if none takes it
     */
    public final boolean focusNext() {
        List<Widget> widgets = this.getAllWidgets();
        int count = widgets.size();
        int start = this.focused == null ? -1 : widgets.indexOf(this.focused);

        for (int step = 1; step <= count; step++) {
            Widget widget = widgets.get(Math.floorMod(start + step, count));

            if (widget.isInteractive() && widget.isFocusable()) {
                this.setFocused(widget);

                return true;
            }
        }

        return false;
    }

    /**
     * Takes a typed character: the focused widget first, else the first shown, enabled widget whose hotkey it is, compared without case,
     * activates.
     *
     * @param codePoint the character
     * @return {@code true} if the layer used the character, {@code false} otherwise
     */
    public boolean handleCharacter(int codePoint) {
        Widget current = this.focused;

        if (current != null && current.isInteractive() && current.handleCharacter(codePoint)) {
            return true;
        }

        int key = Character.toLowerCase(codePoint);

        for (Widget widget : this.getAllWidgets()) {
            int hotkey = widget.getHotkey();

            if (hotkey != NO_HOTKEY && Character.toLowerCase(hotkey) == key && widget.isInteractive()) {
                return this.activate(widget);
            }
        }

        return false;
    }

    /**
     * Takes wheel steps: the hovered widget, else the focused one.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} if a widget used the steps, {@code false} otherwise
     */
    public boolean handleWheel(int steps) {
        Widget currentHovered = this.hovered;
        Widget currentFocused = this.focused;

        if (currentHovered != null && currentHovered.handleWheel(steps)) {
            return true;
        }

        return currentFocused != null && currentFocused.handleWheel(steps);
    }

    /**
     * Handles an input event with the left button as the pressing button: a pointer movement drags the held press or updates the hovered widget,
     * a left press and release go to {@link #pressAt} and {@link #release}, a press or release of another button is taken on a solid widget only, a
     * key press or repeat goes to {@link #handleKey} ({@link UiKey#find}), a typed character to {@link #handleCharacter} and a wheel movement to
     * {@link #handleWheel}, one step per wheel unit toward the user. Pointer positions are relative to the layer's surface; the layer's position is
     * subtracted.
     *
     * @param event the event
     * @return {@code true} if the layer used the event (a modal layer uses every left press and release), {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        float x = event.getX() - this.getX();
        float y = event.getY() - this.getY();

        this.modifiers = event.getModifiers();

        try {
            return switch (event.getType()) {
                case POINTER_MOVED -> this.movePointer(x, y);
                case BUTTON_PRESSED -> {
                    if (event.getButton() != PointerButton.LEFT) {
                        yield this.findSolidAt(x, y) != null;
                    }

                    yield this.pressAt(x, y) != null || this.modal || this.findSolidAt(x, y) != null;
                }
                case BUTTON_RELEASED -> {
                    if (event.getButton() != PointerButton.LEFT) {
                        yield this.findSolidAt(x, y) != null;
                    }

                    if (this.pressed == null) {
                        yield this.modal || this.findSolidAt(x, y) != null;
                    }

                    this.release(x, y);

                    yield true;
                }
                case KEY_PRESSED, KEY_REPEATED -> {
                    UiKey key = UiKey.find(event.getKey());

                    yield key != null && this.handleKey(key);
                }
                case CHARACTER_TYPED -> this.handleCharacter(event.getCodePoint());
                case WHEEL_SCROLLED -> {
                    int steps = (int) -Math.round(event.getVerticalOffset());

                    yield steps != 0 && this.handleWheel(steps);
                }
                case KEY_RELEASED -> false;
            };
        } finally {
            this.modifiers = 0;
        }
    }

    private boolean movePointer(float x, float y) {
        if (this.pressed != null) {
            this.drag(x, y);

            return true;
        }

        Widget widget = this.findWidgetAt(x, y);

        this.setHovered(widget);

        if (widget == null) {
            return false;
        }

        widget.onPointerMoved(x - widget.getLeft(), y - widget.getTop());

        return true;
    }

    /**
     * Draws the layer's widgets in drawing order at the layer's position, then the parts shown over all widgets, in the layer's theme.
     *
     * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @throws WidgetDrawException if a resource a widget draws cannot be read
     */
    public void draw(@NotNull Canvas canvas) {
        Theme current = this.theme;

        this.draw(canvas, current, 0, 0);
        this.drawOverlays(canvas, current, this.getX(), this.getY());
    }
}
