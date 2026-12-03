package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the routing of pointer and key input through the open layers, modality, placement and the pointer capture of the layer stack, the
 * pointer target and hover a client with its own input procedures asks for without dispatching, the layers routed by query only, the hover of a
 * layer with its own hover test, the routing of a pointer move while a layer holds a press, the layers in a coordinate space of their own that
 * a renderer draws, and the routing of the input method's composition and of file drops.
 */
final class UiLayerStackTest {
    private static final float LAYER_SIZE = 50;
    private static final float BUTTON_SIZE = 20;
    private static final float SURFACE_SIZE = 400;
    private static final float SPACE_WIDTH = 320;
    private static final float SPACE_HEIGHT = 240;
    private static final float SPACE_LEFT = 100;
    private static final float SPACE_TOP = 50;
    private static final float SPACE_SCALE = 2;
    private static final int TEXT_LIMIT = 8;
    /**
     * A composed Hangul syllable.
     */
    private static final @NotNull String COMPOSED = "\uD55C";

    /**
     * Counts the cancellations of a drag.
     */
    private static final class CountingDrag implements PointerDrag {
        private int cancelled;

        @Override
        public void move(float x, float y) {
        }

        @Override
        public boolean release(@NotNull InputEvent event) {
            return true;
        }

        @Override
        public void cancel() {
            this.cancelled++;
        }
    }

    /**
     * Counts its draws instead of drawing.
     */
    private static final class CountingLayer extends UiLayer {
        private int draws;

        private CountingLayer(@NotNull String name) {
            super(name, Theme.EMPTY, false);

            this.draws = 0;
        }

        @Override
        public void draw(@NotNull Canvas canvas) {
            this.draws++;
        }
    }

    /**
     * Counts the keys it takes and takes every one.
     */
    private static final class KeyLayer extends UiLayer {
        private int keys;

        private KeyLayer(@NotNull String name, boolean modal) {
            super(name, Theme.EMPTY, modal);

            this.keys = 0;
        }

        @Override
        public boolean handleKey(@NotNull UiKey key) {
            this.keys++;

            return true;
        }
    }

    /**
     * Counts the pointer moves it is dragged by.
     */
    private static final class DraggedButton extends Button {
        private int drags;

        private DraggedButton(@NotNull String text) {
            super(text);

            this.drags = 0;
        }

        @Override
        protected void onDragged(float x, float y) {
            this.drags++;
        }
    }

    /**
     * Counts the pointer moves that drag its press while the hover goes on to another layer.
     */
    private static final class HeldMoveLayer extends UiLayer {
        private int heldMoves;

        private HeldMoveLayer(@NotNull String name) {
            super(name, Theme.EMPTY, false);

            this.heldMoves = 0;
        }

        @Override
        protected void handleHeldMove(@NotNull InputEvent event) {
            this.heldMoves++;

            super.handleHeldMove(event);
        }
    }

    /**
     * Hovers every shown widget under the pointer, a disabled one too.
     */
    private static final class ShownHoverLayer extends UiLayer {
        private ShownHoverLayer(@NotNull String name) {
            super(name, Theme.EMPTY, false);
        }

        @Override
        public @Nullable Widget findHoverAt(float x, float y) {
            for (Widget widget : this.getChildren()) {
                if (widget.isVisible() && widget.contains(x - widget.getX(), y - widget.getY())) {
                    return widget;
                }
            }

            return null;
        }
    }

    /**
     * Keeps the files dropped onto it and takes every press on it.
     */
    private static final class DropTarget extends Widget {
        private final @NotNull List<Path> dropped;

        private DropTarget() {
            this.dropped = new ArrayList<>();
        }

        @Override
        public boolean isSolid() {
            return true;
        }

        @Override
        public boolean handleFilesDropped(@NotNull List<Path> files) {
            this.dropped.addAll(files);

            return true;
        }

        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    private static @NotNull UiLayer createLayer(@NotNull String name, float left, float top, boolean modal, @NotNull List<String> activated) {
        UiLayer layer = new UiLayer(name, Theme.EMPTY, modal);
        Button button = new Button(name);

        layer.setBounds(left, top, LAYER_SIZE, LAYER_SIZE);
        button.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        layer.add(button);
        layer.getController().bindAll().onActivated(widget -> activated.add(name));

        return layer;
    }

