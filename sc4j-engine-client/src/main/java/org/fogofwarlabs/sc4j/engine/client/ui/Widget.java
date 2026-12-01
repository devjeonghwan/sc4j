package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one element of the interface: its bounds relative to its parent {@link Container}, whether it is shown, enabled, hovered, pressed and
 * focused, its text, hotkey and the default and cancel flags, and draws it in a {@link Theme}. The single base of every widget: dialog controls,
 * HUD panels and a game's own widgets.
 * <p>
 * The {@link UiLayer} at the root of the tree routes input to its widgets: a widget says through {@link #isPressable}, {@link #isFocusable},
 * {@link #isSolid} and {@link #contains} what it takes, and acts through {@link #onPressed}, {@link #onDragged}, {@link #onReleased},
 * {@link #onPointerMoved}, {@link #onFocusLost}, {@link #activate} (a released press, Enter or its hotkey), {@link #handleKey},
 * {@link #handleCharacter} and {@link #handleWheel}. Positions a widget receives are relative to its own left and top edges.
 * <p>
 * A widget draws through {@link #drawWidget}; the engine's widgets draw through the {@link org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin}
 * their theme gives under their skin key, so a game restyles them without subclassing. The style keys of this class are shared by every
 * widget: the font, the text colours, the fill, frame, focus and selection colours, and the field and selection boxes. A widget whose look reads
 * resources that can fail reports the failure as a {@link WidgetDrawException}.
 * <p>
 * A widget built from a dialog definition ({@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogBuilder}) keeps it
 * ({@link #getDefinition}); the definition's attributes {@value #HOTKEY_ATTRIBUTE}, {@value #DEFAULT_ATTRIBUTE}, {@value #CANCEL_ATTRIBUTE},
 * {@value #HIDDEN_ATTRIBUTE} and {@value #DISABLED_ATTRIBUTE} set the hotkey, the default and cancel flags and the initial visibility and
 * enablement.
 */
public abstract class Widget {
    /**
     * The attribute naming the hotkey character of a widget, a character of the localized dialog.
     */
    public static final @NotNull String HOTKEY_ATTRIBUTE = "hotkey";
    /**
     * The attribute ({@value #TRUE_VALUE}) of the widget Enter activates when no focused widget takes it.
     */
    public static final @NotNull String DEFAULT_ATTRIBUTE = "default";
    /**
     * The attribute ({@value #TRUE_VALUE}) of the widget Escape activates.
     */
    public static final @NotNull String CANCEL_ATTRIBUTE = "cancel";
    /**
     * The attribute ({@value #TRUE_VALUE}) of a widget that starts hidden.
     */
    public static final @NotNull String HIDDEN_ATTRIBUTE = "hidden";
    /**
     * The attribute ({@value #TRUE_VALUE}) of a widget that starts disabled.
     */
    public static final @NotNull String DISABLED_ATTRIBUTE = "disabled";
    /**
     * The value of a set flag attribute.
     */
    public static final @NotNull String TRUE_VALUE = "true";
    /**
     * The hotkey of a widget without one.
     */
    public static final int NO_HOTKEY = -1;
    /**
     * The id of a widget built in code, without a definition id.
     */
    public static final int NO_ID = -1;

    /**
     * The font of widget texts; a theme must set it.
     */
    public static final @NotNull StyleKey<Font> FONT = StyleKey.of("font", null);
    /**
     * The colour of enabled texts.
     */
    public static final @NotNull StyleKey<Integer> TEXT_COLOR = StyleKey.of("text-color", 0xE0E0E0FF);
    /**
     * The colour of disabled texts.
     */
    public static final @NotNull StyleKey<Integer> DISABLED_TEXT_COLOR = StyleKey.of("disabled-text-color", 0x808080FF);
    /**
     * The colour of hovered and selected texts.
     */
    public static final @NotNull StyleKey<Integer> HIGHLIGHT_TEXT_COLOR = StyleKey.of("highlight-text-color", 0xFFFFFFFF);
    /**
     * The fill of panels without a panel box.
     */
    public static final @NotNull StyleKey<Integer> BACKGROUND_COLOR = StyleKey.of("background-color", 0x101820E0);
    /**
     * The fill of buttons, inputs and lists without boxes.
     */
    public static final @NotNull StyleKey<Integer> FILL_COLOR = StyleKey.of("fill-color", 0x283848FF);
    /**
     * The fill of pressed buttons without boxes.
     */
    public static final @NotNull StyleKey<Integer> PRESSED_FILL_COLOR = StyleKey.of("pressed-fill-color", 0x182028FF);
    /**
     * The outline of widgets without boxes.
     */
    public static final @NotNull StyleKey<Integer> FRAME_COLOR = StyleKey.of("frame-color", 0x6080A0FF);
    /**
     * The outline of the focused widget.
     */
    public static final @NotNull StyleKey<Integer> FOCUS_COLOR = StyleKey.of("focus-color", 0xFFD040FF);
    /**
     * The fill of selected entries, checked boxes and selected buttons without boxes.
     */
    public static final @NotNull StyleKey<Integer> SELECTION_COLOR = StyleKey.of("selection-color", 0x4060A0FF);
    /**
     * The outline thickness.
     */
    public static final @NotNull StyleKey<Float> FRAME_THICKNESS = StyleKey.of("frame-thickness", 1f);
    /**
     * The box under text inputs, drop-down lists, lists and tables, or none for the fill colour and the frame.
     */
    public static final @NotNull StyleKey<BoxStyle> FIELD = StyleKey.of("field", null);
    /**
     * The distance of a field's text from its edges, the border of the field box.
     */
    public static final @NotNull StyleKey<Float> FIELD_PADDING = StyleKey.of("field-padding", 0f);
    /**
     * The box under the selected entry of lists, tables and open drop-down lists, or none for the selection colour.
     */
    public static final @NotNull StyleKey<BoxStyle> SELECTION = StyleKey.of("selection", null);

    private static final float HALF = 2;

    /**
     * Draws the ground of a field: the theme's field box, or its fill colour without one.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the field's left edge on the canvas
     * @param y      the field's top edge on the canvas
     * @param width  the field's width
     * @param height the field's height
     */
    public static void drawFieldBackground(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y, float width, float height) {
        BoxStyle style = theme.find(FIELD);

        if (style != null) {
            style.draw(canvas, x, y, width, height);
        } else {
            canvas.fillRectangle(x, y, width, height, theme.getColor(FILL_COLOR));
        }
    }

    /**
     * Draws the mark of a selected entry of a list, a table or an open drop-down list: the theme's selection box, or its selection colour without
     * one.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the entry's left edge on the canvas
     * @param y      the entry's top edge on the canvas
     * @param width  the entry's width
     * @param height the entry's height
     */
    public static void drawSelection(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y, float width, float height) {
        BoxStyle style = theme.find(SELECTION);

        if (style != null) {
            style.draw(canvas, x, y, width, height);
        } else {
            canvas.fillRectangle(x, y, width, height, theme.getColor(SELECTION_COLOR));
        }
    }

    /**
     * Draws the outline of a field over its content: the focus outline while it is focused, and without field box the frame otherwise.
     *
     * @param canvas  the canvas that draws
     * @param theme   the theme
     * @param x       the field's left edge on the canvas
     * @param y       the field's top edge on the canvas
     * @param width   the field's width
     * @param height  the field's height
     * @param focused whether the field has the focus
     */
    public static void drawFieldOutline(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y, float width, float height, boolean focused) {
        if (focused) {
            canvas.drawRectangle(x, y, width, height, theme.getSize(FRAME_THICKNESS), theme.getColor(FOCUS_COLOR));
        } else if (theme.find(FIELD) == null) {
            canvas.drawRectangle(x, y, width, height, theme.getSize(FRAME_THICKNESS), theme.getColor(FRAME_COLOR));
        }
    }

    /**
     * Returns the distance of a field's text from its edges: the theme's field padding, at least a minimum.
     *
     * @param theme   the theme
     * @param minimum the smallest inset
     * @return the inset
     */
    public static float getFieldInset(@NotNull Theme theme, float minimum) {
        return Math.max(minimum, theme.getSize(FIELD_PADDING));
    }

    private static boolean isFlagSet(@NotNull ControlDefinition definition, @NotNull String attribute) {
        return TRUE_VALUE.equals(definition.getAttributes().get(attribute));
    }


    private final @Nullable ControlDefinition definition;
    private int id;

    private @Nullable Container parent;

    private float x;
    private float y;
    private float width;
    private float height;

    private boolean visible;
    private boolean enabled;
    private @NotNull String text;
    private @NotNull TextAlignment textAlignment;
    private int hotkey;
    private boolean defaultWidget;
    private boolean cancelWidget;

    private boolean hovered;
    private boolean pressed;
    private boolean focused;

    /**
     * Creates a {@link Widget} instance built in code: without id, at the origin with no size, shown and enabled, without text and hotkey.
     */
    protected Widget() {
        this("");
    }

    /**
     * Creates a {@link Widget} instance built in code with a text: without id, at the origin with no size, shown and enabled, without hotkey.
     *
     * @param text the text the widget shows
     */
    protected Widget(@NotNull String text) {
        this.definition = null;
        this.id         = NO_ID;

        this.parent = null;

        this.x      = 0;
        this.y      = 0;
        this.width  = 0;
        this.height = 0;

        this.visible       = true;
        this.enabled       = true;
        this.text          = text;
        this.textAlignment = TextAlignment.LEFT;
        this.hotkey        = NO_HOTKEY;
        this.defaultWidget = false;
        this.cancelWidget  = false;

        this.hovered = false;
        this.pressed = false;
        this.focused = false;
    }

    /**
     * Creates a {@link Widget} instance in the state a control definition gives: its id, bounds, text, alignment, hotkey and flags.
     *
     * @param definition the control definition
     */
    protected Widget(@NotNull ControlDefinition definition) {
        String definedText = definition.getText();
        String definedHotkey = definition.getAttributes().get(HOTKEY_ATTRIBUTE);

        this.definition = definition;
        this.id         = definition.getId();

        this.parent = null;

        this.x      = definition.getX();
        this.y      = definition.getY();
        this.width  = definition.getWidth();
        this.height = definition.getHeight();

        this.visible       = !isFlagSet(definition, HIDDEN_ATTRIBUTE);
        this.enabled       = !isFlagSet(definition, DISABLED_ATTRIBUTE);
        this.text          = definedText == null ? "" : definedText;
        this.textAlignment = definition.getTextAlignment();
        this.hotkey        = definedHotkey == null || definedHotkey.isEmpty() ? NO_HOTKEY : definedHotkey.codePointAt(0);
        this.defaultWidget = isFlagSet(definition, DEFAULT_ATTRIBUTE);
        this.cancelWidget  = isFlagSet(definition, CANCEL_ATTRIBUTE);

        this.hovered = false;
        this.pressed = false;
        this.focused = false;
    }

    /**
     * @return the control definition the widget was built from, or {@code null} for a widget built in code
     */
    public final @Nullable ControlDefinition getDefinition() {
        return this.definition;
    }

    /**
     * @return the widget's id (its definition's id), or {@link #NO_ID}
     */
    public final int getId() {
        return this.id;
    }

    /**
     * Sets the widget's id, for content that finds widgets by id ({@link UiLayer#findWidget}).
     *
     * @param id the id, or {@link #NO_ID}
     */
    public final void setId(int id) {
        this.id = id;
    }

    /**
     * @return the container the widget is a child of, or {@code null} for the root of a tree
     */
    public final @Nullable Container getParent() {
        return this.parent;
    }

    /**
     * @return the layer at the root of the widget's tree, or {@code null} if the tree is not in a layer
     */
    public final @Nullable UiLayer getLayer() {
        Widget root = this;

        while (root.parent != null) {
            root = root.parent;
        }

        return root instanceof UiLayer layer ? layer : null;
    }

    /**
     * @return the theme of the widget's layer, or {@link Theme#EMPTY} if the tree is not in a layer
     */
    public @NotNull Theme getTheme() {
        UiLayer layer = this.getLayer();

        return layer != null ? layer.getTheme() : Theme.EMPTY;
    }

    /**
     * @return the left edge relative to the parent
     */
    public final float getX() {
        return this.x;
    }

    /**
     * @return the top edge relative to the parent
     */
    public final float getY() {
        return this.y;
    }

    /**
     * @return the width
     */
    public final float getWidth() {
        return this.width;
    }

    /**
     * @return the height
     */
    public final float getHeight() {
        return this.height;
    }

    /**
     * Sets the bounds of the widget; a container lays its children out again.
     *
     * @param x      the left edge relative to the parent
     * @param y      the top edge relative to the parent
     * @param width  the width
     * @param height the height
     */
    public final void setBounds(float x, float y, float width, float height) {
        this.x      = x;
        this.y      = y;
        this.width  = width;
        this.height = height;

        this.onBoundsChanged();
    }

    /**
     * @return the left edge relative to the widget's layer, or on the canvas for a tree without layer
     */
    public final float getLeft() {
        float left = 0;

        for (Widget widget = this; widget != null && !(widget instanceof UiLayer); widget = widget.parent) {
            left += widget.x;
        }

        return left;
    }

    /**
     * @return the top edge relative to the widget's layer, or on the canvas for a tree without layer
     */
    public final float getTop() {
        float top = 0;

        for (Widget widget = this; widget != null && !(widget instanceof UiLayer); widget = widget.parent) {
            top += widget.y;
        }

        return top;
    }

    /**
     * Returns whether the widget itself is visible. A widget that shows something only at times, for example the queue of a selected producer,
     * overrides it to say so; its layout then gives its room to the others.
     *
     * @return {@code true} if the widget itself is visible, {@code false} otherwise
     */
    public boolean isVisible() {
        return this.visible;
    }

    /**
     * Sets whether the widget is shown. Hiding the widget that holds its layer's press ends the press, so its release activates nothing.
     *
     * @param visible {@code true} to show the widget and its children
     */
    public final void setVisible(boolean visible) {
        UiLayer layer = this.getLayer();

        this.visible = visible;

        if (!visible && layer != null && layer.getPressed() == this) {
            layer.cancelPress();
        }
    }

    /**
     * @return {@code true} if the widget and every parent are visible, {@code false} otherwise
     */
    public final boolean isShown() {
        Container current = this.parent;

        return this.isVisible() && (current == null || current.isShown());
    }

    /**
     * @return {@code true} if the widget takes input, {@code false} otherwise
     */
    public final boolean isEnabled() {
        return this.enabled;
    }

    /**
     * Sets whether the widget takes input.
     *
     * @param enabled {@code true} to enable the widget
     */
    public final void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * @return {@code true} if the widget is shown ({@link #isShown}) and enabled, {@code false} otherwise
     */
    public final boolean isInteractive() {
        return this.enabled && this.isShown();
    }

    /**
     * @return the text the widget shows
     */
    public final @NotNull String getText() {
        return this.text;
    }

    /**
     * Sets the text the widget shows.
     *
     * @param text the text
     */
    public void setText(@NotNull String text) {
        this.text = text;
    }

    /**
     * @return the horizontal alignment of the widget's text
     */
    public final @NotNull TextAlignment getTextAlignment() {
        return this.textAlignment;
    }

    /**
     * Sets the horizontal alignment of the widget's text.
     *
     * @param textAlignment the alignment
     */
    public final void setTextAlignment(@NotNull TextAlignment textAlignment) {
        this.textAlignment = textAlignment;
    }

    /**
     * @return the hotkey code point, or {@link #NO_HOTKEY}
     */
    public final int getHotkey() {
        return this.hotkey;
    }

    /**
     * Sets the hotkey: a typed character, compared without case, that activates the widget.
     *
     * @param hotkey the code point, or {@link #NO_HOTKEY}
     */
    public final void setHotkey(int hotkey) {
        this.hotkey = hotkey;
    }

    /**
     * @return {@code true} if Enter activates the widget when no focused widget takes it, {@code false} otherwise
     */
    public final boolean isDefault() {
        return this.defaultWidget;
    }

    /**
     * Sets whether Enter activates the widget when no focused widget takes it.
     *
     * @param defaultWidget {@code true} for the default widget of its layer
     */
    public final void setDefault(boolean defaultWidget) {
        this.defaultWidget = defaultWidget;
    }

    /**
     * @return {@code true} if Escape activates the widget, {@code false} otherwise
     */
    public final boolean isCancel() {
        return this.cancelWidget;
    }

    /**
     * Sets whether Escape activates the widget.
     *
     * @param cancelWidget {@code true} for the cancel widget of its layer
     */
    public final void setCancel(boolean cancelWidget) {
        this.cancelWidget = cancelWidget;
    }

    /**
     * @return {@code true} if the pointer hovers the widget, {@code false} otherwise
     */
    public final boolean isHovered() {
        return this.hovered;
    }

    /**
     * @return {@code true} if the widget holds a press, {@code false} otherwise
     */
    public final boolean isPressed() {
        return this.pressed;
    }

    /**
     * @return {@code true} if the widget has the focus, {@code false} otherwise
     */
    public final boolean isFocused() {
        return this.focused;
    }

    /**
     * @return {@code true} if the widget takes presses, {@code false} otherwise
     */
    public boolean isPressable() {
        return false;
    }

    /**
     * @return {@code true} if the widget takes the focus, {@code false} otherwise
     */
    public boolean isFocusable() {
        return false;
    }

    /**
     * Returns whether pointer presses of any button on the widget belong to it, so they do not reach what lies under its layer, for example a
     * HUD panel over the world view. The default is {@code false}: a dialog widget takes only the presses it acts on.
     *
     * @return {@code true} if the widget takes every press on it, {@code false} otherwise
     */
    public boolean isSolid() {
        return false;
    }

    /**
     * @return {@code true} if the widget shows a part over the other widgets (an open list), {@code false} otherwise
     */
    public boolean isOverlayOpen() {
        return false;
    }

    final void setHovered(boolean hovered) {
        this.hovered = hovered;
    }

    final void setPressed(boolean pressed) {
        this.pressed = pressed;
    }

    final void setFocused(boolean focused) {
        this.focused = focused;

        if (!focused) {
            this.onFocusLost();
        }
    }

    final void setParent(@Nullable Container parent) {
        this.parent = parent;
    }


    /**
     * Checks whether a point is on the widget.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the point is inside the widget's bounds, {@code false} otherwise
     */
    public boolean contains(float x, float y) {
        return x >= 0 && y >= 0 && x < this.width && y < this.height;
    }

    /**
     * Checks whether a point of the layer lies on the widget.
     *
     * @param x the x relative to the root of the widget's tree (its layer)
     * @param y the y relative to the root of the widget's tree (its layer)
     * @return {@code true} if the widget is shown and contains the point, {@code false} otherwise
     */
    public final boolean isAt(float x, float y) {
        return this.isShown() && this.contains(x - this.getLeft(), y - this.getTop());
    }

    /**
     * Called after the bounds changed. The default does nothing; a container lays out its children.
     */
    protected void onBoundsChanged() {
    }

    /**
     * Called when a left press goes to the widget.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the press itself activates the widget (the layer reports it), {@code false} otherwise
     */
    protected boolean onPressed(float x, float y) {
        return false;
    }

    /**
     * Called when the pointer moves while the widget holds the press.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    protected void onDragged(float x, float y) {
    }

    /**
     * Called when the press of the widget is released on it.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the release activates the widget (the layer reports it), {@code false} otherwise
     */
    protected boolean onReleased(float x, float y) {
        return this.activate();
    }

    /**
     * Called when the pointer moves over the widget while it is hovered and holds no press.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    protected void onPointerMoved(float x, float y) {
    }

    /**
     * Called when the widget loses the focus.
     */
    protected void onFocusLost() {
    }

    /**
     * Called when this widget has taken the place of another widget of its layer ({@link UiLayer#replaceWidget}), after the shared state moved
     * over; a subclass takes over its own state from the replaced widget here.
     *
     * @param replaced the replaced widget, no longer in the layer
     */
    protected void onReplacing(@NotNull Widget replaced) {
    }

    /**
     * Activates the widget: a released press, Enter on the focused widget or its hotkey.
     *
     * @return {@code true} if the layer reports the activation, {@code false} otherwise
     */
    public boolean activate() {
        return true;
    }

    /**
     * Takes a key while the widget has the focus.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    public boolean handleKey(@NotNull UiKey key) {
        return false;
    }

    /**
     * Takes a typed character while the widget has the focus.
     *
     * @param codePoint the character
     * @return {@code true} if the widget used the character, {@code false} to let the layer handle it
     */
    public boolean handleCharacter(int codePoint) {
        return false;
    }

    /**
     * Takes wheel steps while the widget is hovered or focused.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} if the widget used the steps, {@code false} otherwise
     */
    public boolean handleWheel(int steps) {
        return false;
    }

    /**
     * Draws the widget and, for a container, its children when it is visible.
     *
     * @param canvas  the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param theme   the theme
     * @param originX the left edge of the parent on the canvas
     * @param originY the top edge of the parent on the canvas
     * @throws WidgetDrawException if a resource the widget or a child draws cannot be read
     */
    public final void draw(@NotNull Canvas canvas, @NotNull Theme theme, float originX, float originY) {
        if (!this.isVisible()) {
            return;
        }

        float left = originX + this.x;
        float top = originY + this.y;

        this.drawWidget(canvas, theme, left, top);
        this.drawChildren(canvas, theme, left, top);
    }

    /**
     * Draws the widget itself, without its children.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     * @throws WidgetDrawException if a resource the widget draws (an image, a sheet frame) cannot be read
     */
    protected abstract void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y);

    /**
     * Draws the part of the widget shown over all widgets of its layer; called after every widget is drawn. The default draws nothing.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     * @throws WidgetDrawException if a resource the overlay draws cannot be read
     */
    protected void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
    }

    void drawChildren(@NotNull Canvas canvas, @NotNull Theme theme, float left, float top) {
    }

    /**
     * Draws a text in an area of the widget, vertically centred and aligned as the widget's text alignment says, in the theme's font.
     *
     * @param canvas the canvas
     * @param theme  the theme
     * @param text   the one-line text
     * @param x      the left edge of the area
     * @param y      the top edge of the area
     * @param width  the width of the area
     * @param height the height of the area
     * @param color  the packed text colour
     */
    public final void drawText(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull String text, float x, float y, float width, float height,
                               int color) {
        Font font = theme.get(FONT);
        float textWidth = font.measure(text);
        float left = switch (this.textAlignment) {
            case LEFT -> x;
            case CENTER -> x + (width - textWidth) / HALF;
            case RIGHT -> x + width - textWidth;
        };

        font.draw(canvas, text, left, y + (height - font.getLineHeight()) / HALF, color);
    }

    /**
     * Returns the text colour of the widget's state: disabled, hovered or plain.
     *
     * @param theme the theme
     * @return the packed text colour
     */
    public final int getTextColor(@NotNull Theme theme) {
        if (!this.enabled) {
            return theme.getColor(DISABLED_TEXT_COLOR);
        }

        return theme.getColor(this.hovered ? HIGHLIGHT_TEXT_COLOR : TEXT_COLOR);
    }
}
