package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests the engine command card: buttons in the cells they name with gaps between them, the others in the free cells, the grid's limits, a
 * disabled button that neither runs nor binds its hotkey, and hotkeys of a physical key or of the character a key types, queued with Shift.
 */
final class CommandCardTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int LINE_HEIGHT = 10;
    private static final int TICKS = 8;
    private static final int SMALL_GRID = 2;
    private static final int OUTSIDE = 5;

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

    /**
     * Counts its runs and keeps whether the last one queued; it waits for no target.
     */
    private static final class CountingAction implements CommandAction {
        private int runs;
        private boolean queued;

        private CountingAction() {
            this.runs   = 0;
            this.queued = false;
        }

        @Override
        public boolean isTargeted() {
            return false;
        }

        @Override
        public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
            this.runs++;
            this.queued = queued;

            return true;
        }
    }

    private static void press(@NotNull GameScreen screen, @NotNull Key key, int character, int modifiers) {
        screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, character, modifiers));
        screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, character, modifiers));
    }

    @Test
    void the_card_shows_buttons_in_their_cells_and_runs_the_enabled_ones_by_their_hotkeys() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Player player = session.getLocalPlayer();
        CountingAction placed = new CountingAction();
        CountingAction flowing = new CountingAction();
        CountingAction disabled = new CountingAction();

        Assertions.assertNotNull(player);

        skirmish.runTicks(TICKS);

        Unit unit = view.getUnits().stream().filter(candidate -> candidate.getOwner() == player).findFirst().orElseThrow();

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, view, new ImageCanvas(WIDTH, HEIGHT), new UiLayerStack(),
                                                                      new EmptyFont())) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().getCommandDisplay());

            screen.getSelection().select(unit);
            screen.setCommands(List.of(CommandButton.builder("Placed", placed).setHotkey(Hotkey.ofCharacter('q', 0)).setCell(2, 0).build(),
                                       CommandButton.builder("Flowing", flowing).setHotkey(Hotkey.of(Key.W)).build(),
                                       CommandButton.builder("Disabled", disabled).setHotkey(Hotkey.of(Key.E)).setCell(1, 2).setEnabled(false)
                                                    .build()), null);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            List<Widget> widgets = card.getChildren();

            Assertions.assertTrue(widgets.get(0).getX() > widgets.get(1).getX(), "the placed button shows in the third column");
            Assertions.assertEquals(widgets.get(0).getY(), widgets.get(1).getY(), "the flowing button takes the first free cell");
            Assertions.assertTrue(widgets.get(2).getY() > widgets.get(0).getY(), "the disabled button shows in the third row");
            Assertions.assertTrue(widgets.get(2).getX() > widgets.get(1).getX() && widgets.get(2).getX() < widgets.get(0).getX());

            press(screen, Key.Q, 'q', 0);
            press(screen, Key.A, 'q', 0);
            press(screen, Key.W, 'w', KeyModifier.SHIFT.getMask());
            press(screen, Key.E, 'e', 0);

            Assertions.assertEquals(2, placed.runs, "the character hotkey follows the layout");
            Assertions.assertEquals(1, flowing.runs);
            Assertions.assertTrue(flowing.queued, "Shift queues the hotkey's action");
            Assertions.assertEquals(0, disabled.runs, "a disabled button does not bind its hotkey");
        }
    }

    @Test
    void set_buttons_should_refuse_buttons_that_do_not_fit_and_set_grid_should_drop_them() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        CountingAction action = new CountingAction();

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().getCommandDisplay());
            CommandButton corner = CommandButton.builder("Corner", action).setCell(2, 2).build();

            Assertions.assertThrows(IllegalArgumentException.class, () -> card.setButtons(List.of(corner, corner)), "two buttons in one cell");
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> card.setButtons(List.of(CommandButton.builder("Outside", action).setCell(OUTSIDE, 0).build())));
            Assertions.assertThrows(IllegalArgumentException.class, () -> CommandButton.builder("Negative", action).setCell(-1, 0));

            card.setButtons(List.of(corner, new CommandButton("Free", null, action)));
            card.setGrid(SMALL_GRID, SMALL_GRID);

            Assertions.assertTrue(card.getButtons().isEmpty(), "the corner button does not fit the smaller grid");

            card.setButtons(List.of(new CommandButton("Free", null, action)));
            card.setGrid(SMALL_GRID + 1, SMALL_GRID + 1);

            Assertions.assertEquals(1, card.getButtons().size());
            Assertions.assertEquals(CommandButton.NO_CELL, card.getButtons().getFirst().getColumn());
        }
    }
}
