package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the routing of pointer and key input through the open layers, modality, placement and the pointer capture of the layer stack.
 */
final class UiLayerStackTest {
    private static final float LAYER_SIZE = 50;
    private static final float BUTTON_SIZE = 20;
    private static final float SURFACE_SIZE = 400;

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
}
