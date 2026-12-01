package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the widget of each control definition when a {@link DialogBuilder} builds a dialog; a game wraps {@link DefaultWidgetFactory} to
 * build its own widgets ({@link ControlKind#CUSTOM}). A definition with children needs a {@link org.fogofwarlabs.sc4j.engine.client.ui.Container}.
 */
@FunctionalInterface
public interface WidgetFactory {
    /**
     * Creates the widget of a definition, without its children.
     *
     * @param definition the control definition
     * @return the created {@link Widget} instance
     */
    @NotNull Widget createWidget(@NotNull ControlDefinition definition);
}
