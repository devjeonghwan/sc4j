package org.fogofwarlabs.sc4j.engine.client.ui;

import org.jetbrains.annotations.NotNull;

/**
 * Receives what the user does with the widgets of a {@link UiLayer}: the game's dialog procedure.
 */
public interface UiListener {
    /**
     * Called when a widget is activated: a released press, Enter, Escape or a hotkey.
     *
     * @param layer  the layer
     * @param widget the activated widget
     */
    void onActivated(@NotNull UiLayer layer, @NotNull Widget widget);

    /**
     * Called when the pointer moves onto a widget that takes it, for example to play a hover sound. The default does nothing.
     *
     * @param layer  the layer
     * @param widget the hovered widget
     */
    default void onHovered(@NotNull UiLayer layer, @NotNull Widget widget) {
    }

    /**
     * Called when Escape reaches a layer without a cancel widget.
     *
     * @param layer the layer
     */
    default void onCancelled(@NotNull UiLayer layer) {
    }
}
