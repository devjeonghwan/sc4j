package org.fogofwarlabs.sc4j.engine.client.ui;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names where a pointer event at a point goes on a {@link UiLayerStack} by the stack's routing and modality
 * ({@link UiLayerStack#findPointerTarget}): the layer that takes it, the widget of the layer it reaches, if any, and the point in the layer's
 * coordinates. A client that runs its own input procedures on the stack's layers asks for it instead of dispatching the event.
 */
public final class UiPointerTarget {
    private final @NotNull UiLayer layer;
    private final @Nullable Widget widget;
    private final float x;
    private final float y;

    /**
     * Creates a {@link UiPointerTarget} instance.
     *
     * @param layer  the layer that takes the event
     * @param widget the widget of the layer the event reaches, or {@code null} for the layer's empty area
     * @param x      the x relative to the layer, in the layer's space
     * @param y      the y relative to the layer, in the layer's space
     */
    UiPointerTarget(@NotNull UiLayer layer, @Nullable Widget widget, float x, float y) {
        this.layer  = layer;
        this.widget = widget;
        this.x      = x;
        this.y      = y;
    }

    /**
     * @return the layer that takes the event
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }

    /**
     * @return the widget of the layer the event reaches: the widget holding the layer's press, else the widget under the point
     *         ({@link UiLayer#findWidgetAt}); or {@code null} for the layer's empty area, such as that of a modal layer
     */
    public @Nullable Widget findWidget() {
        return this.widget;
    }

    /**
     * @return the x of the point relative to the layer, in the layer's space
     */
    public float getX() {
        return this.x;
    }

    /**
     * @return the y of the point relative to the layer, in the layer's space
     */
    public float getY() {
        return this.y;
    }
}