    private static void click(@NotNull UiLayerStack stack, float x, float y) {
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false));
        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
    }

    @Test
    void pointer_input_reaches_the_top_layer_with_a_widget_or_the_first_modal_one() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer screen = createLayer("screen", 0, 0, false, activated);
        UiLayer panel = createLayer("panel", 100, 0, false, activated);

        stack.push(screen);
        stack.push(panel);
        click(stack, 105, 5);
        click(stack, 5, 5);

        Assertions.assertEquals(List.of("panel", "screen"), activated);
        Assertions.assertFalse(stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 60, 60, false)));

        UiLayer popup = createLayer("popup", 200, 200, true, activated);

        stack.push(popup);
        click(stack, 5, 5);

        Assertions.assertEquals(List.of("panel", "screen"), activated, "the modal popup blocks the layers under it");
        Assertions.assertSame(popup, stack.getModal());
        Assertions.assertTrue(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, 0)), "a modal layer takes every key");

        click(stack, 205, 205);
        stack.handleInput(InputEvent.createPointerMoved(205, 205));

        Assertions.assertEquals(List.of("panel", "screen", "popup"), activated);
        Assertions.assertSame(popup.getChildren().getFirst(), popup.getHovered());
        Assertions.assertNull(screen.getHovered());

        stack.remove(popup);

        Assertions.assertSame(panel, stack.getTop());
        Assertions.assertNull(stack.getModal());
    }

    @Test
    void find_pointer_target_should_follow_the_routing_and_modality_without_dispatching_the_event() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer screen = createLayer("screen", 0, 0, false, activated);
        UiLayer panel = createLayer("panel", 100, 0, false, activated);

        stack.push(screen);
        stack.push(panel);

        UiPointerTarget press = stack.findPointerTarget(InputEvent.Type.BUTTON_PRESSED, 105, 7);

        Assertions.assertNotNull(press);
        Assertions.assertSame(panel, press.getLayer());
        Assertions.assertSame(panel.getChildren().getFirst(), press.findWidget());
        Assertions.assertEquals(5, press.getX());
        Assertions.assertEquals(7, press.getY());
        Assertions.assertNull(panel.getPressed(), "nothing is dispatched");
        Assertions.assertNull(stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, 60, 60), "the point belongs to what lies under the layers");

        stack.hover(stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, 5, 5));

        Assertions.assertSame(screen.getChildren().getFirst(), screen.getHovered());

        screen.press(screen.getChildren().getFirst(), 5, 5);

        UiPointerTarget release = stack.findPointerTarget(InputEvent.Type.BUTTON_RELEASED, 105, 5);

        Assertions.assertNotNull(release);
        Assertions.assertSame(screen, release.getLayer(), "the layer holding the press takes the release");
        Assertions.assertSame(screen.getChildren().getFirst(), release.findWidget());

        screen.cancelPress();

        UiLayer popup = createLayer("popup", 200, 200, true, activated);

        stack.push(popup);

        UiPointerTarget modal = stack.findPointerTarget(InputEvent.Type.BUTTON_PRESSED, 5, 5);

        Assertions.assertNotNull(modal);
        Assertions.assertSame(popup, modal.getLayer(), "the modal popup takes the press");
        Assertions.assertNull(modal.findWidget());

        stack.hover(modal);

        Assertions.assertNull(screen.getHovered());
        Assertions.assertTrue(activated.isEmpty());
        Assertions.assertThrows(IllegalArgumentException.class, () -> stack.findPointerTarget(InputEvent.Type.KEY_PRESSED, 0, 0));
    }

    @Test
    void a_layer_routed_by_query_keeps_its_order_space_and_modality_and_leaves_its_events_to_the_scene() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        KeyLayer screen = new KeyLayer("screen", false);
        Button screenButton = new Button("screen");
        UiLayer dialog = createLayer("dialog", 0, 0, false, activated);
        ScaledUiSpace space = new ScaledUiSpace(SPACE_WIDTH, SPACE_HEIGHT);
        float dialogX = SPACE_LEFT + BUTTON_SIZE / 2 * SPACE_SCALE;
        float dialogY = SPACE_TOP + BUTTON_SIZE / 2 * SPACE_SCALE;

        screen.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        screenButton.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        screen.add(screenButton);
        screen.getController().bindAll().onActivated(widget -> activated.add("screen"));
        space.setPlacement(SPACE_LEFT, SPACE_TOP, SPACE_SCALE, SPACE_SCALE);
        dialog.setSpace(space);
        dialog.setDispatched(false);
        stack.push(screen);
        stack.push(dialog);
        stack.place(SURFACE_SIZE, SURFACE_SIZE);

        Assertions.assertFalse(stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, dialogX, dialogY, false)),
                               "the press on the dialog belongs to the scene");
        Assertions.assertNull(dialog.getPressed(), "the stack hands the dialog no event");

        UiPointerTarget target = stack.findPointerTarget(InputEvent.Type.BUTTON_PRESSED, dialogX, dialogY);

        Assertions.assertNotNull(target);
        Assertions.assertSame(dialog, target.getLayer(), "the scene finds the dialog by query");
        Assertions.assertSame(dialog.getChildren().getFirst(), target.findWidget());
        Assertions.assertEquals(BUTTON_SIZE / 2, target.getX(), "the point is in the dialog's space");

        click(stack, BUTTON_SIZE / 2, BUTTON_SIZE / 2);

        Assertions.assertEquals(List.of("screen"), activated, "a dispatched layer under it still takes its own presses");
        Assertions.assertTrue(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0)));
        Assertions.assertEquals(1, screen.keys, "keys go past the dialog to the dispatched layer");

        KeyLayer modal = new KeyLayer("modal", true);

        modal.setBounds(SURFACE_SIZE - LAYER_SIZE, SURFACE_SIZE - LAYER_SIZE, LAYER_SIZE, LAYER_SIZE);
        modal.setDispatched(false);
        stack.push(modal);
        click(stack, BUTTON_SIZE / 2, BUTTON_SIZE / 2);

        Assertions.assertEquals(List.of("screen"), activated, "the modal dialog keeps the press from the layers under it");
        Assertions.assertFalse(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0)),
                               "the modal dialog leaves its key to the scene");
        Assertions.assertEquals(1, screen.keys, "the modal dialog keeps the key from the layers under it");
        Assertions.assertEquals(0, modal.keys, "the stack hands the modal dialog no key");

        UiPointerTarget modalTarget = stack.findPointerTarget(InputEvent.Type.BUTTON_PRESSED, BUTTON_SIZE / 2, BUTTON_SIZE / 2);

        Assertions.assertNotNull(modalTarget);
        Assertions.assertSame(modal, modalTarget.getLayer());
        Assertions.assertNull(modalTarget.findWidget());
    }

    @Test
    void a_layer_hovers_by_its_own_hover_test_and_moves_the_hover_during_a_press_when_it_asks_to() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        ShownHoverLayer layer = new ShownHoverLayer("dialog");
        Button first = new Button("first");
        Button disabled = new Button("disabled");
        float firstX = BUTTON_SIZE / 2;
        float disabledX = BUTTON_SIZE + BUTTON_SIZE / 2;
        float y = BUTTON_SIZE / 2;

        layer.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        first.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        disabled.setBounds(BUTTON_SIZE, 0, BUTTON_SIZE, BUTTON_SIZE);
        disabled.setEnabled(false);
        layer.add(first);
        layer.add(disabled);
        layer.getController().bind(first).onActivated(widget -> activated.add("first"));
        layer.getController().bind(disabled).onActivated(widget -> activated.add("disabled"));
        stack.push(layer);
        stack.handleInput(InputEvent.createPointerMoved(disabledX, y));

        Assertions.assertSame(disabled, layer.getHovered(), "the disabled widget shows hover");
        Assertions.assertNull(stack.findPointerTarget(InputEvent.Type.BUTTON_PRESSED, disabledX, y), "a press there belongs to the scene");

        stack.handleInput(InputEvent.createPointerMoved(firstX, y));
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, firstX, y, false));
        stack.handleInput(InputEvent.createPointerMoved(disabledX, y));

        UiPointerTarget kept = stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, disabledX, y);

        Assertions.assertSame(first, layer.getHovered(), "by default the hover stays during the press");
        Assertions.assertNotNull(kept);
        Assertions.assertSame(first, kept.findWidget(), "a move goes to the pressed widget");

        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, disabledX, y));
        layer.setHoveringWhilePressed(true);
        stack.handleInput(InputEvent.createPointerMoved(firstX, y));
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, firstX, y, false));
        stack.handleInput(InputEvent.createPointerMoved(disabledX, y));

        UiPointerTarget moved = stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, disabledX, y);

        Assertions.assertSame(disabled, layer.getHovered(), "the hover follows the pointer during the press");
        Assertions.assertSame(first, layer.getPressed(), "the press stays on its widget");
        Assertions.assertNotNull(moved);
        Assertions.assertSame(disabled, moved.findWidget(), "the move target is the hovered widget");

        stack.hover(stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, firstX, y));

        Assertions.assertSame(first, layer.getHovered(), "the client's hover moves during the press too");

        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, firstX, y));

        Assertions.assertEquals(List.of("first"), activated, "only the release on the pressed widget activates it");
    }

    @Test
    void a_layer_that_lets_the_hover_go_on_keeps_its_press_while_the_layer_under_the_pointer_hovers() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer lower = createLayer("lower", 0, 0, false, activated);
        HeldMoveLayer upper = new HeldMoveLayer("upper");
        DraggedButton pressed = new DraggedButton("upper");
        Widget lowerButton = lower.getChildren().getFirst();
        float lowerX = BUTTON_SIZE / 2;
        float upperX = LAYER_SIZE * 2 + BUTTON_SIZE / 2;
        float y = BUTTON_SIZE / 2;

        upper.setBounds(LAYER_SIZE * 2, 0, LAYER_SIZE, LAYER_SIZE);
        pressed.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        upper.add(pressed);
        upper.getController().bindAll().onActivated(widget -> activated.add("upper"));
        stack.push(lower);
        stack.push(upper);
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, upperX, y, false));
        stack.handleInput(InputEvent.createPointerMoved(lowerX, y));

        UiPointerTarget held = stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, lowerX, y);

        Assertions.assertSame(UiLayer.MoveRouting.PRESS_HOLDER, upper.getMoveRouting(), "the engine rule is the default");
        Assertions.assertEquals(1, pressed.drags);
        Assertions.assertEquals(0, upper.heldMoves, "the press holder takes the move through its input handling");
        Assertions.assertNull(lower.getHovered(), "the press holder takes the move");
        Assertions.assertNotNull(held);
        Assertions.assertSame(upper, held.getLayer());

        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, upperX, y));
        upper.setMoveRouting(UiLayer.MoveRouting.HOVER_UNDER_POINTER);
        upper.setHoveringWhilePressed(true);
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, upperX, y, false));

        Assertions.assertTrue(stack.handleInput(InputEvent.createPointerMoved(lowerX, y)));

        UiPointerTarget passed = stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, lowerX, y);
        UiPointerTarget release = stack.findPointerTarget(InputEvent.Type.BUTTON_RELEASED, lowerX, y);

        Assertions.assertEquals(2, pressed.drags, "the press holder still drags its widget");
        Assertions.assertEquals(1, upper.heldMoves, "the press holder's own handling of a held move drags it");
        Assertions.assertSame(pressed, upper.getPressed());
        Assertions.assertSame(upper, stack.findPressHolder());
        Assertions.assertSame(lowerButton, lower.getHovered(), "the hover goes on to the layer under the pointer");
        Assertions.assertNull(upper.getHovered());
        Assertions.assertNotNull(passed);
        Assertions.assertSame(lower, passed.getLayer(), "the move target answers by the same rule");
        Assertions.assertSame(lowerButton, passed.findWidget());
        Assertions.assertNotNull(release);
        Assertions.assertSame(pressed, release.findWidget(), "the release still goes to the press holder");

        stack.handleInput(InputEvent.createPointerMoved(upperX, y));

        Assertions.assertSame(pressed, upper.getHovered(), "back over the holder, its hover follows the pointer");
        Assertions.assertNull(lower.getHovered());

        stack.handleInput(InputEvent.createPointerMoved(lowerX, y));
        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, lowerX, y));

        Assertions.assertEquals(List.of("upper"), activated, "a release away from the pressed widget activates nothing");

        stack.hover(null);
        lower.setDispatched(false);
        upper.setDispatched(false);
        upper.press(pressed, BUTTON_SIZE / 2, y);

        Assertions.assertFalse(stack.handleInput(InputEvent.createPointerMoved(lowerX, y)), "layers routed by query leave the move to the scene");
        Assertions.assertNull(lower.getHovered());

        stack.hover(stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, lowerX, y));

        Assertions.assertSame(lowerButton, lower.getHovered(), "the client moves the hover to the layer under the pointer");
        Assertions.assertSame(pressed, upper.getPressed());
    }

    @Test
    void push_should_cancel_the_running_drag_for_a_modal_layer_and_place_the_layer() {
        UiLayerStack stack = new UiLayerStack();
        CountingDrag drag = new CountingDrag();
        UiLayer hud = createLayer("hud", 0, 0, false, new ArrayList<>());
        UiLayer popup = createLayer("popup", 0, 0, true, new ArrayList<>());

        hud.setPlacement(UiLayer.Placement.FILL);
        popup.setPlacement(UiLayer.Placement.CENTERED);
        popup.setMargin(BUTTON_SIZE);
        stack.place(SURFACE_SIZE, SURFACE_SIZE);
        stack.getPointerCapture().begin(drag);
        stack.push(hud);

        Assertions.assertEquals(0, drag.cancelled, "a layer that is not modal leaves the drag");
        Assertions.assertEquals(SURFACE_SIZE, hud.getWidth());

        stack.push(popup);

        Assertions.assertEquals(1, drag.cancelled);
        Assertions.assertEquals((SURFACE_SIZE - LAYER_SIZE) / 2, popup.getX());
        Assertions.assertEquals((int) (LAYER_SIZE + 2 * BUTTON_SIZE), stack.getMinimumWidth());
    }

    @Test
    void a_layer_of_its_own_space_takes_the_pointer_in_that_space_and_is_drawn_by_its_renderer() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        ScaledUiSpace space = new ScaledUiSpace(SPACE_WIDTH, SPACE_HEIGHT);
        CountingLayer dialog = new CountingLayer("dialog");
        Button button = new Button("dialog");
        ImageCanvas canvas = new ImageCanvas((int) SURFACE_SIZE, (int) SURFACE_SIZE);
        float buttonX = (SPACE_WIDTH - LAYER_SIZE) / 2 + BUTTON_SIZE / 2;
        float buttonY = (SPACE_HEIGHT - LAYER_SIZE) / 2 + BUTTON_SIZE / 2;

        button.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        dialog.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        dialog.add(button);
        dialog.getController().bindAll().onActivated(widget -> activated.add("dialog"));
        dialog.setPlacement(UiLayer.Placement.CENTERED);
        dialog.setSpace(space);
        space.setPlacement(SPACE_LEFT, SPACE_TOP, SPACE_SCALE, SPACE_SCALE);
        stack.place(SURFACE_SIZE, SURFACE_SIZE);
        stack.push(dialog);

        Assertions.assertEquals((SPACE_WIDTH - LAYER_SIZE) / 2, dialog.getX(), "the layer is centred in its space");
        Assertions.assertEquals(0, stack.getMinimumWidth(), "a layer of a space needs no room on the surface");
        Assertions.assertFalse(stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, buttonX, buttonY, false)),
                               "the surface point of the button's space position lies outside the layer");

        UiPointerTarget target = stack.findPointerTarget(InputEvent.Type.POINTER_MOVED, SPACE_LEFT + buttonX * SPACE_SCALE,
                                                         SPACE_TOP + buttonY * SPACE_SCALE);

        Assertions.assertNotNull(target);
        Assertions.assertSame(button, target.findWidget(), "the target is found in the layer's space");
        Assertions.assertEquals(buttonX - dialog.getX(), target.getX());

        click(stack, SPACE_LEFT + buttonX * SPACE_SCALE, SPACE_TOP + buttonY * SPACE_SCALE);

        Assertions.assertEquals(List.of("dialog"), activated);

        stack.draw(canvas);

        Assertions.assertEquals(0, dialog.draws, "the surface's drawing leaves the layer to its renderer");

        stack.draw(canvas, space);
        stack.draw(canvas, new ScaledUiSpace(SPACE_WIDTH, SPACE_HEIGHT));

        Assertions.assertEquals(1, dialog.draws);
        Assertions.assertThrows(IllegalArgumentException.class, () -> space.setPlacement(0, 0, 0, 1));
    }

    @Test
    void the_composition_reaches_the_focused_text_input_and_a_modal_layer_keeps_only_what_it_shows() {
        UiLayerStack stack = new UiLayerStack();
        UiLayer form = new UiLayer("form", Theme.EMPTY, false);
        TextInput input = new TextInput(TEXT_LIMIT);
        InputEvent composed = InputEvent.createCompositionChanged(new TextComposition(COMPOSED, 0, 1, 1));

        form.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        input.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        form.add(input);
        stack.push(form);

        Assertions.assertFalse(stack.isTakingText());
        Assertions.assertFalse(stack.handleInput(composed), "no text input has the focus");

        form.setFocused(input);

        Assertions.assertTrue(stack.isTakingText());
        Assertions.assertTrue(stack.isPassingKeys());
        Assertions.assertTrue(stack.handleInput(composed));
        Assertions.assertEquals(COMPOSED, input.getComposition().getText());
        Assertions.assertTrue(stack.handleInput(InputEvent.createCompositionCommitted(COMPOSED)));
        Assertions.assertEquals(COMPOSED, input.getText());

        UiLayer modal = createLayer("modal", 0, 0, true, new ArrayList<>());

        stack.push(modal);

        Assertions.assertFalse(stack.isTakingText(), "the modal layer has no text input");
        Assertions.assertFalse(stack.isPassingKeys());
        Assertions.assertFalse(stack.handleInput(composed), "the modal layer shows no composition");
        Assertions.assertTrue(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, 0)), "a modal layer takes every key");

        stack.remove(modal);

        Assertions.assertTrue(stack.handleInput(composed));

        form.setFocused(null);

        Assertions.assertNull(input.getComposition(), "losing the focus forgets the composition");
        Assertions.assertFalse(stack.isTakingText());
    }

    @Test
    void a_file_drop_goes_to_the_widget_under_the_pointer_like_a_press() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer screen = createLayer("screen", 0, 0, false, activated);
        DropTarget target = new DropTarget();
        List<Path> files = List.of(Path.of("game.rep"));

        target.setBounds(BUTTON_SIZE, BUTTON_SIZE, BUTTON_SIZE, BUTTON_SIZE);
        screen.add(target);
        stack.push(screen);

        Assertions.assertTrue(stack.handleInput(InputEvent.createFilesDropped(files, BUTTON_SIZE + 1, BUTTON_SIZE + 1)));
        Assertions.assertEquals(files, target.dropped);
        Assertions.assertFalse(stack.handleInput(InputEvent.createFilesDropped(files, 1, 1)), "a button takes no drop and is not solid");
        Assertions.assertFalse(stack.handleInput(InputEvent.createFilesDropped(files, SURFACE_SIZE - 1, SURFACE_SIZE - 1)));
        Assertions.assertTrue(activated.isEmpty());
        Assertions.assertSame(screen, stack.findPointerTarget(InputEvent.Type.FILES_DROPPED, BUTTON_SIZE + 1, BUTTON_SIZE + 1).getLayer());
    }
}
