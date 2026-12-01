package org.fogofwarlabs.sc4j.engine.capacity;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the values of the capacities of a game ({@link CapacityKey}), in the order they were first set. A capacity that is not set is
 * {@code 0}. Instances are immutable.
 */
public final class Capacities {
    /**
     * The capacities that set nothing: every capacity is {@code 0}.
     */
    public static final @NotNull Capacities EMPTY = new Builder().build();

    /**
     * Builds {@link Capacities} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull CapacityKey> keys;
        private final @NotNull List<@NotNull Integer> values;

        /**
         * Creates a {@link Builder} instance that sets nothing.
         */
        public Builder() {
            this.keys   = new ArrayList<>();
            this.values = new ArrayList<>();
        }

        /**
         * Creates a {@link Builder} instance with the values of other capacities.
         *
         * @param base the capacities to start from
         */
        public Builder(@NotNull Capacities base) {
            this();

            this.setAll(base);
        }

        /**
         * Sets the value of a capacity; a key set again keeps its position.
         *
         * @param key   the key
         * @param value the value, {@code 0} up to the key's maximum
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is out of the key's range
         */
        public @NotNull Builder set(@NotNull CapacityKey key, int value) {
            key.checkValue(value);

            int index = this.keys.indexOf(key);

            if (index < 0) {
                this.keys.add(key);
                this.values.add(value);
            } else {
                this.values.set(index, value);
            }

            return this;
        }

        /**
         * Sets every value of other capacities, in their order.
         *
         * @param capacities the capacities
         * @return this instance for chaining
         */
        public @NotNull Builder setAll(@NotNull Capacities capacities) {
            for (int index = 0; index < capacities.getCount(); index++) {
                this.set(capacities.getKey(index), capacities.getValue(index));
            }

            return this;
        }

        /**
         * Builds a {@link Capacities} instance.
         *
         * @return the built {@link Capacities} instance
         */
        public @NotNull Capacities build() {
            int[] builtValues = new int[this.values.size()];

            for (int index = 0; index < builtValues.length; index++) {
                builtValues[index] = this.values.get(index);
            }

            return new Capacities(this.keys.toArray(new CapacityKey[0]), builtValues);
        }
    }

    private final @NotNull CapacityKey @NotNull [] keys;
    private final int @NotNull [] values;

    private Capacities(@NotNull CapacityKey @NotNull [] keys, int @NotNull [] values) {
        this.keys   = keys;
        this.values = values;
    }

    /**
     * @return the number of set capacities
     */
    public int getCount() {
        return this.keys.length;
    }

    /**
     * Returns the key of one set capacity.
     *
     * @param index the position in the order the capacities were first set
     * @return the key
     */
    public @NotNull CapacityKey getKey(int index) {
        return this.keys[index];
    }

    /**
     * Returns the value of one set capacity.
     *
     * @param index the position in the order the capacities were first set
     * @return the value
     */
    public int getValue(int index) {
        return this.values[index];
    }

    /**
     * Returns the value of a capacity.
     *
     * @param key the key
     * @return the value, {@code 0} if it is not set
     */
    public int get(@NotNull CapacityKey key) {
        for (int index = 0; index < this.keys.length; index++) {
            if (this.keys[index] == key) {
                return this.values[index];
            }
        }

        return 0;
    }

    /**
     * Checks whether a capacity is set.
     *
     * @param key the key
     * @return {@code true} if the capacity is set, {@code false} otherwise
     */
    public boolean contains(@NotNull CapacityKey key) {
        for (CapacityKey set : this.keys) {
            if (set == key) {
                return true;
            }
        }

        return false;
    }


    /**
     * Returns these capacities with the values of other capacities replacing theirs.
     *
     * @param overrides the capacities whose values replace these
     * @return the combined capacities, or this instance if the overrides set nothing
     */
    public @NotNull Capacities with(@NotNull Capacities overrides) {
        return overrides.getCount() == 0 ? this : new Builder(this).setAll(overrides).build();
    }

    /**
     * @param other the object to compare with
     * @return {@code true} if the other object sets the same keys to the same values in the same order, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Capacities capacities && Arrays.equals(this.keys, capacities.keys) && Arrays.equals(this.values, capacities.values);
    }

    /**
     * @return a hash of the values
     */
    @Override
    public int hashCode() {
        return Arrays.hashCode(this.values);
    }

    /**
     * @return the keys and values, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        StringBuilder text = new StringBuilder("{");

        for (int index = 0; index < this.keys.length; index++) {
            text.append(index > 0 ? ", " : "").append(this.keys[index].getName()).append('=').append(this.values[index]);
        }

        return text.append('}').toString();
    }
}
