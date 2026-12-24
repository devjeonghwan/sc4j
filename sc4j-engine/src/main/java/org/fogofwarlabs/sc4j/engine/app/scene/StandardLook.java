package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.hud.HudText;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;

/**
 * Holds how the engine's default scenes look without pictures of a mod: the default {@link ClientLook}. Its font is the JDK's logical
 * {@value #FONT_NAME} font rasterized at {@value #FONT_SIZE} pixels for the printable ASCII and Latin-1 characters, every character of the
 * engine's texts in the run's locale and in the other locales the builder sets and every character of the texts a mod adds, drawn pixel snapped by
 * default ({@link TextStyle#isPixelSnapped}); the menus are drawn in the toolkit's plain colours, the world without pictures
 * ({@link StandardGameWorld}) and the scenes play no sound and no music. A {@link Builder} sets the other locales, the mod's texts, the shown names
 * of the content, the hotkeys of the command card and the team colours; each one not set is none or the {@link ClientLook} default.
 */
public class StandardLook implements ClientLook {
    /**
     * The JDK logical font the look rasterizes.
     */
    public static final @NotNull String FONT_NAME = "Dialog";
    /**
     * The size of the rasterized font in pixels.
     */
    public static final int FONT_SIZE = 14;

    private static final int FIRST_ASCII = 0x20;
    private static final int LAST_ASCII = 0x7E;
    private static final int FIRST_LATIN = 0xA0;
    private static final int LAST_LATIN = 0xFF;

    private static final int SHEET_COLUMNS = 32;
    private static final int CELL_MARGIN = 2;

    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int ALPHA_SHIFT = 24;

    /**
     * Builds {@link StandardLook} instances.
     */
    public static final class Builder {
        private final @NotNull GraphicsDevice device;
        private final @NotNull Locale locale;

        private @NotNull List<@NotNull Locale> locales;
        private @NotNull List<@NotNull String> texts;
        private @Nullable ContentNames names;
        private @Nullable Supplier<@NotNull CommandHotkeys> hotkeys;
        private @Nullable List<@NotNull Integer> teamColors;

        /**
         * Creates a {@link Builder} instance of a look without texts of a mod and with the {@link ClientLook} default names, hotkeys and team
         * colours.
         *
         * @param device the device of the canvas the scenes draw on
         * @param locale the run's locale
         */
        public Builder(@NotNull GraphicsDevice device, @NotNull Locale locale) {
            this.device = device;
            this.locale = locale;

            this.locales    = List.of();
            this.texts      = List.of();
            this.names      = null;
            this.hotkeys    = null;
            this.teamColors = null;
        }

        /**
         * Sets the other locales whose engine texts the font holds too, the locales the run may change to ({@link ModContext#setLocale}).
         *
         * @param locales the other locales, copied
         * @return this instance for chaining
         */
        public @NotNull Builder setLocales(@NotNull Collection<@NotNull Locale> locales) {
            this.locales = List.copyOf(locales);

            return this;
        }

        /**
         * Sets the texts of the mod whose characters the font holds too, such as the labels of its own scenes.
         *
         * @param texts the mod's texts, copied
         * @return this instance for chaining
         */
        public @NotNull Builder setTexts(@NotNull Collection<@NotNull String> texts) {
            this.texts = List.copyOf(texts);

            return this;
        }

        /**
         * Sets the shown names of the content.
         *
         * @param names the shown names
         * @return this instance for chaining
         */
        public @NotNull Builder setNames(@NotNull ContentNames names) {
            this.names = names;

            return this;
        }

        /**
         * Sets how the hotkeys of the default command card are created.
         *
         * @param hotkeys creates the hotkeys of one command card
         * @return this instance for chaining
         */
        public @NotNull Builder setHotkeys(@NotNull Supplier<@NotNull CommandHotkeys> hotkeys) {
            this.hotkeys = hotkeys;

            return this;
        }

        /**
         * Sets the team colours of the players by colour index.
         *
         * @param teamColors the colours, packed {@code 0xRRGGBB}, copied
         * @return this instance for chaining
         * @throws IllegalArgumentException if no colour is given
         */
        public @NotNull Builder setTeamColors(@NotNull List<@NotNull Integer> teamColors) {
            if (teamColors.isEmpty()) {
                throw Exceptions.newIllegalArgumentException("A look needs at least one team colour.");
            }

            this.teamColors = List.copyOf(teamColors);

            return this;
        }

