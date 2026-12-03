package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds the open {@link UiLayer}s of a client in front-to-back order, with the {@link PointerCapture} of the running pointer drag: the one place
 * of layering and modality for dialogs, popups, overlays and HUD parts.
 * <p>
 * Input goes first to the running drag of the pointer capture (a pointer move and a button release). A pointer move goes to the first layer, top
 * first, that holds a press, is modal or hovers a widget under the pointer ({@link UiLayer#findHoverAt}); every other layer hovers nothing. A layer
 * whose press lets the hover go on ({@link UiLayer.MoveRouting#HOVER_UNDER_POINTER}) keeps only the press: it drags its pressed widget
 * ({@link UiLayer#handleHeldMove}), and the move hovers in the first layer, top first, that is modal or hovers a widget under the pointer. A
 * press goes to the first layer, top first, that takes it ({@link UiLayer#takesPointerAt}), a release to the layer holding a press, else like a
 * press; dropped files go like a press. Keys and characters go to the top modal layer, which takes them all, else to the layers top first until
 * one uses them; the events of the input method's composition go the same way, but a modal layer takes only those it uses. What no layer
 * takes belongs to what lies under the layers (the current scene). Opening a modal layer cancels the running drag. Whether a layer takes typed
 * text ({@link #isTakingText}) and whether the keys no layer uses go on ({@link #isPassingKeys}) tell the client when the input method
 * composes text.
 * <p>
 * A client that runs its own input procedures on the layers asks where a pointer event goes by the same routing without dispatching it
 * ({@link #findPointerTarget}) and moves the hover as a pointer move does ({@link #hover}); a layer's press is its own ({@link UiLayer#press},
 * {@link UiLayer#release}). Such layers are routed by query only ({@link UiLayer#setDispatched}): an event the routing gives one of them is
 * handed to no layer and belongs to what lies under the layers, where the client's procedures take it; a modal one still keeps the pointer and
 * the keys from the layers under it.
 * <p>
 * The stack draws its layers from bottom to top, a modal layer over its theme's {@link UiLayer#MODAL_BACKDROP_COLOR} across the surface.
 * <p>
 * A layer in a coordinate space of its own ({@link UiLayer#setSpace}, {@link UiSpace}) keeps its place in the order, modality and routing,
 * but is placed in the space's size, receives the pointer positions mapped from the surface into the space, adds nothing to the surface's
 * smallest size, and is drawn by the renderer of the space ({@link #draw(Canvas, UiSpace)}) instead of with the surface's layers
 * ({@link #draw(Canvas)}).
 */
public final class UiLayerStack {
    private static final int ALPHA_MASK = 0xFF;

    /**
     * Gives a layer an input event in its coordinates: a pointer or wheel event mapped into the layer's space, else the event itself.
     */
    private static @NotNull InputEvent toLayerEvent(@NotNull UiLayer layer, @NotNull InputEvent event) {
        UiSpace space = layer.findSpace();

        if (space == null || !event.hasPosition()) {
            return event;
        }

        return event.createAt(space.toSpaceX(event.getX()), space.toSpaceY(event.getY()));
    }

    /**
     * Maps an x on the surface into the space of a layer.
     */
    private static float toSpaceX(@NotNull UiLayer layer, float x) {
        UiSpace space = layer.findSpace();

        return space != null ? space.toSpaceX(x) : x;
    }

    /**
     * Maps a y on the surface into the space of a layer.
     */
    private static float toSpaceY(@NotNull UiLayer layer, float y) {
        UiSpace space = layer.findSpace();

        return space != null ? space.toSpaceY(y) : y;
    }


    private final @NotNull List<@NotNull UiLayer> layers;
    private final @NotNull PointerCapture pointerCapture;

    private float surfaceWidth;
    private float surfaceHeight;

    /**
     * Creates an empty {@link UiLayerStack} instance.
     */
    public UiLayerStack() {
        this.layers         = new ArrayList<>();
        this.pointerCapture = new PointerCapture();

        this.surfaceWidth  = 0;
        this.surfaceHeight = 0;
    }

    /**
     * @return the open layers, top first, unmodifiable
     */
    public @NotNull List<@NotNull UiLayer> getLayers() {
        return Collections.unmodifiableList(this.layers);
    }

    /**
     * @return the layer drawn last and asked first, or {@code null} without layers
     */
    public @Nullable UiLayer getTop() {
        return this.layers.isEmpty() ? null : this.layers.getFirst();
    }

    /**
     * @return the top modal layer, or {@code null} if no modal layer is open
     */
    public @Nullable UiLayer getModal() {
        for (UiLayer layer : this.layers) {
            if (layer.isModal()) {
                return layer;
            }
        }

        return null;
    }

    /**
     * @return {@code true} if a modal layer is open, {@code false} otherwise
     */
    public boolean hasModal() {
        return this.getModal() != null;
    }

    /**
     * Returns whether typed text goes to a layer that takes text ({@link UiLayer#isTakingText}): the top modal layer when one is open, else
     * any layer; a layer routed by query only takes none.
     *
     * @return {@code true} if a layer takes typed text, {@code false} otherwise
     */
    public boolean isTakingText() {
        UiLayer modal = this.getModal();

        if (modal != null) {
            return modal.isDispatched() && modal.isTakingText();
        }

        for (UiLayer layer : this.layers) {
            if (layer.isDispatched() && layer.isTakingText()) {
                return true;
            }
        }

        return false;
    }

    /**
     * @return {@code true} if the keys and typed text no layer uses go on to what lies under the layers: no modal layer is open, or the top one
     *         is routed by query only, {@code false} otherwise
     */
    public boolean isPassingKeys() {
        UiLayer modal = this.getModal();

        return modal == null || !modal.isDispatched();
    }

    /**
     * @return the pointer capture of the client's drags, cancelled when a modal layer opens
     */
    public @NotNull PointerCapture getPointerCapture() {
        return this.pointerCapture;
    }

    /**
     * @return the smallest surface width every open layer of the surface fits
     */
    public int getMinimumWidth() {
        int width = 0;

        for (UiLayer layer : this.layers) {
            if (layer.findSpace() == null) {
                width = Math.max(width, layer.getMinimumWidth());
            }
        }

        return width;
    }

    /**
     * @return the smallest surface height every open layer of the surface fits
     */
    public int getMinimumHeight() {
        int height = 0;

        for (UiLayer layer : this.layers) {
            if (layer.findSpace() == null) {
                height = Math.max(height, layer.getMinimumHeight());
            }
        }

        return height;
    }


    /**
     * Opens a layer over the others and places it on the last surface or in its space; a layer already open moves to the top. A modal layer
     * cancels the running pointer drag.
     *
     * @param layer the layer
     */
    public void push(@NotNull UiLayer layer) {
        if (layer.isModal()) {
            this.pointerCapture.cancel();
        }

        this.layers.remove(layer);
        this.layers.addFirst(layer);
        this.placeLayer(layer);
    }

    /**
     * Closes a layer; it gives up its hover and press.
     *
     * @param layer the layer
     * @return {@code true} if the layer was open, {@code false} otherwise
     */
    public boolean remove(@NotNull UiLayer layer) {
        if (!this.layers.remove(layer)) {
            return false;
        }

        layer.setHovered(null);
        layer.cancelPress();

        return true;
    }

    /**
     * @param layer the layer
     * @return {@code true} if the layer is open on this stack, {@code false} otherwise
     */
    public boolean contains(@NotNull UiLayer layer) {
        return this.layers.contains(layer);
    }

    /**
     * Places every layer on a surface, a layer in a space of its own in the space's size ({@link UiLayer#place}); the stack keeps the size for
     * the layers opened later.
     *
     * @param width  the surface width in logical units
     * @param height the surface height in logical units
     */
    public void place(float width, float height) {
        this.surfaceWidth  = width;
        this.surfaceHeight = height;

        for (int index = 0; index < this.layers.size(); index++) {
            this.placeLayer(this.layers.get(index));
        }
    }

    private void placeLayer(@NotNull UiLayer layer) {
        UiSpace space = layer.findSpace();

        if (space == null) {
            layer.place(this.surfaceWidth, this.surfaceHeight);
        } else {
            layer.place(space.getWidth(), space.getHeight());
        }
    }

    /**
     * Finds the layer that holds a press, for a client that runs its own input procedures: the layer whose pressed widget a pointer move drags
     * and a button release goes to.
     *
     * @return the first layer, top first, whose widget holds a press, or {@code null} if no layer holds one
     */
    public @Nullable UiLayer findPressHolder() {
        for (UiLayer layer : this.layers) {
            if (layer.hasPressedWidget()) {
                return layer;
            }
        }

        return null;
    }

    /**
     * Finds where a pointer event at a point of the surface goes by the stack's routing and modality, without dispatching it: for a pointer move
     * the first layer, top first, that holds a press, is modal or hovers a widget under the point ({@link UiLayer#findHoverAt}), and while a layer
     * whose press lets the hover go on holds a press ({@link UiLayer.MoveRouting#HOVER_UNDER_POINTER}) the first that is modal or hovers a widget
     * under the point, which the hover goes to (the press stays with {@link #findPressHolder}); for a button press, a wheel movement or a file drop
     * the first layer, top first, that takes the press ({@link UiLayer#takesPointerAt}); for a button release the layer holding a press, else as
     * for a press.
     * The widget is the one holding the layer's press, else the one under the point; for a pointer move the hovered one under the point, unless the
     * layer holds a press and keeps its hover. A layer in a space of its own is asked at the point mapped into its space; a layer routed by query
     * only is asked like any other. The running drag of the pointer capture, which takes a pointer move and a button release first, is not asked
     * ({@link #getPointerCapture()}).
     *
     * @param type the type of the pointer event: a pointer move, a button press or release, a wheel movement or a file drop
     * @param x    the x on the surface
     * @param y    the y on the surface
     * @return the layer, its widget the event reaches and the point in the layer's coordinates, or {@code null} if the event belongs to what
     *         lies under the layers
     * @throws IllegalArgumentException if the type is not that of a pointer, wheel or file drop event
     */
    public @Nullable UiPointerTarget findPointerTarget(@NotNull InputEvent.Type type, float x, float y) {
        UiLayer target = switch (type) {
            case POINTER_MOVED -> this.findMoveLayer(x, y);
            case BUTTON_PRESSED, WHEEL_SCROLLED, FILES_DROPPED -> this.findPressLayer(x, y);
            case BUTTON_RELEASED -> {
                UiLayer holder = this.findPressHolder();

                yield holder != null ? holder : this.findPressLayer(x, y);
            }
            case KEY_PRESSED, KEY_REPEATED, KEY_RELEASED, CHARACTER_TYPED, COMPOSITION_CHANGED, COMPOSITION_COMMITTED, COMPOSITION_CANCELED ->
                    throw Exceptions.newIllegalArgumentException("A {0} event has no pointer target.", type);
        };

        if (target == null) {
            return null;
        }

        float layerX = toSpaceX(target, x) - target.getX();
        float layerY = toSpaceY(target, y) - target.getY();
        Widget pressed = target.getPressed();
        boolean hovering = type == InputEvent.Type.POINTER_MOVED && (pressed == null || target.isHoveringWhilePressed());

        if (hovering) {
            return new UiPointerTarget(target, target.findHoverAt(layerX, layerY), layerX, layerY);
        }

        return new UiPointerTarget(target, pressed != null ? pressed : target.findWidgetAt(layerX, layerY), layerX, layerY);
    }

    /**
     * Moves the hover as a pointer move does, without dispatching the move: the target's layer hovers the target's widget unless it holds a
     * press and keeps its hover ({@link UiLayer#isHoveringWhilePressed}), and every other layer hovers nothing.
     *
     * @param target the target of a pointer move ({@link #findPointerTarget} of {@link InputEvent.Type#POINTER_MOVED}), or {@code null} to
     *               hover nothing
     */
    public void hover(@Nullable UiPointerTarget target) {
        if (target == null) {
            this.clearHovers(null);

            return;
        }

        UiLayer targetLayer = target.getLayer();

        this.clearHovers(targetLayer);

        if (!targetLayer.hasPressedWidget() || targetLayer.isHoveringWhilePressed()) {
            targetLayer.setHovered(target.findWidget());
        }
    }

    /**
     * Handles an input event: the running drag first, then the layers as the class describes; a layer in a space of its own receives the
     * pointer position mapped into its space. An event the routing gives a layer routed by query only ({@link UiLayer#isDispatched}) is handed to
     * no layer: it belongs to what lies under the layers, and the other layers' hovers are cleared as for any pointer move. A pointer move that
     * reaches both a press holder that lets the hover go on and another layer under the pointer belongs to what lies under the layers when
     * either of them is routed by query only.
     *
     * @param event the event, positions on the surface
     * @return {@code true} if the drag or a layer took the event, {@code false} if it belongs to what lies under the layers
     */
    public boolean handleInput(@NotNull InputEvent event) {
        if (this.pointerCapture.handleInput(event)) {
            return true;
        }

        return switch (event.getType()) {
            case POINTER_MOVED -> this.movePointer(event);
            case BUTTON_PRESSED, WHEEL_SCROLLED, FILES_DROPPED -> this.routePointer(event);
            case BUTTON_RELEASED -> {
                UiLayer holder = this.findPressHolder();

                yield holder != null ? holder.isDispatched() && holder.handleInput(toLayerEvent(holder, event)) : this.routePointer(event);
            }
            case KEY_PRESSED, KEY_REPEATED, KEY_RELEASED, CHARACTER_TYPED, COMPOSITION_CHANGED, COMPOSITION_COMMITTED, COMPOSITION_CANCELED ->
                    this.routeKey(event);
        };
    }

    private boolean movePointer(@NotNull InputEvent event) {
        UiLayer holder = this.findPressHolder();
        UiLayer target = this.findMoveLayer(event.getX(), event.getY());

        this.clearHovers(target);

        if (holder == null || holder == target || holder.getMoveRouting() == UiLayer.MoveRouting.PRESS_HOLDER) {
            return target != null && target.isDispatched() && (target.handleInput(toLayerEvent(target, event)) || target.isModal());
        }

        if (holder.isDispatched()) {
            holder.handleHeldMove(toLayerEvent(holder, event));
        }

        if (target != null && target.isDispatched()) {
            target.handleInput(toLayerEvent(target, event));
        }

        return holder.isDispatched() && (target == null || target.isDispatched());
    }

    private boolean routePointer(@NotNull InputEvent event) {
        UiLayer target = this.findPressLayer(event.getX(), event.getY());

        return target != null && target.isDispatched() && (target.handleInput(toLayerEvent(target, event)) || target.isModal());
    }

    /**
     * Finds the layer a pointer move goes to: the first layer, top first, that holds a press, is modal or hovers a widget under the point; while a
     * layer whose press lets the hover go on holds a press, the first that is modal or hovers a widget under the point.
     */
    private @Nullable UiLayer findMoveLayer(float x, float y) {
        UiLayer holder = this.findPressHolder();
        boolean holderTakesMove = holder == null || holder.getMoveRouting() == UiLayer.MoveRouting.PRESS_HOLDER;

        for (UiLayer layer : this.layers) {
            if (holderTakesMove && layer.hasPressedWidget() || layer.isModal() ||
                layer.findHoverAt(toSpaceX(layer, x) - layer.getX(), toSpaceY(layer, y) - layer.getY()) != null) {
                return layer;
            }
        }

        return null;
    }

    /**
     * Finds the layer a press goes to: the first layer, top first, that takes it.
     */
    private @Nullable UiLayer findPressLayer(float x, float y) {
        for (UiLayer layer : this.layers) {
            if (layer.takesPointerAt(toSpaceX(layer, x), toSpaceY(layer, y))) {
                return layer;
            }
        }

        return null;
    }

    /**
     * Takes the hover from every layer but one.
     */
    private void clearHovers(@Nullable UiLayer kept) {
        for (UiLayer layer : this.layers) {
            if (layer != kept) {
                layer.setHovered(null);
            }
        }
    }

    /**
     * Routes a key, a character or an event of the composition: the top modal layer takes it (a modal layer routed by query only leaves it to
     * what lies under the layers; a composition event only if it uses it), else the dispatched layers top first until one uses it.
     */
    private boolean routeKey(@NotNull InputEvent event) {
        UiLayer modal = this.getModal();

        if (modal != null) {
            return modal.isDispatched() && (modal.handleInput(event) || !event.isCompositionEvent());
        }

        for (UiLayer layer : List.copyOf(this.layers)) {
            if (layer.isDispatched() && layer.handleInput(event)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Draws the layers of the surface from bottom to top, a modal layer over its backdrop colour across the surface; the layers in a space of
     * their own are left to the renderer of their space.
     *
     * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @throws WidgetDrawException if a resource a widget draws cannot be read
     */
    public void draw(@NotNull Canvas canvas) {
        this.drawLayers(canvas, null);
    }

    /**
     * Draws the layers of a space from bottom to top on the canvas of the space's target, in the space's units, a modal layer over its backdrop
     * colour across the canvas: what the renderer of the space calls when it draws its target.
     *
     * @param canvas the canvas that draws into the space's target, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param space  the space
     * @throws WidgetDrawException if a resource a widget draws cannot be read
     */
    public void draw(@NotNull Canvas canvas, @NotNull UiSpace space) {
        this.drawLayers(canvas, space);
    }

    private void drawLayers(@NotNull Canvas canvas, @Nullable UiSpace space) {
        for (int index = this.layers.size() - 1; index >= 0; index--) {
            UiLayer layer = this.layers.get(index);

            if (layer.findSpace() != space) {
                continue;
            }

            int backdrop = layer.getTheme().getColor(UiLayer.MODAL_BACKDROP_COLOR);

            if (layer.isModal() && (backdrop & ALPHA_MASK) != 0) {
                canvas.fillRectangle(0, 0, canvas.getWidth(), canvas.getHeight(), backdrop);
            }

            layer.draw(canvas);
        }
    }

    /**
     * Closes every layer and cancels the running pointer drag.
     */
    public void close() {
        this.pointerCapture.cancel();

        while (!this.layers.isEmpty()) {
            this.remove(this.layers.getFirst());
        }
    }
}
