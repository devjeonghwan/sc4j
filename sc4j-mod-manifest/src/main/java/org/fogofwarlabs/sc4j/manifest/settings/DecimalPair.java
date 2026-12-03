package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds two decimal numbers, the value of a {@link DecimalPairSetting}: for example the x and the y of a position with a fraction or the
 * horizontal and the vertical scale of a view.
 */
public final class DecimalPair {
    private final double first;
    private final double second;

    /**
     * Creates a {@link DecimalPair} instance.
     *
     * @param first  the first number, such as an x
     * @param second the second number, such as a y
     */
    public DecimalPair(double first, double second) {
        this.first  = first;
        this.second = second;
    }

    /**
     * @return the first number, such as an x
     */
    public double getFirst() {
        return this.first;
    }

    /**
     * @return the second number, such as a y
     */
    public double getSecond() {
        return this.second;
    }


    /**
     * Compares this pair with another object.
     *
     * @param other the object
     * @return {@code true} if the other object is a pair of the same two numbers ({@link Double#compare}), {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof DecimalPair pair && Double.compare(pair.first, this.first) == 0 && Double.compare(pair.second, this.second) == 0;
    }

    /**
     * @return the hash code of the two numbers
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.first, this.second);
    }

    /**
     * @return the two numbers in parentheses, such as {@code (1.5, 2.25)}
     */
    @Override
    public @NotNull String toString() {
        return "(" + this.first + ", " + this.second + ")";
    }
}
