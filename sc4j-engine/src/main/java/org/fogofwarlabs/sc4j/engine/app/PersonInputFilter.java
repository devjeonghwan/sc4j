package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Decides which input of the person at the window reaches a client that a program controls: all of it while the control hears the person
 * ({@link ClientControl#isPersonHeard()}), none otherwise. A release passes only if its press passed, whatever the control does meanwhile.
 */
final class PersonInputFilter {
    private final @NotNull ClientControl control;

    private final @NotNull Set<@NotNull Key> heldKeys;
    private final @NotNull Set<@NotNull PointerButton> heldButtons;

    /**
     * Creates a {@link PersonInputFilter} instance without held keys and buttons.
     *
     * @param control the control of the client
     */
    PersonInputFilter(@NotNull ClientControl control) {
        this.control = control;

        this.heldKeys    = EnumSet.noneOf(Key.class);
        this.heldButtons = EnumSet.noneOf(PointerButton.class);
    }


    /**
     * Decides whether an event reaches the client, and keeps the keys and buttons whose press passed.
     *
     * @param event the event of the window
     * @return {@code true} if the event reaches the client, {@code false} if it is dropped
     */
    boolean accept(@NotNull InputEvent event) {
        boolean heard = this.control.isPersonHeard();

        switch (event.getType()) {
            case KEY_PRESSED -> {
                if (heard) {
                    this.heldKeys.add(event.getKey());
                }

                return heard;
            }
            case BUTTON_PRESSED -> {
                if (heard) {
                    this.heldButtons.add(Objects.requireNonNull(event.findButton()));
                }

                return heard;
            }
            case KEY_RELEASED -> {
                return this.heldKeys.remove(event.getKey());
            }
            case BUTTON_RELEASED -> {
                return this.heldButtons.remove(Objects.requireNonNull(event.findButton()));
            }
            case COMPOSITION_CANCELED -> {
                return true;
            }
            default -> {
                return heard;
            }
        }
    }
}
