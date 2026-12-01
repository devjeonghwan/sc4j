package org.fogofwarlabs.sc4j.engine.capacity;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.regex.Pattern;

/**
 * Names one capacity of a game: the size of a pool or of storage a system keeps, such as the slots of an entity kind or the queued orders of
 * the order system. An open key the owner declares once, as a constant; the game definition and the game setup give it a value
 * ({@link Capacities}). Keys compare by identity.
 */
public final class CapacityKey {
    /**
     * The pattern of a key name: letters, digits, {@code _}, {@code -} and {@code .}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    private static @NotNull String requireName(@NotNull String name) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid capacity name: {0}", name);
        }

        return name;
    }


    private final @NotNull String name;
    private final int maximum;

    /**
     * Creates a {@link CapacityKey} instance whose values may reach {@link Integer#MAX_VALUE}.
     *
     * @param name the name in diagnostics
     * @throws IllegalArgumentException if the name is not a valid capacity name
     */
    public CapacityKey(@NotNull String name) {
        this(name, Integer.MAX_VALUE);
    }

    /**
     * Creates a {@link CapacityKey} instance with a largest value.
     *
     * @param name    the name in diagnostics
     * @param maximum the largest value, at least {@code 0}
     * @throws IllegalArgumentException if the name is not a valid capacity name or the maximum is negative
     */
    public CapacityKey(@NotNull String name, int maximum) {
        if (maximum < 0) {
            throw Exceptions.newIllegalArgumentException("Negative capacity maximum of {0}: {1}", name, maximum);
        }

        this.name    = requireName(name);
        this.maximum = maximum;
    }

    /**
     * @return the name in diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the largest value
     */
    public int getMaximum() {
        return this.maximum;
    }


    /**
     * Checks a value of this capacity.
     *
     * @param value the value
     * @return the value
     * @throws IllegalArgumentException if the value is negative or above the maximum
     */
    public int checkValue(int value) {
        if (value < 0 || value > this.maximum) {
            throw Exceptions.newIllegalArgumentException("The capacity {0} must be 0..{1}: {2}", this.name, this.maximum, value);
        }

        return value;
    }

    /**
     * @return the key name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
