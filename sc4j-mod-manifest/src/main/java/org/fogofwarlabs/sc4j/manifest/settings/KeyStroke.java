package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Holds one key with the modifiers it needs, the value of a binding in {@link KeyBindings}: the name of the key, the name of a constant of the
 * engine's key enumeration such as {@code A}, {@code F10} or {@code DIGIT_1}, and a modifier mask whose bits follow the engine's key modifiers
 * ({@link #SHIFT}, {@link #CONTROL}, {@link #ALT}, {@link #SUPER}), so a client binds it as it is. Its text form names the modifiers in that
 * order, then the key, joined by {@code +}: {@code control+alt+DELETE}.
 */
public final class KeyStroke {
    /**
     * The mask bit of either Shift key.
     */
    public static final int SHIFT = 1;
    /**
     * The mask bit of either Control key.
     */
    public static final int CONTROL = 1 << 1;
    /**
     * The mask bit of either Alt key.
     */
    public static final int ALT = 1 << 2;
    /**
     * The mask bit of either Super (Windows, Command) key.
     */
    public static final int SUPER = 1 << 3;

    private static final int ALL_MODIFIERS = SHIFT | CONTROL | ALT | SUPER;
    private static final @NotNull List<@NotNull String> MODIFIER_NAMES = List.of("shift", "control", "alt", "super");
    private static final @NotNull Pattern KEY_NAME_PATTERN = Pattern.compile("[A-Z][A-Z0-9_]*");
    private static final @NotNull String SEPARATOR = "+";
    private static final @NotNull String SEPARATOR_PATTERN = Pattern.quote(SEPARATOR);

    /**
     * Creates a {@link KeyStroke} instance.
     *
     * @param keyName   the name of the key, upper-case letters, digits and {@code _}, starting with a letter
     * @param modifiers the modifier mask of {@link #SHIFT}, {@link #CONTROL}, {@link #ALT} and {@link #SUPER} bits
     * @return the created {@link KeyStroke} instance
     * @throws IllegalArgumentException if the key name is not a key name, or the mask holds another bit
     */
    public static @NotNull KeyStroke of(@NotNull String keyName, int modifiers) {
        if (!KEY_NAME_PATTERN.matcher(keyName).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid key name: {0}", keyName);
        }

        if ((modifiers & ~ALL_MODIFIERS) != 0) {
            throw Exceptions.newIllegalArgumentException("Invalid modifier mask of the key {0}: {1}", keyName, modifiers);
        }

        return new KeyStroke(keyName, modifiers);
    }

    /**
     * Parses the text form of a key stroke: modifier names in any order and case, then the key name, joined by {@code +}.
     *
     * @param text the text, such as {@code control+alt+DELETE}
     * @return the key stroke, or {@code null} if the text is not a key stroke
     */
    public static @Nullable KeyStroke parse(@NotNull String text) {
        String[] parts = text.split(SEPARATOR_PATTERN, -1);
        String keyName = parts[parts.length - 1];
        int modifiers = 0;

        if (!KEY_NAME_PATTERN.matcher(keyName).matches()) {
            return null;
        }

        for (int index = 0; index < parts.length - 1; index++) {
            int modifier = MODIFIER_NAMES.indexOf(parts[index].toLowerCase(Locale.ROOT));

            if (modifier < 0 || (modifiers & 1 << modifier) != 0) {
                return null;
            }

            modifiers |= 1 << modifier;
        }

        return new KeyStroke(keyName, modifiers);
    }


    private final @NotNull String keyName;
    private final int modifiers;

    private KeyStroke(@NotNull String keyName, int modifiers) {
        this.keyName   = keyName;
        this.modifiers = modifiers;
    }

    /**
     * @return the name of the key, the name of a constant of the engine's key enumeration
     */
    public @NotNull String getKeyName() {
        return this.keyName;
    }

    /**
     * @return the modifier mask the key needs, of {@link #SHIFT}, {@link #CONTROL}, {@link #ALT} and {@link #SUPER} bits
     */
    public int getModifiers() {
        return this.modifiers;
    }


    /**
     * Compares this key stroke with another object.
     *
     * @param other the object
     * @return {@code true} if the other object is a key stroke of the same key and modifiers, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof KeyStroke stroke && stroke.keyName.equals(this.keyName) && stroke.modifiers == this.modifiers;
    }

    /**
     * @return the hash code of the key name and modifiers
     */
    @Override
    public int hashCode() {
        return this.keyName.hashCode() * 31 + this.modifiers;
    }

    /**
     * @return the text form: the modifier names in mask order, then the key name, joined by {@code +}
     */
    @Override
    public @NotNull String toString() {
        StringBuilder text = new StringBuilder();

        for (int modifier = 0; modifier < MODIFIER_NAMES.size(); modifier++) {
            if ((this.modifiers & 1 << modifier) != 0) {
                text.append(MODIFIER_NAMES.get(modifier)).append(SEPARATOR);
            }
        }

        return text.append(this.keyName).toString();
    }
}
