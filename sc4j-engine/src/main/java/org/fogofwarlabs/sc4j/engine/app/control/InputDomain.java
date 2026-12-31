package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.app.InjectedInput;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorParameterException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;

/**
 * Hands mouse and key events of a program to a client, with the names and values of the Chrome DevTools Protocol. Positions are pixels of the
 * picture. A key or button that was pressed stays down until it is released ({@link #releaseHeld()}).
 */
final class InputDomain implements ScriptInspectorDomain {
    private static final @NotNull String NAME = "Input";

    private static final int ALT_BIT = 1;
    private static final int CONTROL_BIT = 2;
    private static final int META_BIT = 4;
    private static final int SHIFT_BIT = 8;

    /**
     * The wheel distance of one notch in pixels.
     */
    private static final double WHEEL_NOTCH_PIXELS = 100.0;

    /**
     * The names of the modifier keys that stand for the left and the right one.
     */
    private static final @NotNull Set<@NotNull String> SIDED_KEYS = Set.of("Shift", "Control", "Alt", "Meta");
    private static final @NotNull String LEFT_SIDE = "Left";

    /**
     * Maps the modifiers of the protocol to the modifier mask of the engine.
     */
    private static int readModifiers(@NotNull ScriptInspectorRequest request) {
        int bits = request.getInt("modifiers", 0);
        int modifiers = 0;

        if ((bits & ALT_BIT) != 0) {
            modifiers |= KeyModifier.ALT.getMask();
        }

        if ((bits & CONTROL_BIT) != 0) {
            modifiers |= KeyModifier.CONTROL.getMask();
        }

        if ((bits & META_BIT) != 0) {
            modifiers |= KeyModifier.SUPER.getMask();
        }

        if ((bits & SHIFT_BIT) != 0) {
            modifiers |= KeyModifier.SHIFT.getMask();
        }

        return modifiers;
    }

    private static float readPosition(@NotNull ScriptInspectorRequest request, @NotNull String name) {
        if (request.getParameters().get(name) == null) {
            throw new ScriptInspectorParameterException(name, "a number");
        }

        return (float) request.getNumber(name, 0);
    }

    private static @NotNull PointerButton readButton(@NotNull ScriptInspectorRequest request) {
        String button = request.findText("button");

        return switch (button != null ? button : "none") {
            case "left" -> PointerButton.LEFT;
            case "middle" -> PointerButton.MIDDLE;
            case "right" -> PointerButton.RIGHT;
            case "back" -> PointerButton.BUTTON_4;
            case "forward" -> PointerButton.BUTTON_5;
            default -> throw new ScriptInspectorParameterException("button", "'left', 'middle', 'right', 'back' or 'forward'");
        };
    }

    /**
     * Reads the key of a request: by its code, else by the character or name in {@code key}.
     */
    private static @NotNull Key readKey(@NotNull ScriptInspectorRequest request) {
        String code = request.findText("code");
        String keyName = request.findText("key");
        Key key = code != null ? Key.findOfCode(code) : null;

        if (key == null && keyName != null) {
            key = findOfKeyName(keyName);
        }

        if (key == null) {
            throw new ScriptInspectorParameterException("code", "the code of a key, such as 'KeyQ', or 'key' its name");
        }

        return key;
    }

    private static @Nullable Key findOfKeyName(@NotNull String keyName) {
        if (keyName.codePointCount(0, keyName.length()) == 1) {
            return Key.findOfCharacter(keyName.codePointAt(0));
        }

        return Key.findOfCode(SIDED_KEYS.contains(keyName) ? keyName + LEFT_SIDE : keyName);
    }


    private final @NotNull InjectedInput input;

    private boolean pressed;

    /**
     * Creates an {@link InputDomain} instance.
     *
     * @param input takes the events
     */
    InputDomain(@NotNull InjectedInput input) {
        this.input = input;

        this.pressed = false;
    }

    /**
     * @return the name of the domain, the text before the dot of its methods and events
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Handles a request on the client thread at the start of a frame.
     *
     * @param request the request
     * @throws ScriptInspectorParameterException if a parameter of the request is missing or has a wrong type or value
     */
    @Override
    public void handleRequest(@NotNull ScriptInspectorRequest request) {
        switch (request.getMethod()) {
            case "dispatchMouseEvent" -> this.dispatchMouseEvent(request);
            case "dispatchKeyEvent" -> this.dispatchKeyEvent(request);
            case "insertText" -> this.typeText(request.getText("text"));
            default -> {
                request.failUnknownMethod();

                return;
            }
        }

        request.reply(Map.of());
    }

    private void dispatchMouseEvent(@NotNull ScriptInspectorRequest request) {
        String type = request.getText("type");
        float x = readPosition(request, "x");
        float y = readPosition(request, "y");
        int modifiers = readModifiers(request);

        switch (type) {
            case "mousePressed" -> {
                PointerButton button = readButton(request);

                this.pressed = true;

                this.input.movePointer(x, y);
                this.input.pressButton(button, modifiers);
            }
            case "mouseReleased" -> {
                PointerButton button = readButton(request);

                this.input.movePointer(x, y);
                this.input.releaseButton(button, modifiers);
            }
            case "mouseMoved" -> this.input.movePointer(x, y);
            case "mouseWheel" -> {
                double horizontalOffset = request.getNumber("deltaX", 0) / WHEEL_NOTCH_PIXELS;
                double verticalOffset = -request.getNumber("deltaY", 0) / WHEEL_NOTCH_PIXELS;

                this.input.movePointer(x, y);
                this.input.scrollWheel(horizontalOffset, verticalOffset);
            }
            default -> throw new ScriptInspectorParameterException("type", "'mousePressed', 'mouseReleased', 'mouseMoved' or 'mouseWheel'");
        }
    }

    private void dispatchKeyEvent(@NotNull ScriptInspectorRequest request) {
        String type = request.getText("type");

        switch (type) {
            case "keyDown", "rawKeyDown" -> {
                Key key = readKey(request);
                int modifiers = readModifiers(request);
                String text = request.findText("text");

                if (request.getFlag("autoRepeat", false) || this.input.isKeyDown(key)) {
                    this.input.repeatKey(key, modifiers);
                } else {
                    this.pressed = true;

                    this.input.pressKey(key, modifiers);
                }

                if (text != null && type.equals("keyDown")) {
                    this.typeText(text);
                }
            }
            case "keyUp" -> this.input.releaseKey(readKey(request), readModifiers(request));
            case "char" -> this.typeText(request.getText("text"));
            default -> throw new ScriptInspectorParameterException("type", "'keyDown', 'rawKeyDown', 'keyUp' or 'char'");
        }
    }

    /**
     * Types a text without its control characters, which a keyboard gives as keys only.
     */
    private void typeText(@NotNull String text) {
        text.codePoints().filter(codePoint -> !Character.isISOControl(codePoint)).forEach(this.input::typeCharacter);
    }

    /**
     * Releases what is held down if a request pressed a key or button since the last release.
     */
    void releaseHeld() {
        if (!this.pressed) {
            return;
        }

        this.pressed = false;

        this.input.releaseAll();
    }
}
