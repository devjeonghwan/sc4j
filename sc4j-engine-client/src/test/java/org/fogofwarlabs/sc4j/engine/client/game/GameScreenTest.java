package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.engine.client.command.ConstructAction;
import org.fogofwarlabs.sc4j.engine.client.command.OrderAction;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.command.TrainAction;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandButton;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayout;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.client.hud.HudStyles;
import org.fogofwarlabs.sc4j.engine.client.hud.Minimap;
import org.fogofwarlabs.sc4j.engine.client.hud.SelectionPanel;
import org.fogofwarlabs.sc4j.engine.client.hud.StandardHudLayout;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.TextColorHook;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainColors;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructBuildingCommandType;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.TrainUnitCommandType;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests the engine-only client on the skirmish map without installed game data, the base of an engine-only mod's client: the default game screen
 * on a hidden window selects with the pointer and issues commands from the command card, the hotkeys, the world view and the minimap through the
 * local command queue. Drawn on its own, the screen lays out in the logical units of the frame's surface, a press on a button and a refused action
 * reach the HUD listener, and its console lays its sections out a gap apart at any size, with a hosted queue panel between the selection panel and
 * the command card. A drag of the minimap or the selection box takes its release over any part of the HUD and ends when a modal scene opens.
 */
final class GameScreenTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int GLYPH_SIZE = 4;
    private static final int GLYPH_ADVANCE = 5;
    private static final int LINE_HEIGHT = 6;
    private static final char FIRST_GLYPH = '!';
    private static final char LAST_GLYPH = '~';
    private static final int TICKS = 8;
    private static final int COMMAND_ID = 0;
    private static final int SCOUT_X = 400;
    private static final int SCOUT_Y = 144;
    private static final int GROUND_X = 500;
    private static final int GROUND_Y = 200;
    private static final int DISPLAY_SCALE = 2;
    private static final long KEY_SCROLL_MILLISECONDS = 100;
    private static final float MILLISECONDS_PER_SECOND = 1000;
    /**
     * The position of the first command card button: left of the window's right edge and below the top of the HUD panel.
     */
    private static final int COMMAND_BUTTON_RIGHT_OFFSET = 200;
    private static final int COMMAND_BUTTON_TOP_OFFSET = 20;

    private static final int GOLD = 500;
    private static final int TRAIN_ID = 1;
    private static final int KEEP_X = 300;
    private static final int KEEP_Y = 300;
    private static final float COMMAND_CARD_SHARE = 3;
    private static final int CONSTRUCT_ID = 2;
    /**
     * A site of free ground away from the keep and the scout.
     */
    private static final int FREE_SITE_X = 560;
    private static final int FREE_SITE_Y = 420;
    /**
     * The distance of a selection box's corners from the scout.
     */
    private static final float BOX_MARGIN = 30;
    private static final float GAME_PANEL_HEIGHT = 100;
    private static final int GAME_CARD_COLUMNS = 5;
    /**
     * The answer of a forwarding view for a method it forwards.
     */
    private static final @NotNull Object NOT_ANSWERED = new Object();
    private static final @NotNull TextColorHook NO_COLOR_CODES = new TextColorHook() {
        @Override
        public boolean isColorCode(int codePoint) {
            return false;
        }

        @Override
        public int getColor(int codePoint, int lineColor, int currentColor, int previousColor) {
            return currentColor;
        }
    };

    /**
     * Counts the button presses and keeps the refusal messages and the selections the screen reports.
     */
    private static final class RecordingListener implements HudListener {
        private final @NotNull List<@NotNull String> messages;
        private final @NotNull List<@NotNull List<@NotNull Unit>> selections;
        private int pressCount;

        private RecordingListener() {
            this.messages   = new ArrayList<>();
            this.selections = new ArrayList<>();
            this.pressCount = 0;
        }

        @Override
        public void onButtonPressed() {
            this.pressCount++;
        }

        @Override
        public void onUnitsSelected(@NotNull List<@NotNull Unit> units) {
            this.selections.add(List.copyOf(units));
        }

        @Override
        public void onCommandRefused(@NotNull ActionVerdict refusal, @NotNull String message) {
            this.messages.add(message);
        }
    }

    /**
     * Places a game's HUD: the minimap, the selection panel and a one-row command card of {@link #GAME_CARD_COLUMNS} along the bottom, no
     * resource bar and no console plate.
     */
    private static final class GameHudLayout implements HudLayout {
        /**
         * @return the number of button columns of the command card, positive
         */
        @Override
        public int getCommandColumns() {
            return GAME_CARD_COLUMNS;
        }

        /**
         * @return the number of button rows of the command card, positive
         */
        @Override
        public int getCommandRows() {
            return 1;
        }

        /**
         * Lays the HUD out on a screen.
         *
         * @param hud    the HUD layer, already as large as the screen
         * @param width  the logical width of the screen
         * @param height the logical height of the screen
         */
        @Override
        public void layOut(@NotNull HudLayer hud, float width, float height) {
            hud.setViewArea(0, height - GAME_PANEL_HEIGHT);
            hud.getResourceBar().setVisible(false);
            hud.getConsolePlate().setVisible(false);
            hud.getMinimap().setBounds(0, height - GAME_PANEL_HEIGHT, GAME_PANEL_HEIGHT, GAME_PANEL_HEIGHT);
            hud.getSelectionPanel().setBounds(GAME_PANEL_HEIGHT, height - GAME_PANEL_HEIGHT, width - 2 * GAME_PANEL_HEIGHT, GAME_PANEL_HEIGHT);
            hud.getCommandCard().setBounds(width - GAME_PANEL_HEIGHT, height - GAME_PANEL_HEIGHT, GAME_PANEL_HEIGHT, GAME_PANEL_HEIGHT);
        }
    }

    /**
     * Counts the drawings and the pointer presses of a hosted queue panel.
     */
    private static final class CountingPanel extends Widget {
        private int drawCount;
        private int pressCount;

        private CountingPanel() {
            this.drawCount  = 0;
            this.pressCount = 0;
        }

        /**
         * @return {@code true} always: the panel takes presses
         */
        @Override
        public boolean isPressable() {
            return true;
        }

        /**
         * Called when a left press goes to the widget: counts the press.
         *
         * @param x the x relative to the widget
         * @param y the y relative to the widget
         * @return {@code false} always
         */
        @Override
        protected boolean onPressed(float x, float y) {
            this.pressCount++;

            return false;
        }

        /**
         * Draws the widget itself: counts the drawing.
         *
         * @param canvas the canvas that draws
         * @param theme  the theme
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
            this.drawCount++;
        }
    }

    /**
     * Answers a method of a forwarding view itself.
     */
    @FunctionalInterface
    private interface Answer {
        @Nullable Object answer(@NotNull Method method, @Nullable Object @Nullable [] arguments);
    }

    /**
     * Creates a {@link FontFace} instance whose printable ASCII glyphs are all one filled square.
     *
     * @return the created {@link FontFace} instance
     */
    private static @NotNull FontFace createFace() {
        byte[] alphas = new byte[GLYPH_SIZE * GLYPH_SIZE];
        List<FontGlyph> glyphs = new ArrayList<>();

        Arrays.fill(alphas, (byte) -1);
        glyphs.add(new FontGlyph(' ', GLYPH_ADVANCE, 0, 0, 0, 0, 0, 0));

        for (char character = FIRST_GLYPH; character <= LAST_GLYPH; character++) {
            glyphs.add(new FontGlyph(character, GLYPH_ADVANCE, 0, 0, GLYPH_SIZE, GLYPH_SIZE, 0, 0));
        }

        return new FontFace(LINE_HEIGHT, GLYPH_SIZE, PixelLayer.ofAlpha(alphas), glyphs);
    }

    private static void draw(@NotNull GameScreen screen) {
        try {
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));
        } catch (IOException exception) {
            Assertions.fail("A world layer cannot read a resource.", exception);
        }
    }

    /**
     * Creates the view of a game whose construction and unit state are its own: it reads the game as the standard view does but gives no
     * placement rules and unit views without facets.
     */
    private static @NotNull GameView createViewOfItsOwn(@NotNull GameView standard) {
        return forward(GameView.class, standard, (method, arguments) -> switch (method.getName()) {
            case "findPlacementRules" -> null;
            case "getUnitView" -> forward(UnitView.class, standard.getUnitView((Unit) arguments[0]),
                                          (unitMethod, unitArguments) -> unitMethod.getName().equals("find") ? null : NOT_ANSWERED);
            default -> NOT_ANSWERED;
        });
    }

    /**
     * Creates an implementation of an interface that answers some methods itself and forwards the others to a target.
     */
    private static <T> @NotNull T forward(@NotNull Class<T> type, @NotNull T target, @NotNull Answer answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) -> {
            Object answered = answer.answer(method, arguments);

            if (answered != NOT_ANSWERED) {
                return answered;
            }

            try {
                return method.invoke(target, arguments);
            } catch (InvocationTargetException exception) {
                throw exception.getCause();
            }
        }));
    }

    private static void click(@NotNull GameScreen screen, @NotNull PointerButton button, float x, float y) {
        screen.handleInput(InputEvent.createButtonPressed(button, 0, x, y, false));
        screen.handleInput(InputEvent.createButtonReleased(button, 0, x, y));
    }

    @Test
    void game_screen_draws_the_skirmish_and_issues_commands_from_the_hud_and_the_world() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        LocalInputs queue = (LocalInputs) session.getCommandSink();

        Assertions.assertNotNull(queue);

        skirmish.runTicks(TICKS);

        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(scout);

        UnitView scoutView = view.getUnitView(scout);
        OrderAction move = new OrderAction(session.getGame(), new IssueOrderCommandType(COMMAND_ID), skirmish.getScenario().getMove(), true);

        try (ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
             BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            ConsoleCommandRegistry registry = new ConsoleCommandRegistry(Integer.MAX_VALUE);

            screen.registerCommands(registry);
            screen.setCommands(List.of(new CommandButton("Move", Key.M, move)), move);
            draw(screen);
            click(screen, PointerButton.LEFT, SCOUT_X, SCOUT_Y);

            Assertions.assertEquals(List.of(scout), screen.getSelection().getUnits());

            draw(screen);

            float buttonX = WIDTH - COMMAND_BUTTON_RIGHT_OFFSET;
            float buttonY = HEIGHT - StandardHudLayout.PANEL_HEIGHT + COMMAND_BUTTON_TOP_OFFSET;

            click(screen, PointerButton.LEFT, buttonX, buttonY);

            Assertions.assertSame(move, screen.getIssuer().getPendingAction(), "the command card button waits for a target");

            click(screen, PointerButton.LEFT, GROUND_X, GROUND_Y);

            Assertions.assertNull(screen.getIssuer().getPendingAction());
            Assertions.assertEquals(1, queue.getQueuedCount(), "a left press on the map issues the pending move");

            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.M, 0));

            Assertions.assertSame(move, screen.getIssuer().getPendingAction(), "the hotkey runs the button's action");

            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, 0));

            Assertions.assertNull(screen.getIssuer().getPendingAction());

            click(screen, PointerButton.RIGHT, StandardHudLayout.PANEL_HEIGHT / 2f, HEIGHT - StandardHudLayout.PANEL_HEIGHT / 2f);

            Assertions.assertEquals(2, queue.getQueuedCount(), "a right press on the minimap issues the default action");

            click(screen, PointerButton.LEFT, StandardHudLayout.PANEL_HEIGHT / 2f, HEIGHT - StandardHudLayout.PANEL_HEIGHT / 2f);

            Assertions.assertEquals(view.getMapWidth() / 2f, screen.getCamera().getX() + screen.getCamera().getViewWidth() / 2, 1,
                                    "a left press on the minimap centres the camera there");
            Assertions.assertEquals(List.of(scout), screen.getSelection().getUnits(), "presses on the HUD do not select");

            float cameraX = screen.getCamera().getX();

            Assertions.assertTrue(screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.RIGHT, 0)));

            screen.update(KEY_SCROLL_MILLISECONDS);

            Assertions.assertEquals(cameraX + ContinuousScrollRate.DEFAULT_KEY_SPEED * KEY_SCROLL_MILLISECONDS / MILLISECONDS_PER_SECOND,
                                    screen.getCamera().getX(), 1, "a held arrow key scrolls the camera");

            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.RIGHT, 0));
            cameraX = screen.getCamera().getX();
            screen.update(KEY_SCROLL_MILLISECONDS);

            Assertions.assertEquals(cameraX, screen.getCamera().getX(), 1, "a released arrow key stops the scroll");

            Assertions.assertEquals("Zoom 150%, limits 50% to 200%.", registry.run("/zoom 150"));

            draw(screen);
        }

        session.runTick();

        Assertions.assertEquals(0, queue.getQueuedCount());
        Assertions.assertSame(skirmish.getScenario().getMove(), scoutView.getOrderType());
    }

    @Test
    void draw_should_lay_the_screen_out_in_the_logical_units_of_the_surface() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH * DISPLAY_SCALE, HEIGHT * DISPLAY_SCALE);

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            screen.draw(UiSurface.of(WIDTH * DISPLAY_SCALE, HEIGHT * DISPLAY_SCALE, DisplayScale.of(DISPLAY_SCALE, 1)));

            Assertions.assertEquals(WIDTH, screen.getCamera().getScreenWidth());
            Assertions.assertEquals(HEIGHT, screen.getCamera().getScreenHeight());
            Assertions.assertSame(screen.getCameraDriver().getScrollRate(), screen.getCameraDriver().getScroll().getRate(),
                                  "the camera scroll runs at the screen's rate");
            Assertions.assertEquals(HEIGHT - StandardHudLayout.PANEL_HEIGHT + StandardHudLayout.SECTION_GAP, screen.getHud().getMinimap().getY());
            Assertions.assertEquals(StandardHudLayout.PANEL_HEIGHT - 2 * StandardHudLayout.SECTION_GAP, screen.getHud().getMinimap().getWidth());
        }
    }

    @Test
    void a_game_places_the_hud_and_skins_a_panel_without_a_screen_subclass() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        AtomicInteger skinDraws = new AtomicInteger();

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            HudLayer hud = screen.getHud();

            hud.setHudLayout(new GameHudLayout());

            Assertions.assertEquals(GAME_CARD_COLUMNS, hud.getCommandCard().getCellCount(), "the layout's grid before the first layout");

            screen.setTheme(Theme.builder().set(SelectionPanel.SKIN, (drawCanvas, theme, panel, x, y) -> skinDraws.incrementAndGet()).build());
            draw(screen);

            Assertions.assertEquals(0, hud.getMinimap().getX());
            Assertions.assertEquals(HEIGHT - GAME_PANEL_HEIGHT, hud.getViewBottom());
            Assertions.assertEquals(GAME_CARD_COLUMNS, hud.getCommandCard().getCellCount());
            Assertions.assertEquals(1, skinDraws.get(), "the game's skin draws the selection panel");
        }
    }

    @ParameterizedTest
    @CsvSource({"1440, 160", "1080, 160", "720, 160", "540, 160", "480, 144", "360, 108"})
    void get_console_height_should_keep_the_panel_height_and_take_at_most_its_share_of_a_low_screen(int height, int consoleHeight) {
        Assertions.assertEquals(consoleHeight, StandardHudLayout.getConsoleHeight(height));
    }

    @ParameterizedTest
    @CsvSource({"640, 360", "1280, 720", "1920, 1080", "2560, 1440"})
    void set_queue_panel_should_host_the_panel_between_the_selection_panel_and_the_command_card(int width, int height) throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(width, height);
        CountingPanel panel = new CountingPanel();

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            HudLayer hud = screen.getHud();
            Widget region = hud.getQueueRegion();
            Widget[] sections = {hud.getMinimap(), hud.getSelectionPanel(), region, hud.getCommandCard()};
            float sectionTop = height - StandardHudLayout.getConsoleHeight(height) + StandardHudLayout.SECTION_GAP;
            float queueWidth = hud.getTheme().getSize(HudStyles.QUEUE_PANEL_WIDTH);

            hud.setQueuePanel(panel);
            screen.draw(UiSurface.of(width, height, DisplayScale.ONE));

            Assertions.assertSame(panel, hud.getQueuePanel());
            Assertions.assertEquals(1, panel.drawCount, "the console draws the hosted panel");
            Assertions.assertSame(hud.getTheme(), panel.getTheme(), "the panel wears the HUD theme");
            Assertions.assertEquals(region.getWidth(), panel.getWidth(), "the panel fills the queue region");
            Assertions.assertEquals(0, hud.getConsolePlate().getLeft());
            Assertions.assertEquals(height - StandardHudLayout.getConsoleHeight(height), hud.getConsolePlate().getTop());
            Assertions.assertEquals(width, hud.getConsolePlate().getWidth(), "the console spans the whole width");
            Assertions.assertEquals(StandardHudLayout.SECTION_GAP, sections[0].getLeft());
            Assertions.assertEquals(width - StandardHudLayout.SECTION_GAP, hud.getCommandCard().getLeft() + hud.getCommandCard().getWidth());

            for (int index = 0; index < sections.length; index++) {
                Assertions.assertEquals(sectionTop, sections[index].getTop(), "section " + index + " stands a gap inside the console");
                Assertions.assertTrue(sections[index].getWidth() > 0, "section " + index + " has room");

                if (index > 0) {
                    float previousRight = sections[index - 1].getLeft() + sections[index - 1].getWidth();

                    Assertions.assertEquals(previousRight + StandardHudLayout.SECTION_GAP, sections[index].getLeft(),
                                            "section " + index + " stands a gap right of the one before");
                }
            }

            float cardRoom = width - sections[0].getWidth() - 4 * StandardHudLayout.SECTION_GAP;

            Assertions.assertTrue(hud.getCommandCard().getWidth() <= cardRoom / COMMAND_CARD_SHARE,
                                  "the command card takes at most a third of the room right of the minimap");
            Assertions.assertTrue(panel.getWidth() <= queueWidth, "the panel is at most as wide as the theme asks");
            Assertions.assertTrue(panel.getWidth() <= hud.getSelectionPanel().getWidth() + StandardHudLayout.SECTION_GAP,
                                  "the panel takes at most half the room between the minimap and the command card");

            click(screen, PointerButton.LEFT, region.getLeft() + region.getWidth() / 2, region.getTop() + region.getHeight() / 2);

            Assertions.assertEquals(1, panel.pressCount, "a press on the panel goes to the panel");
            Assertions.assertTrue(screen.getSelection().isEmpty());

            float selectionWidth = hud.getSelectionPanel().getWidth();

            hud.setQueuePanel(null);
            screen.draw(UiSurface.of(width, height, DisplayScale.ONE));

            Assertions.assertNull(hud.getQueuePanel());
            Assertions.assertEquals(1, panel.drawCount, "a removed panel is not drawn");
            Assertions.assertEquals(selectionWidth + panel.getWidth() + StandardHudLayout.SECTION_GAP, hud.getSelectionPanel().getWidth(),
                                    "the selection panel takes the region back");
        }
    }

    @Test
    void game_screen_reports_each_selection_by_the_player_but_none_by_code() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Player player = session.getLocalPlayer();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        RecordingListener listener = new RecordingListener();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(session.getGame(), player, skirmish.getScenario().getKeep(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            screen.setListener(listener);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));
            screen.getSelection().select(keep);
            screen.getSelection().clear();

            Assertions.assertTrue(listener.selections.isEmpty(), "a selection changed by code is not reported");

            UnitView keepView = skirmish.getView().getUnitView(keep);
            float keepX = keepView.getX() - screen.getCamera().getX();
            float keepY = keepView.getY() - screen.getCamera().getY();

            click(screen, PointerButton.LEFT, keepX, keepY);

            Assertions.assertEquals(List.of(List.of(keep)), listener.selections, "the click on the keep selects it");

            click(screen, PointerButton.LEFT, keepX, keepY);

            Assertions.assertEquals(List.of(List.of(keep), List.of(keep)), listener.selections, "each click on the keep is reported");

            screen.handleInput(InputEvent.createPointerMoved(keepX + 1, keepY));

            Assertions.assertEquals(2, listener.selections.size(), "a pointer move selects nothing");
        }
    }

    @Test
    void game_screen_reports_button_presses_and_refusals() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.getLocalPlayer();
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        RecordingListener listener = new RecordingListener();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeep(), KEEP_X, KEEP_Y);
        TrainAction train = new TrainAction(game, new TrainUnitCommandType(TRAIN_ID), skirmish.getScenario().getKeeper());

        Assertions.assertNotNull(keep);

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            float buttonY = HEIGHT - StandardHudLayout.PANEL_HEIGHT + COMMAND_BUTTON_TOP_OFFSET;

            screen.setListener(listener);
            screen.setCommands(List.of(new CommandButton("Keeper", Key.K, train)), null);
            screen.getSelection().select(keep);
            game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), 0);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));
            click(screen, PointerButton.LEFT, WIDTH - COMMAND_BUTTON_RIGHT_OFFSET, buttonY);
            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.K, 0));

            Assertions.assertEquals(List.of("Not enough gold.", "Not enough gold."), listener.messages, "the press and the hotkey are refused");
            Assertions.assertEquals(0, listener.pressCount, "a refused press is no button press");
            Assertions.assertEquals(0, production.getQueueLength(keep));

            game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), GOLD);
            click(screen, PointerButton.LEFT, WIDTH - COMMAND_BUTTON_RIGHT_OFFSET, buttonY);

            Assertions.assertEquals(1, listener.pressCount, "the press runs the button");
            Assertions.assertEquals(2, listener.messages.size());
        }
    }

    @Test
    void a_view_without_placement_rules_and_facets_shows_no_footprint_and_leaves_the_site_to_the_game() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.getLocalPlayer();
        LocalInputs queue = (LocalInputs) session.getCommandSink();
        GameView view = createViewOfItsOwn(skirmish.getView());
        UnitType keepType = skirmish.getScenario().getKeep();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        Assertions.assertNotNull(player);
        Assertions.assertNotNull(queue);

        Unit worker = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeeper(), GROUND_X, GROUND_Y);
        ConstructAction construct = new ConstructAction(game, new ConstructBuildingCommandType(CONSTRUCT_ID), keepType);

        Assertions.assertNotNull(worker);

        game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), GOLD);
        session.runTick();

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(session, view, canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            Camera camera = screen.getCamera();

            screen.getSelection().select(worker);
            screen.getIssuer().run(construct, false);
            screen.update(0);
            draw(screen);

            Assertions.assertNull(view.findPlacementRules());
            Assertions.assertNull(view.getUnitView(worker).find(UnitFacets.COMBAT));
            Assertions.assertFalse(screen.getPlacement().isShown(), "no rules give a footprint");
            Assertions.assertEquals(PlacementVerdict.NOT_BUILDABLE, screen.getPlacement().checkSite());

            click(screen, PointerButton.LEFT, (FREE_SITE_X - camera.getX()) * camera.getZoom(), (FREE_SITE_Y - camera.getY()) * camera.getZoom());
            draw(screen);

            Assertions.assertNull(screen.getIssuer().getPendingAction());
            Assertions.assertEquals(1, queue.getQueuedCount(), "the build command takes the picked site");
        }
    }

    @Test
    void game_screen_shows_the_ghost_of_a_waiting_building_red_over_a_building_and_green_on_free_ground() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.getLocalPlayer();
        UnitType keepType = skirmish.getScenario().getKeep();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        List<String> ghosts = new ArrayList<>();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(game, player, keepType, KEEP_X, KEEP_Y);
        Unit worker = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeeper(), GROUND_X, GROUND_Y);
        ConstructAction construct = new ConstructAction(game, new ConstructBuildingCommandType(CONSTRUCT_ID), keepType);

        Assertions.assertNotNull(keep);
        Assertions.assertNotNull(worker);

        game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), GOLD);
        // A frame lets the player see the new units.
        session.runTick();

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            PlacementLayer placement = screen.getPlacement();

            placement.setGhost((viewport, type, x, y, color) -> ghosts.add(type.getId().getName() + " " + Integer.toHexString(color)));
            screen.getSelection().select(worker);
            screen.getIssuer().run(construct, false);
            screen.update(0);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));
            ghosts.clear();

            Camera camera = screen.getCamera();

            // The keep stands at the free position nearest to its point.
            screen.handleInput(InputEvent.createPointerMoved((keep.getPositionX() - camera.getX()) * camera.getZoom(),
                                                             (keep.getPositionY() - camera.getY()) * camera.getZoom()));
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertSame(keepType, placement.getType(), "the waiting construction shows the building's footprint");
            Assertions.assertFalse(placement.isBuildable(), "a site over the standing keep is blocked");
            Assertions.assertEquals(List.of(keepType.getId().getName() + " " + Integer.toHexString(PlacementLayer.BLOCKED_GHOST_COLOR)), ghosts);

            ghosts.clear();
            screen.handleInput(InputEvent.createPointerMoved((FREE_SITE_X - camera.getX()) * camera.getZoom(),
                                                             (FREE_SITE_Y - camera.getY()) * camera.getZoom()));
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertTrue(placement.isBuildable(), "free buildable ground takes the building");
            Assertions.assertEquals(List.of(keepType.getId().getName() + " " + Integer.toHexString(PlacementLayer.GHOST_COLOR)), ghosts);
        }
    }

    @Test
    void minimap_drag_ends_when_a_modal_layer_opens_and_later_moves_leave_the_camera_alone() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        UiLayerStack stack = new UiLayerStack();

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(skirmish.getSession(), skirmish.getView(), canvas, stack, font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            Minimap minimap = screen.getHud().getMinimap();
            Camera camera = screen.getCamera();

            draw(screen);
            screen.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, minimap.getX() + minimap.getWidth() / 2,
                                                              minimap.getY() + minimap.getHeight() / 2, false));

            Assertions.assertTrue(minimap.isDragging());

            float centreX = camera.getX();

            screen.handleInput(InputEvent.createPointerMoved(minimap.getX(), minimap.getY()));

            Assertions.assertNotEquals(centreX, camera.getX(), "the drag follows the pointer");

            float cameraX = camera.getX();
            float cameraY = camera.getY();

            stack.push(new UiLayer("modal", Theme.EMPTY, true));

            Assertions.assertFalse(minimap.isDragging(), "the modal layer ends the drag");

            screen.handleInput(InputEvent.createPointerMoved(minimap.getX() + minimap.getWidth() / 2, minimap.getY() + minimap.getHeight() / 2));

            Assertions.assertEquals(cameraX, camera.getX(), "a later move leaves the camera alone");
            Assertions.assertEquals(cameraY, camera.getY());
        }

        stack.close();
    }

    @Test
    void selection_box_released_over_the_console_plate_selects() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        skirmish.runTicks(TICKS);

        Unit scout = skirmish.getView().findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(scout);

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            draw(screen);

            UnitView scoutView = skirmish.getView().getUnitView(scout);
            float scoutX = scoutView.getX() - screen.getCamera().getX();
            float scoutY = scoutView.getY() - screen.getCamera().getY();
            float plateY = HEIGHT - StandardHudLayout.SECTION_GAP / 2f;

            Assertions.assertTrue(screen.getHud().getConsolePlate().isAt(scoutX, plateY));

            screen.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, scoutX - BOX_MARGIN, scoutY - BOX_MARGIN, false));
            screen.handleInput(InputEvent.createPointerMoved(scoutX + BOX_MARGIN, plateY));
            screen.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, scoutX + BOX_MARGIN, plateY));

            Assertions.assertTrue(screen.getSelection().getUnits().contains(scout), "the box selects on its release over the console");
        }
    }

    @Test
    void game_screen_asks_the_card_source_only_when_the_selection_changes_or_the_game_advances() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        AtomicInteger asked = new AtomicInteger();

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            Unit scout = skirmish.getView().findUnitAt(SCOUT_X, SCOUT_Y);

            Assertions.assertNotNull(scout);

            screen.setCommandCardSource((player, units, capacity) -> {
                asked.incrementAndGet();

                return List.of();
            }, null);
            screen.getSelection().select(scout);
            screen.update(1);
            screen.update(1);

            Assertions.assertEquals(1, asked.get(), "a frame without change asks nothing");

            session.runTick();
            screen.update(1);

            Assertions.assertEquals(2, asked.get(), "the game advanced");

            screen.getSelection().select(scout);
            screen.update(1);

            Assertions.assertEquals(3, asked.get(), "the selection changed");
        }
    }

    @Test
    void game_screen_takes_the_games_selection_capacity_and_cursor_resolver() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        try (BitmapFont font = new BitmapFont(canvas, createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font,
                                                new SquareProjection(), new TerrainColors(), type -> type.getId().getName(), Locale.ENGLISH)) {
            CursorContext gather = CursorContext.of("gather", CursorContext.TARGET);
            CursorResolver standard = screen.getCursorResolver();

            Assertions.assertEquals(OrderedSelection.UNBOUNDED_CAPACITY, screen.getSelection().getCapacity(), "unbounded by default");
            Assertions.assertSame(screen.getStandardCursorResolver(), standard);

            screen.setSelectionCapacity(1);
            screen.getSelection().select(skirmish.getView().getUnits());
            screen.setCursorResolver(() -> gather);

            Assertions.assertEquals(1, screen.getSelection().getSize());
            Assertions.assertSame(gather, screen.getCursorResolver().findContext());
        }
    }
}