package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Makes the input events of a program that drives a client, such as an input script, and hands them on as window input. It keeps the pointer, where
 * the button and wheel events happen, and the keys and buttons the program holds down. Positions are framebuffer pixels and may lie outside the
 * picture, as a pointer can leave the window.
 * <p>
 * Its button presses are paired into double presses together with those of the window, or apart from them so that the presses of the person do
 * not change those of the program.
 */
@ApiStatus.Internal
public final class InjectedInput {
    private final @NotNull InputListener listener;
    private final @NotNull DoublePressDetector windowPresses;
    private final @NotNull DoublePressDetector doublePresses;
    private final @NotNull LongSupplier clock;

    private final @NotNull Set<@NotNull Key> heldKeys;
    private final @NotNull Set<@NotNull PointerButton> heldButtons;

    private float pointerX;
    private float pointerY;

    /**
     * Creates an {@link InjectedInput} instance with the pointer in the top left corner and nothing held down.
     *
     * @param listener      receives the events, their positions in framebuffer pixels
     * @param windowPresses pairs the button presses of the window; its interval and distance hold here too
     * @param pairedApart   {@code true} to pair the presses of the program apart from those of the window, {@code false} to pair them together
     * @param clock         the clock of the button presses in milliseconds
     */
    InjectedInput(@NotNull InputListener listener, @NotNull DoublePressDetector windowPresses, boolean pairedApart, @NotNull LongSupplier clock) {
        this.listener      = listener;
        this.windowPresses = windowPresses;
        this.doublePresses = pairedApart ? new DoublePressDetector() : windowPresses;
        this.clock         = clock;

        this.heldKeys    = EnumSet.noneOf(Key.class);
        this.heldButtons = EnumSet.noneOf(PointerButton.class);

        this.pointerX = 0;
        this.pointerY = 0;
    }

    /**
     * @param key the key
     * @return {@code true} if the key was pressed and not released since, {@code false} otherwise
     */
    public boolean isKeyDown(@NotNull Key key) {
        return this.heldKeys.contains(key);
    }

    /**
     * @param button the button
     * @return {@code true} if the button was pressed and not released since, {@code false} otherwise
     */
    public boolean isButtonDown(@NotNull PointerButton button) {
        return this.heldButtons.contains(button);
    }


    /**
     * Presses a key and holds it down.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void pressKey(@NotNull Key key, int modifiers) {
        this.heldKeys.add(key);
        this.listener.onInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, modifiers));
    }

    /**
     * Repeats a key, as a keyboard does while the key is held.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void repeatKey(@NotNull Key key, int modifiers) {
        this.listener.onInput(InputEvent.createKey(InputEvent.Type.KEY_REPEATED, key, modifiers));
    }

    /**
     * Releases a key.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void releaseKey(@NotNull Key key, int modifiers) {
        this.heldKeys.remove(key);
        this.listener.onInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, modifiers));
    }

    /**
     * Types a character.
     *
     * @param codePoint the Unicode code point
     */
    public void typeCharacter(int codePoint) {
        this.listener.onInput(InputEvent.createCharacterTyped(codePoint));
    }

    /**
     * Moves the pointer.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    public void movePointer(float x, float y) {
        this.pointerX = x;
        this.pointerY = y;

        this.listener.onInput(InputEvent.createPointerMoved(x, y));
    }

    /**
     * Presses a pointer button at the pointer and holds it down; a second press in time and near the first is a double press.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void pressButton(@NotNull PointerButton button, int modifiers) {
        this.doublePresses.setTimeLimit(this.windowPresses.getTimeLimit());
        this.doublePresses.setDistanceLimit(this.windowPresses.getDistanceLimit());

        boolean doublePress = this.doublePresses.press(button, this.clock.getAsLong(),
                                                       (int) Math.floor(this.pointerX), (int) Math.floor(this.pointerY));

        this.heldButtons.add(button);
        this.listener.onInput(InputEvent.createButtonPressed(button, modifiers, this.pointerX, this.pointerY, doublePress));
    }

    /**
     * Releases a pointer button at the pointer.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void releaseButton(@NotNull PointerButton button, int modifiers) {
        this.heldButtons.remove(button);
        this.listener.onInput(InputEvent.createButtonReleased(button, modifiers, this.pointerX, this.pointerY));
    }

    /**
     * Turns the wheel at the pointer.
     *
     * @param horizontalOffset the horizontal wheel offset
     * @param verticalOffset   the vertical wheel offset
     */
    public void scrollWheel(double horizontalOffset, double verticalOffset) {
        this.listener.onInput(InputEvent.createWheelScrolled(horizontalOffset, verticalOffset, this.pointerX, this.pointerY));
    }

    /**
     * Releases the buttons and then the keys that are held down, without modifiers.
     */
    public void releaseAll() {
        for (PointerButton button : List.copyOf(this.heldButtons)) {
            this.releaseButton(button, 0);
        }

        for (Key key : List.copyOf(this.heldKeys)) {
            this.releaseKey(key, 0);
        }
    }
}
