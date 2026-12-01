package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.CheckBox;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.Label;
import org.fogofwarlabs.sc4j.engine.client.ui.ListBox;
import org.fogofwarlabs.sc4j.engine.client.ui.Panel;
import org.fogofwarlabs.sc4j.engine.client.ui.ScrollBar;
import org.fogofwarlabs.sc4j.engine.client.ui.TextInput;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the engine's default widget of each {@link ControlKind}: panels (also for animations and a game's own controls), labels, buttons,
 * check boxes and option buttons, lists, combo boxes, text inputs and scroll bars.
 */
public final class DefaultWidgetFactory implements WidgetFactory {
    private final int rowHeight;

    /**
     * Creates a {@link DefaultWidgetFactory} instance.
     *
     * @param rowHeight the row height of lists and combo boxes, usually the line height of the theme's font
     */
    public DefaultWidgetFactory(int rowHeight) {
        this.rowHeight = rowHeight;
    }


    /**
     * Creates the widget of a definition, without its children.
     *
     * @param definition the control definition
     * @return the created {@link Widget} instance
     */
    @Override
    public @NotNull Widget createWidget(@NotNull ControlDefinition definition) {
        return switch (definition.getKind()) {
            case PANEL, ANIMATION, CUSTOM -> new Panel(definition);
            case LABEL -> new Label(definition);
            case BUTTON -> new Button(definition);
            case CHECK_BOX -> new CheckBox(definition, false);
            case OPTION_BUTTON -> new CheckBox(definition, true);
            case LIST_BOX -> new ListBox(definition, this.rowHeight);
            case COMBO_BOX -> new ComboBox(definition, this.rowHeight);
            case TEXT_INPUT -> new TextInput(definition);
            case SCROLL_BAR -> new ScrollBar(definition);
        };
    }
}
