package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.UiListener;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Builds the widgets of a {@link DialogDefinition} into a {@link UiLayer}: one data source of the toolkit beside widgets built in code. Each
 * control becomes the widget its {@link WidgetFactory} creates, at the bounds and in the state the definition gives, with its children in a
 * container.
 */
public final class DialogBuilder {
    private final @NotNull WidgetFactory factory;

    /**
     * Creates a {@link DialogBuilder} instance.
     *
     * @param factory the factory of the widgets
     */
    public DialogBuilder(@NotNull WidgetFactory factory) {
        this.factory = factory;
    }


    /**
     * Builds a layer of a dialog definition, at the position and size the definition gives.
     *
     * @param definition the dialog definition
     * @param theme      the theme its widgets draw in
     * @param listener   the receiver of activations
     * @param modal      {@code true} if the layer takes all input while on a stack
     * @return the built layer
     * @throws IllegalArgumentException if a control with children is not built as a container
     */
    public @NotNull UiLayer build(@NotNull DialogDefinition definition, @NotNull Theme theme, @NotNull UiListener listener, boolean modal) {
        UiLayer layer = new UiLayer(definition.getName(), theme, listener, modal);

        this.fill(layer, definition);

        return layer;
    }

    /**
     * Builds the widgets of a dialog definition into an empty layer, for example of a game's own layer class, and gives the layer the position
     * and size the definition gives.
     *
     * @param layer      the empty layer
     * @param definition the dialog definition
     * @throws IllegalArgumentException if the layer has widgets, or a control with children is not built as a container
     */
    public void fill(@NotNull UiLayer layer, @NotNull DialogDefinition definition) {
        if (!layer.getChildren().isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The layer {0} has widgets already.", layer.getName());
        }

        layer.setBounds(definition.getX(), definition.getY(), definition.getWidth(), definition.getHeight());

        for (ControlDefinition control : definition.getControls()) {
            layer.add(this.buildWidget(control));
        }
    }

    private @NotNull Widget buildWidget(@NotNull ControlDefinition definition) {
        Widget widget = this.factory.createWidget(definition);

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
