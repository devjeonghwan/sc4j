package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.InjectedInput;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptErrorType;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.*;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Gives script code the object {@code control} ({@code control.js}, declared in {@code control.d.ts}), whose functions add
 * {@link ControlOperation}s.
 */
final class ControlScript implements ScriptConsoleApi {
    private static final @NotNull String PRELUDE_NAME = "control.js";

    private static @NotNull String readPrelude() {
        try (InputStream input = ControlScript.class.getResourceAsStream(PRELUDE_NAME)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The resource {0} is missing", PRELUDE_NAME);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    private static int readTicks(@NotNull ScriptCall call, int index) throws ScriptException {
        int ticks = call.getInt(index);

        if (ticks < 1) {
            throw new ScriptException(ScriptErrorType.RANGE_ERROR, "'ticks' must be 1 or more");
        }

        return ticks;
    }

    private static @NotNull Key readKey(@NotNull ScriptCall call, int index) throws ScriptException {
        String name = call.getString(index);
        Key key = Key.findOfName(name);

        if (key == null) {
            throw new ScriptException(ScriptErrorType.RANGE_ERROR, Exceptions.format("Unknown key: {0}", name));
        }

        return key;
    }

    private static @NotNull PointerButton readButton(@NotNull ScriptCall call, int index) throws ScriptException {
        String name = call.getString(index);

        return switch (name) {
            case "left" -> PointerButton.LEFT;
            case "right" -> PointerButton.RIGHT;
            case "middle" -> PointerButton.MIDDLE;
            default -> throw new ScriptException(ScriptErrorType.RANGE_ERROR, Exceptions.format("Unknown button: {0}", name));
        };
    }

    private static int readModifiers(@NotNull ScriptCall call, int index) throws ScriptException {
        if (!(call.findPlainValue(index) instanceof List<?> names)) {
            throw new ScriptException(ScriptErrorType.TYPE_ERROR, "'modifiers' must be an array");
        }

        int modifiers = 0;

        for (Object name : names) {
            modifiers |= switch (String.valueOf(name)) {
                case "shift" -> KeyModifier.SHIFT.getMask();
                case "control" -> KeyModifier.CONTROL.getMask();
                case "alt" -> KeyModifier.ALT.getMask();
                default -> throw new ScriptException(ScriptErrorType.RANGE_ERROR, Exceptions.format("Unknown modifier: {0}", name));
            };
        }

        return modifiers;
    }

    /**
     * Finds the character that a key types with modifiers, as an input script types it.
     *
     * @return the code point, or {@code 0} if the key types none
     */
    private static int findCharacter(@NotNull Key key, int modifiers) {
        if (KeyModifier.CONTROL.isIn(modifiers) || KeyModifier.ALT.isIn(modifiers)) {
            return 0;
        }

        int character = key.getDefaultCharacter();

        return KeyModifier.SHIFT.isIn(modifiers) ? Character.toUpperCase(character) : character;
    }


    private final @NotNull ClientControl control;

    /**
     * Creates a {@link ControlScript} instance.
     *
     * @param control the control of the client
     */
    ControlScript(@NotNull ClientControl control) {
        this.control = control;
    }


    /**
     * Adds the functions and preludes of the API to a console that opens.
     *
     * @param definition the definition of the console
     */
    @Override
    public void define(@NotNull ScriptConsoleDefinition definition) {
        definition.definePromiseFunction("advanceGame", 3, this::advance)
                  .definePromiseFunction("pressKey", 3, this::press)
                  .definePromiseFunction("clickButton", 5, this::click)
                  .definePromiseFunction("takePicture", 1, this::takePicture)
                  .addPrelude(PRELUDE_NAME, readPrelude());
    }

    /**
     * Records an advance: the ticks, the id of the condition or {@code null}, and the time limit in milliseconds or {@code null}.
     */
    private void advance(@NotNull ScriptCall call, @NotNull ScriptConsolePromise promise) throws ScriptException {
        int ticks = readTicks(call, 0);
        double timeLimit = call.isNull(2) ? SimulationAdvance.NO_TIME_LIMIT : call.getDouble(2);
        ScriptConsole console = this.control.findConsole();

        if (console == null) {
            throw new ScriptException("The console is not open yet");
        }

        ScriptConsoleCondition condition = call.isNull(1) ? null : console.getCondition(call.getInt(1));

        this.control.getOperations().add(new ControlAdvance(this.control.getSimulation(), new PromiseReply(promise), ticks, condition,
                                                            (long) Math.ceil(timeLimit)));
    }

    /**
     * Records a press of a key: the name of the key, the names of the modifiers and the ticks.
     */
    private void press(@NotNull ScriptCall call, @NotNull ScriptConsolePromise promise) throws ScriptException {
        InjectedInput input = this.control.getClient().getInjectedInput();
        Key key = readKey(call, 0);
        int modifiers = readModifiers(call, 1);
        int ticks = readTicks(call, 2);
        int character = findCharacter(key, modifiers);

        this.control.getOperations().add(new ControlPress(this.control.getSimulation(), new PromiseReply(promise), ticks, () -> {
            input.pressKey(key, modifiers);

            if (character != 0) {
                input.typeCharacter(character);
            }
        }, () -> {
            if (input.isKeyDown(key)) {
                input.releaseKey(key, modifiers);
            }
        }));
    }

    /**
     * Records a click: the position in pixels of the picture, the name of the button, the names of the modifiers and the ticks.
     */
    private void click(@NotNull ScriptCall call, @NotNull ScriptConsolePromise promise) throws ScriptException {
        InjectedInput input = this.control.getClient().getInjectedInput();
        float x = (float) call.getDouble(0);
        float y = (float) call.getDouble(1);
        PointerButton button = readButton(call, 2);
        int modifiers = readModifiers(call, 3);
        int ticks = readTicks(call, 4);

        this.control.getOperations().add(new ControlPress(this.control.getSimulation(), new PromiseReply(promise), ticks, () -> {
            input.movePointer(x, y);
            input.pressButton(button, modifiers);
        }, () -> {
            if (input.isButtonDown(button)) {
                input.releaseButton(button, modifiers);
            }
        }));
    }

    /**
     * Records a picture of a name, which goes to the connections as an event.
     */
    private void takePicture(@NotNull ScriptCall call, @NotNull ScriptConsolePromise promise) throws ScriptException {
        String name = call.getString(0);

        this.control.getOperations().add(new ControlPicture(this.control, new PromiseReply(promise), picture -> {
            this.control.getPageDomain().sendPicture(name, picture);

            return Map.of();
        }));
    }
}
