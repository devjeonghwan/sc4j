package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextLayout;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.ColorBoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the lines of a tooltip and draws them in the theme's {@link #STYLE} box, padded by {@link #PADDING}, next to an anchor rectangle.
 * <p>
 * The box stands {@link #GAP} above the anchor, or that gap below it when it does not fit above, moved to stay on the canvas. Its left side
 * stands at the anchor's left side, moved left as far as it needs to stay on the canvas. A line wider than the theme's {@link #MAXIMUM_WIDTH}
 * wraps into more lines of its colour.
 * <p>
 * A line keeps the text it is given until the tooltip is cleared, so a reused text buffer must not change before the drawing. When and how many
 * tooltips are shown is up to the code that draws them.
 */
public class Tooltip {
    private static final int BOX_COLOR = 0x000000D0;
    private static final int BOX_FRAME_COLOR = 0x8090A0FF;
    private static final float BOX_FRAME_THICKNESS = 1;

    /**
     * The box of tooltips.
     */
    public static final @NotNull StyleKey<BoxStyle> STYLE = StyleKey.of("tooltip", new ColorBoxStyle(BOX_COLOR, BOX_FRAME_COLOR, BOX_FRAME_THICKNESS));
    /**
     * The padding between a tooltip's box and its text in logical units, at least the box's border.
     */
    public static final @NotNull StyleKey<Float> PADDING = StyleKey.of("tooltip-padding", 4f);
    /**
     * The gap between a tooltip's box and its anchor in logical units.
     */
    public static final @NotNull StyleKey<Float> GAP = StyleKey.of("tooltip-gap", 4f);
    /**
     * The widest line of a tooltip's text in logical units, or none for lines that never wrap.
     */
    public static final @NotNull StyleKey<Float> MAXIMUM_WIDTH = StyleKey.of("tooltip-maximum-width", null);

    private static final int INITIAL_LINES = 4;

    private final @NotNull Font font;

    private final @NotNull List<@NotNull CharSequence> texts;
    private int @NotNull [] colors;

    private final @NotNull List<@NotNull CharSequence> rowTexts;
    private int @NotNull [] rowColors;

    /**
     * Creates a {@link Tooltip} instance without lines.
     *
     * @param font the font of the lines
     */
    public Tooltip(@NotNull Font font) {
        this.font = font;

        this.texts  = new ArrayList<>(INITIAL_LINES);
        this.colors = new int[INITIAL_LINES];

        this.rowTexts  = new ArrayList<>(INITIAL_LINES);
        this.rowColors = new int[INITIAL_LINES];
    }

    /**
     * Removes every line.
     */
    public void clear() {
        this.texts.clear();
    }

    /**
     * Adds a line under the others; an empty text adds nothing.
     *
     * @param text  the text, kept until the tooltip is cleared
     * @param color the packed {@code 0xRRGGBBAA} colour of the text
     */
    public void addLine(@NotNull CharSequence text, int color) {
        if (text.isEmpty()) {
            return;
        }

        int line = this.texts.size();

        if (line == this.colors.length) {
            this.colors = Arrays.copyOf(this.colors, line * 2);
        }

        this.texts.add(text);
        this.colors[line] = color;
    }

    /**
     * Draws the lines in the theme's tooltip box next to an anchor rectangle; a tooltip without lines draws nothing.
     *
     * @param canvas the canvas, between its begin and end
     * @param theme  the theme whose tooltip box, padding, gap and maximum width the tooltip takes
     * @param left   the left coordinate of the anchor
     * @param top    the top coordinate of the anchor
     * @param bottom the bottom coordinate of the anchor
     */
    public void draw(@NotNull Canvas canvas, @NotNull Theme theme, float left, float top, float bottom) {
        if (this.texts.isEmpty()) {
            return;
        }

        this.wrapRows(theme.find(MAXIMUM_WIDTH));

        float padding = theme.getSize(PADDING);
        float gap = theme.getSize(GAP);
        float lineHeight = this.font.getLineHeight();
        float textWidth = 0;

        for (int row = 0; row < this.rowTexts.size(); row++) {
            textWidth = Math.max(textWidth, this.font.measure(this.rowTexts.get(row)));
        }

        float width = textWidth + 2 * padding;
        float height = this.rowTexts.size() * lineHeight + 2 * padding;
        float above = top - gap - height;
        float x = Math.max(Math.min(left, canvas.getWidth() - width), 0);
        float y = above >= 0 ? above : Math.max(Math.min(bottom + gap, canvas.getHeight() - height), 0);

        theme.get(STYLE).draw(canvas, x, y, width, height);

        for (int row = 0; row < this.rowTexts.size(); row++) {
            this.font.draw(canvas, this.rowTexts.get(row), x + padding, y + padding + row * lineHeight, this.rowColors[row]);
        }
    }

    /**
     * Fills the drawn rows from the lines, a line wider than a maximum width broken into rows of its colour.
     *
     * @param maximumWidth the widest row, or {@code null} for lines that never wrap
     */
    private void wrapRows(@Nullable Float maximumWidth) {
        this.rowTexts.clear();

        for (int line = 0; line < this.texts.size(); line++) {
            CharSequence text = this.texts.get(line);
            int color = this.colors[line];

            if (maximumWidth == null || this.font.measure(text) <= maximumWidth) {
                this.addRow(text, color);

                continue;
            }

            for (String row : new TextLayout(this.font, maximumWidth).wrap(text.toString())) {
                this.addRow(row, color);
            }
        }
    }

    private void addRow(@NotNull CharSequence text, int color) {
        int row = this.rowTexts.size();

        if (row == this.rowColors.length) {
            this.rowColors = Arrays.copyOf(this.rowColors, row * 2);
        }

        this.rowTexts.add(text);
        this.rowColors[row] = color;
    }
}
