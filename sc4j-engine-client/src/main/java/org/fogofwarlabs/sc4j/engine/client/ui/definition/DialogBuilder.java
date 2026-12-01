package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Builds the widgets of a {@link DialogDefinition} into a {@link UiLayer}: the definition layer over the code-first toolkit. Each control
 * becomes the widget its kind's {@link WidgetFactory} creates; the builder then applies the rest of the definition through the widget's code
 * API: id, name, bounds, text and alignment when the definition has them, the common properties ({@link ControlProperties#COMMON}: hotkey,
 * default and cancel flags, hidden, disabled) and the children, in a container. Factories read the row height of lists and the pictures of the
 * builder.
 */
public final class DialogBuilder {
    private final int rowHeight;
    private final @Nullable PictureRenderer pictures;

    /**
     * Creates a {@link DialogBuilder} instance without pictures: a control with a picture fails to build.
     *
     * @param rowHeight the row height of lists and combo boxes, usually the line height of the theme's font
     */
    public DialogBuilder(int rowHeight) {
        this(rowHeight, null);
    }

    /**
     * Creates a {@link DialogBuilder} instance.
     *
     * @param rowHeight the row height of lists and combo boxes, usually the line height of the theme's font
     * @param pictures  the renderer whose provider holds the pictures of controls, or {@code null} for none
     */
    public DialogBuilder(int rowHeight, @Nullable PictureRenderer pictures) {
        this.rowHeight = rowHeight;
        this.pictures  = pictures;
    }

    /**
     * @return the row height of lists and combo boxes
     */
    public int getRowHeight() {
        return this.rowHeight;
    }


    /**
     * Loads the picture of a control as a texture of the builder's picture renderer, which keeps it.
     *
     * @param key the picture's resource key
     * @return the texture
     * @throws IOException if the builder has no pictures or the picture cannot be read
     */
    public @NotNull Texture loadImage(@NotNull ResourceKey key) throws IOException {
        PictureRenderer current = this.pictures;

        if (current == null) {
            throw Exceptions.newIOException("The dialog builder has no pictures for {0}.", key);
        }

        return current.getTexture(current.getPicture(key), PictureRenderer.NO_TEAM_COLOR);
    }

    /**
     * Builds a layer of a dialog definition, at the position and size the definition gives.
     *
     * @param definition the dialog definition
     * @param theme      the theme its widgets draw in
     * @param modal      {@code true} if the layer takes all input while on a stack
     * @return the built layer
     * @throws IOException              if a picture of a control cannot be read
     * @throws IllegalArgumentException if a control with children is not built as a container
     */
    public @NotNull UiLayer build(@NotNull DialogDefinition definition, @NotNull Theme theme, boolean modal) throws IOException {
        UiLayer layer = new UiLayer(definition.getName(), theme, modal);

        this.fill(layer, definition);

        return layer;
    }

    /**
     * Builds the widgets of a dialog definition into an empty layer, for example of a game's own layer class, and gives the layer the position
     * and size the definition gives.
     *
     * @param layer      the empty layer
     * @param definition the dialog definition
     * @throws IOException              if a picture of a control cannot be read
     * @throws IllegalArgumentException if the layer has widgets, or a control with children is not built as a container
     */
    public void fill(@NotNull UiLayer layer, @NotNull DialogDefinition definition) throws IOException {
        if (!layer.getChildren().isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The layer {0} has widgets already.", layer.getName());
        }

        layer.setBounds(definition.getX(), definition.getY(), definition.getWidth(), definition.getHeight());

        for (ControlDefinition control : definition.getControls()) {
            layer.add(this.buildWidget(control));
        }
    }

    /**
     * Builds the widget of one control with its children, for example to put it into a game's own container.
     *
     * @param definition the control definition
     * @return the built widget
     * @throws IOException              if a picture of the control or a child cannot be read
     * @throws IllegalArgumentException if a control with children is not built as a container
     */
    public @NotNull Widget buildWidget(@NotNull ControlDefinition definition) throws IOException {
        Widget widget = definition.getKind().getFactory().createWidget(definition, this);
        String text = definition.getText();
        Integer hotkey = definition.find(ControlProperties.HOTKEY);

        widget.setId(definition.getId());
        widget.setName(definition.getName());
        widget.setBounds(definition.getX(), definition.getY(), definition.getWidth(), definition.getHeight());

        if (text != null) {
            widget.setText(text);
        }

        widget.setTextAlignment(definition.getTextAlignment());
        widget.setHotkey(hotkey != null ? hotkey : Widget.NO_HOTKEY);
        widget.setDefault(definition.get(ControlProperties.DEFAULT, false));
        widget.setCancel(definition.get(ControlProperties.CANCEL, false));
        widget.setVisible(!definition.get(ControlProperties.HIDDEN, false));
        widget.setEnabled(!definition.get(ControlProperties.DISABLED, false));

        if (definition.getChildren().isEmpty()) {
            return widget;
        }

        if (!(widget instanceof Container container)) {
            throw Exceptions.newIllegalArgumentException("The control {0} has children but is not built as a container.", definition.getId());
        }

        for (ControlDefinition child : definition.getChildren()) {
            container.add(this.buildWidget(child));
        }

        return widget;
    }
}
