package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Creates the widget of a control of one {@link ControlKind} and sets it up from the kind's own properties of the definition. The
 * {@link DialogBuilder} applies the rest of the definition afterwards: id, name, bounds, text, alignment, the common properties and the children;
 * a definition with children needs a {@link org.fogofwarlabs.sc4j.engine.client.ui.Container}. A kind declares its factory, or the client binds
 * one in a {@link WidgetFactoryRegistry}.
 */
@FunctionalInterface
public interface WidgetFactory {
    /**
     * Creates the widget of a definition, without its children.
     *
     * @param definition the control definition
     * @param builder    the builder that builds the dialog: its context and pictures
     * @return the created {@link Widget} instance
     * @throws IOException if a resource the widget needs, such as its picture, cannot be read
     */
    @NotNull Widget createWidget(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) throws IOException;
}
