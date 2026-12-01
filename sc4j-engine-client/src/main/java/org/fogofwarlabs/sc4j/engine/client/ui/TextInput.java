package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditKey;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;

/**
 * Edits a one-line text through a {@link TextEditModel}: typed characters insert at the cursor, Backspace and Delete remove around it, Left,
 * Right, Home and End move it, each over a whole code point. A press focuses the input. The {@value #MAXIMUM_LENGTH_ATTRIBUTE} attribute limits
 * the length in code points. Its look is the theme's {@link #SKIN}.
 */
public class TextInput extends Widget {
    /**
     * The attribute holding the most code points the text takes.
     */
    public static final @NotNull String MAXIMUM_LENGTH_ATTRIBUTE = "maximumLength";

    /**
     * The look of text inputs.
     */
    public static final @NotNull StyleKey<WidgetSkin<TextInput>> SKIN = StyleKey.of("text-input-skin", TextInput::drawPlain);

    private static final int FIRST_PRINTABLE = 0x20;
    private static final float TEXT_INSET = 3;
    private static final float CURSOR_WIDTH = 1;
    private static final float HALF = 2;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull TextInput input, float x, float y) {
        Font font = theme.get(FONT);
        float width = input.getWidth();
        float height = input.getHeight();
        int color = theme.getColor(input.isEnabled() ? TEXT_COLOR : DISABLED_TEXT_COLOR);
        float inset = getFieldInset(theme, TEXT_INSET);
        float textTop = y + (height - font.getLineHeight()) / HALF;

        drawFieldBackground(canvas, theme, x, y, width, height);
        canvas.setClip((int) (x + inset), (int) y, (int) (width - 2 * inset), (int) height);
        font.draw(canvas, input.getText(), x + inset, textTop, color);

        if (input.isFocused()) {
            float cursorLeft = x + inset + font.measure(input.getText().substring(0, input.getCursor()));

            canvas.fillRectangle(cursorLeft, textTop, CURSOR_WIDTH, font.getLineHeight(), theme.getColor(FOCUS_COLOR));
        }

        canvas.setClip(0, 0, -1, -1);
        drawFieldOutline(canvas, theme, x, y, width, height, input.isFocused());
    }


    private final @NotNull TextEditModel model;

    /**
     * Creates an empty {@link TextInput} instance built in code.
     *
     * @param maximumLength the most code points the text takes, or {@link TextEditModel#UNLIMITED}
     */
    public TextInput(int maximumLength) {
        this.model = new TextEditModel("", maximumLength, "");
    }

    /**
     * Creates a {@link TextInput} instance with the cursor after the definition's text.
     *
     * @param definition the control definition
     * @throws NumberFormatException if the {@value #MAXIMUM_LENGTH_ATTRIBUTE} attribute is not a number
     */
    public TextInput(@NotNull ControlDefinition definition) {
        super(definition);

        String definedText = definition.getText();
        String maximumLength = definition.getAttributes().get(MAXIMUM_LENGTH_ATTRIBUTE);
        int limit = maximumLength == null ? TextEditModel.UNLIMITED : Integer.parseInt(maximumLength);

        this.model = new TextEditModel(definedText != null ? definedText : "", limit, "");
    }

    /**
     * @return the cursor position, a UTF-16 index of the text on a code point boundary
     */
    public final int getCursor() {
        return this.model.getCaret();
    }

    /**
     * Sets the text and moves the cursor after it.
     *
     * @param text the text
     */
    @Override
    public void setText(@NotNull String text) {
        super.setText(text);

        this.model.setText(text);
    }

    /**
     * @return {@code true} always: a text input takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a text input takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }


    /**
     * Activates the widget: a text input reports no activation, so Enter reaches the layer's default widget.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes a key while the widget has the focus: the editing and cursor keys.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        TextEditKey editing = switch (key) {
            case BACKSPACE -> TextEditKey.BACKSPACE;
            case DELETE -> TextEditKey.DELETE;
            case LEFT -> TextEditKey.LEFT;
            case RIGHT -> TextEditKey.RIGHT;
            case HOME -> TextEditKey.HOME;
            case END -> TextEditKey.END;
            default -> null;
        };

        if (editing == null) {
            return false;
        }

        if (this.model.press(editing)) {
            super.setText(this.model.getText());
        }

        return true;
    }

    /**
     * Takes a typed character while the widget has the focus: a printable character inserts at the cursor while the text has fewer code points
     * than its limit.
     *
     * @param codePoint the character
     * @return {@code true} if the widget used the character, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleCharacter(int codePoint) {
        if (codePoint < FIRST_PRINTABLE || Character.isISOControl(codePoint)) {
            return false;
        }

        if (this.model.type(codePoint)) {
            super.setText(this.model.getText());
        }

        return true;
    }

    /**
     * Draws the widget itself through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }
}
