package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.StandardCursorResolver;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Locale;

/**
 * Tests the hit test of a HUD area: by default its whole rectangle, else its hit shape, which the HUD layer and the game screen's HUD step, cursor
 * resolver and target picker follow, also where the shape reaches past the area's bounds.
 */
final class HudAreaTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int LINE_HEIGHT = 10;
    private static final float AREA_SIZE = 100;
    /**
     * How far the shaped art reaches above the console strip, in logical units.
     */
    private static final float ART_RISE = 40;
    /**
     * The art of a console plate that reaches {@link #ART_RISE} above its strip over the left half and is transparent over the right half.
     */
    private static final @NotNull HudHitShape LEFT_HALF_RAISED = (area, x, y) -> x >= 0 && x < area.getWidth() / 2 &&
                                                                                 y >= -ART_RISE && y < area.getHeight();

    /**
     * Measures nothing and draws nothing.
     */
    private static final class EmptyFont implements Font {
        @Override
        public int getLineHeight() {
            return LINE_HEIGHT;
        }

        @Override
        public @NotNull TextStyle getDefaultStyle() {
            return TextStyle.DEFAULT;
        }

        @Override
        public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
            return 0;
        }

        @Override
        public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
            return x;
        }
    }

    private static @NotNull InputEvent createRightPress(float x, float y) {
        return InputEvent.createButtonPressed(PointerButton.RIGHT, 0, x, y, false);
    }

    @Test
    void contains_should_take_the_whole_rectangle_by_default() {
        HudArea area = new HudArea();

        area.setBounds(0, 0, AREA_SIZE, AREA_SIZE);

        Assertions.assertSame(HudHitShape.RECTANGLE, area.getHitShape());
        Assertions.assertTrue(area.contains(0, 0));
        Assertions.assertTrue(area.contains(AREA_SIZE - 1, AREA_SIZE - 1));
        Assertions.assertFalse(area.contains(AREA_SIZE, 0), "the right edge lies outside");
        Assertions.assertFalse(area.contains(0, -1));
    }

    @Test
    void hud_layer_takes_the_pointer_on_an_area_only_where_its_hit_shape_takes_it() {
        HudLayer hud = new HudLayer(Theme.EMPTY, new HudTexts(Locale.ENGLISH));
        HudArea area = new HudArea(LEFT_HALF_RAISED);

        hud.setConsolePlate(() -> area);
        hud.layOut(WIDTH, HEIGHT);

        float leftX = WIDTH / 4f;
        float rightX = WIDTH * 3 / 4f;
        float artY = area.getTop() + area.getHeight() / 2;
        float raisedY = area.getTop() - ART_RISE / 2;

        Assertions.assertSame(area, hud.findSolidAt(leftX, artY), "the shaped art takes the pointer");
        Assertions.assertSame(area, hud.findSolidAt(leftX, raisedY), "also above the strip the layout gives the area");
        Assertions.assertNull(hud.findSolidAt(rightX, artY), "the transparent part lets the pointer through");
        Assertions.assertTrue(area.isAt(leftX, raisedY));
        Assertions.assertTrue(hud.takesPointerAt(leftX, raisedY));
        Assertions.assertFalse(hud.takesPointerAt(rightX, artY));
        Assertions.assertTrue(hud.handleInput(createRightPress(leftX, artY)), "a press on the art belongs to the HUD");
        Assertions.assertFalse(hud.handleInput(createRightPress(rightX, artY)), "a press on the transparent part goes on to the world");
    }

    @Test
    void game_screen_routes_and_picks_through_a_hud_area_by_its_hit_shape() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        HudArea area = new HudArea(LEFT_HALF_RAISED);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            HudLayer hud = screen.getHud();
            StandardCursorResolver resolver = screen.getStandardCursorResolver();

            hud.setConsolePlate(() -> area);
            hud.setMinimapDisplay(null);
            hud.setSelectionDisplay(null);
            hud.setCommandDisplay(null);
            screen.layOut(WIDTH, HEIGHT);

            float leftX = WIDTH / 4f;
            float rightX = WIDTH * 3 / 4f;
            float artY = area.getTop() + area.getHeight() / 2;
            float raisedY = area.getTop() - ART_RISE / 2;

            Assertions.assertTrue(resolver.isOverHud(leftX, raisedY), "the pointer over the raised art is over the HUD");
            Assertions.assertFalse(resolver.isOverHud(rightX, artY), "the pointer over the transparent part is over the world");
            Assertions.assertTrue(screen.handleHudInput(createRightPress(leftX, artY)), "the screen's HUD step takes a press on the art");
            Assertions.assertFalse(screen.handleHudInput(createRightPress(rightX, artY)), "and leaves a press on the transparent part");
            Assertions.assertNull(screen.pick(leftX, raisedY), "the raised art shows no map");
            Assertions.assertNotNull(screen.pick(rightX, artY), "the transparent part picks the world under it");
        }
    }
}