        /**
         * Builds a {@link StandardLook} instance: rasterizes its font for the texts of the locales and the mod's texts and uploads it to the
         * device.
         *
         * @return the built {@link StandardLook} instance
         */
        public @NotNull StandardLook build() {
            return new StandardLook(this);
        }
    }

    /**
     * Rasterizes the default font face for the texts of a locale.
     *
     * @param locale the locale of the shown texts
     * @return the created {@link FontFace} instance
     */
    public static @NotNull FontFace createFontFace(@NotNull Locale locale) {
        return createFontFace(locale, List.of());
    }

    /**
     * Rasterizes the default font face for the texts of a locale and the texts of a mod, such as the labels of its own scenes.
     *
     * @param locale the locale of the shown texts
     * @param texts  the mod's texts whose characters the face holds too
     * @return the created {@link FontFace} instance
     */
    public static @NotNull FontFace createFontFace(@NotNull Locale locale, @NotNull Collection<@NotNull String> texts) {
        return createFontFace(List.of(locale), texts);
    }

    private static @NotNull FontFace createFontFace(@NotNull List<@NotNull Locale> locales, @NotNull Collection<@NotNull String> texts) {
        java.awt.Font font = new java.awt.Font(FONT_NAME, java.awt.Font.PLAIN, FONT_SIZE);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D probeGraphics = probe.createGraphics();

        probeGraphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        FontMetrics metrics = probeGraphics.getFontMetrics(font);
        FontRenderContext context = probeGraphics.getFontRenderContext();
        List<Integer> characters = collectCharacters(locales, texts, font);
        List<GlyphVector> shapes = new ArrayList<>(characters.size());
        List<Rectangle> boxes = new ArrayList<>(characters.size());
        int boxWidth = 0;
        int boxHeight = 0;

        probeGraphics.dispose();

        for (int character : characters) {
            GlyphVector shape = font.createGlyphVector(context, Character.toString(character));
            Rectangle box = shape.getPixelBounds(context, 0, 0);

            shapes.add(shape);
            boxes.add(box);

            if (!box.isEmpty()) {
                boxWidth  = Math.max(boxWidth, box.width);
                boxHeight = Math.max(boxHeight, box.height);
            }
        }

        int lineHeight = metrics.getAscent() + metrics.getDescent();
        int cellWidth = boxWidth + 2 * CELL_MARGIN;
        int cellHeight = boxHeight + 2 * CELL_MARGIN;
        int rows = (characters.size() + SHEET_COLUMNS - 1) / SHEET_COLUMNS;
        BufferedImage sheet = new BufferedImage(cellWidth * SHEET_COLUMNS, cellHeight * Math.max(rows, 1), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = sheet.createGraphics();
        List<FontGlyph> glyphs = new ArrayList<>(characters.size());

        graphics.setColor(new Color(TEXT_COLOR, true));
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // Every glyph's pixel box starts a margin inside its cell, so no glyph reaches the cell of another.
        for (int index = 0; index < characters.size(); index++) {
            int cellX = index % SHEET_COLUMNS * cellWidth;
            int cellY = index / SHEET_COLUMNS * cellHeight;
            Rectangle box = boxes.get(index);

            graphics.drawGlyphVector(shapes.get(index), cellX + CELL_MARGIN - box.x, cellY + CELL_MARGIN - box.y);
        }

        graphics.dispose();

        int[] colors = sheet.getRGB(0, 0, sheet.getWidth(), sheet.getHeight(), null, 0, sheet.getWidth());
        byte[] coverage = new byte[colors.length];

        for (int index = 0; index < colors.length; index++) {
            coverage[index] = (byte) (colors[index] >>> ALPHA_SHIFT);
        }

        for (int index = 0; index < characters.size(); index++) {
            int codePoint = characters.get(index);
            Rectangle box = boxes.get(index);

            glyphs.add(createGlyph(colors, sheet.getWidth(), codePoint, index % SHEET_COLUMNS * cellWidth, index / SHEET_COLUMNS * cellHeight,
                                   cellWidth, cellHeight, CELL_MARGIN - box.x, CELL_MARGIN - box.y - metrics.getAscent(),
                                   metrics.charWidth(codePoint)));
        }

        return new FontFace(lineHeight, PixelStorage.ofAlpha(sheet.getWidth(), sheet.getHeight(), coverage), glyphs);
    }

    private static @NotNull List<@NotNull Integer> collectCharacters(@NotNull List<@NotNull Locale> locales,
                                                                     @NotNull Collection<@NotNull String> texts, java.awt.@NotNull Font font) {
        TreeSet<Integer> characters = new TreeSet<>();

        for (int character = FIRST_ASCII; character <= LAST_ASCII; character++) {
            characters.add(character);
        }

        for (int character = FIRST_LATIN; character <= LAST_LATIN; character++) {
            characters.add(character);
        }

        for (Locale locale : locales) {
            AppTexts appTexts = new AppTexts(locale);
            HudTexts hudTexts = new HudTexts(locale);

            for (AppText text : AppText.values()) {
                appTexts.get(text).codePoints().forEach(characters::add);
            }

            for (HudText text : HudText.values()) {
                hudTexts.get(text).codePoints().forEach(characters::add);
            }
        }

        for (String text : texts) {
            text.codePoints().forEach(characters::add);
        }

        characters.removeIf(character -> Character.isISOControl(character) || !font.canDisplay(character));

        return new ArrayList<>(characters);
    }

    private static @NotNull FontGlyph createGlyph(int @NotNull [] colors, int sheetWidth, int codePoint, int cellX, int cellY,
                                                  int cellWidth, int cellHeight, int penX, int lineTop, int advance) {
        int left = cellWidth;
        int top = cellHeight;
        int right = -1;
        int bottom = -1;

        for (int y = 0; y < cellHeight; y++) {
            for (int x = 0; x < cellWidth; x++) {
                if (colors[(cellY + y) * sheetWidth + cellX + x] >>> ALPHA_SHIFT != 0) {
                    left   = Math.min(left, x);
                    top    = Math.min(top, y);
                    right  = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
        }

        if (right < 0) {
            return new FontGlyph(codePoint, advance, 0, 0, 0, 0, cellX, cellY);
        }

        return new FontGlyph(codePoint, advance, left - penX, top - lineTop, right - left + 1, bottom - top + 1, cellX + left, cellY + top);
    }


    private final @NotNull BitmapFont font;

    private final @Nullable ContentNames names;
    private final @Nullable Supplier<@NotNull CommandHotkeys> hotkeys;
    private final @Nullable List<@NotNull Integer> teamColors;

    /**
     * Creates a {@link StandardLook} instance with the {@link ClientLook} default names, hotkeys and team colours: rasterizes its font for the
     * texts of a locale and uploads it to the device.
     *
     * @param device the device of the canvas the scenes draw on
     * @param locale the run's locale
     */
    public StandardLook(@NotNull GraphicsDevice device, @NotNull Locale locale) {
        this(new Builder(device, locale));
    }

    /**
     * Creates a {@link StandardLook} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    protected StandardLook(@NotNull Builder builder) {
        List<Locale> locales = new ArrayList<>(1 + builder.locales.size());

        locales.add(builder.locale);
        locales.addAll(builder.locales);

        this.font = new BitmapFont(builder.device, createFontFace(locales, builder.texts), BitmapFont.NO_KERNING,
                                   TextStyle.builder().setPixelSnapped(true).build());

        this.names      = builder.names;
        this.hotkeys    = builder.hotkeys;
        this.teamColors = builder.teamColors;
    }

    /**
     * @return the font of the menus and the HUD texts
     */
    @Override
    public @NotNull Font getFont() {
        return this.font;
    }

    /**
     * Returns the shown names of the content: the names the builder set, or the {@link ClientLook} default.
     *
     * @return the shown names
     */
    @Override
    public @NotNull ContentNames getNames() {
        return this.names != null ? this.names : ClientLook.super.getNames();
    }

    /**
     * Returns the team colours of the players by colour index: the colours the builder set, or the {@link ClientLook} default.
     *
     * @return the colours, packed {@code 0xRRGGBB}
     */
    @Override
    public @NotNull List<@NotNull Integer> getTeamColors() {
        return this.teamColors != null ? this.teamColors : ClientLook.super.getTeamColors();
    }


    /**
     * Creates the hotkeys of the default command card: those of the builder's supplier, or the {@link ClientLook} default.
     *
     * @return the created {@link CommandHotkeys} instance
     */
    @Override
    public @NotNull CommandHotkeys createHotkeys() {
        return this.hotkeys != null ? this.hotkeys.get() : ClientLook.super.createHotkeys();
    }

    /**
     * Disposes resources: releases the font and the pictures of the look.
     */
    @Override
    public void close() {
        this.font.close();
    }
}
