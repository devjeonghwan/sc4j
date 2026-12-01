package org.fogofwarlabs.sc4j.engine.content.value;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Gives a value per level, such as the cost or the research time of each level of an upgrade. Level {@code 1} is the first level; a curve is
 * immutable and allocates nothing when it is read. The engine has a linear curve ({@link #linear}: a first value and an increment per further
 * level) and a table ({@link #table}: one value per level, the last one for every higher level); a mod may extend this class for its own
 * curves.
 * <p>
 * A data file writes a number (the same value for every level), {@code {"first": 100, "increment": 50}} (linear) or an array of values (table).
 */
public abstract class LevelCurve {
    /**
     * The curve of {@code 0} at every level.
     */
    public static final @NotNull LevelCurve ZERO = new LinearCurve(0, 0);

    private static final @NotNull String FIRST_FIELD = "first";
    private static final @NotNull String INCREMENT_FIELD = "increment";
    /**
     * The number of fields of a linear curve in a data file.
     */
    private static final int LINEAR_FIELD_COUNT = 2;
    /**
     * The first level.
     */
    private static final int FIRST_LEVEL = 1;

    /**
     * The curve of a first value and the same increment for every further level: {@code first + (level - 1) * increment}.
     */
    private static final class LinearCurve extends LevelCurve {
        private final int first;
        private final int increment;

        private LinearCurve(int first, int increment) {
            this.first     = first;
            this.increment = increment;
        }

        @Override
        public int getValue(int level) {
            return this.first + (requireLevel(level) - FIRST_LEVEL) * this.increment;
        }
    }

    /**
     * The curve of one value per level; the last value counts for every higher level.
     */
    private static final class TableCurve extends LevelCurve {
        private final int @NotNull [] values;

        private TableCurve(int @NotNull [] values) {
            this.values = values;
        }

        @Override
        public int getValue(int level) {
            return this.values[Math.min(requireLevel(level), this.values.length) - FIRST_LEVEL];
        }
    }

    /**
     * Creates the curve of the same value at every level.
     *
     * @param value the value
     * @return the created curve
     */
    public static @NotNull LevelCurve constant(int value) {
        return new LinearCurve(value, 0);
    }

    /**
     * Creates a linear curve: the first value at level {@code 1}, and the increment added for every further level.
     *
     * @param first     the value of level {@code 1}
     * @param increment the value added per further level
     * @return the created curve
     */
    public static @NotNull LevelCurve linear(int first, int increment) {
        return new LinearCurve(first, increment);
    }

    /**
     * Creates a table curve: one value per level from level {@code 1}; the last value counts for every higher level.
     *
     * @param values the values, copied
     * @return the created curve
     * @throws IllegalArgumentException if no value is given
     */
    public static @NotNull LevelCurve table(int @NotNull ... values) {
        if (values.length == 0) {
            throw Exceptions.newIllegalArgumentException("A level table needs at least one value.");
        }

        return new TableCurve(values.clone());
    }

    /**
     * Reads a curve from a data file: a number, an object of {@code first} and {@code increment}, or an array of numbers.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves content ids, unused
     * @return the curve
     * @throws IOException if the value is none of these forms
     */
    public static @NotNull LevelCurve readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        if (value instanceof List<?> elements) {
            if (elements.isEmpty()) {
                throw Exceptions.newIOException("{0}: a level table needs at least one value.", location);
            }

            int[] values = new int[elements.size()];

            for (int index = 0; index < values.length; index++) {
                values[index] = JsonObjectReader.toInt(elements.get(index), JsonObjectReader.getElementLocation(location, index));
            }

            return new TableCurve(values);
        }

        if (value instanceof Number) {
            return constant(JsonObjectReader.toInt(value, location));
        }

        JsonObjectReader object = JsonObjectReader.of(value, location);

        if (object.getNames().size() != LINEAR_FIELD_COUNT) {
            throw Exceptions.newIOException("{0}: expected a level curve of first and increment, found {1}.", location, value);
        }

        return linear(object.getInt(FIRST_FIELD), object.getInt(INCREMENT_FIELD));
    }

    private static int requireLevel(int level) {
        if (level < FIRST_LEVEL) {
            throw Exceptions.newIllegalArgumentException("Invalid level: {0}", level);
        }

        return level;
    }

    /**
     * Creates a {@link LevelCurve} instance.
     */
    protected LevelCurve() {
        // A curve holds only the values of its subclass.
    }

    /**
     * Returns the value of a level.
     *
     * @param level the level, at least {@code 1}
     * @return the value
     * @throws IllegalArgumentException if the level is below {@code 1}
     */
    public abstract int getValue(int level);
}
