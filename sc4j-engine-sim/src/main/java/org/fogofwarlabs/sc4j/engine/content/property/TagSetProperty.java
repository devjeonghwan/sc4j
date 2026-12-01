package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Declares a set of tags out of an enum, such as the traits of a unit type. The column holds one mask per row, bit {@link #getMask} of each tag
 * in the set; a data file writes an array of tag names, each the constant name in lower case with hyphens ({@code "resource-depot"}).
 *
 * @param <G> the tag enum
 */
public final class TagSetProperty<G extends Enum<G>> extends TypeProperty<Set<G>> {
    /**
     * The largest number of tags of an enum, the bits of a mask.
     */
    public static final int MAXIMUM_TAG_COUNT = Integer.SIZE;

    private final @NotNull Class<G> tagType;
    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates a {@link TagSetProperty} instance; the default is the empty set.
     *
     * @param name    the field name in data files
     * @param tagType the tag enum
     * @throws IllegalArgumentException if the name is not a valid property name or the enum has more than {@value #MAXIMUM_TAG_COUNT} constants
     */
    public TagSetProperty(@NotNull String name, @NotNull Class<G> tagType) {
        super(name);

        if (tagType.getEnumConstants().length > MAXIMUM_TAG_COUNT) {
            throw Exceptions.newIllegalArgumentException("The tag enum {0} has more than {1} constants.", tagType.getSimpleName(), MAXIMUM_TAG_COUNT);
        }

        this.tagType   = tagType;
        this.columnKey = ColumnKey.ofInt(name, 0, ColumnReset.KEEP);
    }

    /**
     * Returns the bit of a tag in a mask of the column.
     *
     * @param tag the tag
     * @return the mask with only the bit of the tag set
     */
    public int getMask(@NotNull G tag) {
        return 1 << tag.ordinal();
    }

    /**
     * Returns the mask of a set of tags.
     *
     * @param tags the tags
     * @return the mask with the bit of each tag set
     */
    public int getMask(@NotNull Set<G> tags) {
        int mask = 0;

        for (G tag : tags) {
            mask |= this.getMask(tag);
        }

        return mask;
    }

    /**
     * @return the empty set
     */
    @Override
    public @NotNull Set<G> getDefaultValue() {
        return Set.of();
    }


    /**
     * Returns the value a definition keeps: an unmodifiable copy of the set.
     *
     * @param value the value a definition builder receives
     * @return the copy
     */
    @Override
    public @NotNull Set<G> copyValue(@NotNull Set<G> value) {
        return Set.copyOf(value);
    }

    /**
     * Creates the column of the property for a table, every mask {@code 0}.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} masks
     */
    @Override
    public @NotNull IntColumn createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount);
    }

    /**
     * Writes the mask of a set of tags into one row of the column.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the tags
     * @param content the content the column was created for
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull Set<G> value, @NotNull TypeResolver content) {
        ((IntColumn) column).set(row, this.getMask(value));
    }

    /**
     * Reads the value of the property from a data file: an array of tag names.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids the value names
     * @return the tags
     * @throws IOException if the value is not an array of tag names
     */
    @Override
    public @NotNull Set<G> readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        List<?> names = JsonObjectReader.toArray(value, location);
        Set<G> tags = EnumSet.noneOf(this.tagType);

        for (int index = 0; index < names.size(); index++) {
            String elementLocation = JsonObjectReader.getElementLocation(location, index);

            tags.add(parseConstant(this.tagType, JsonObjectReader.toText(names.get(index), elementLocation), elementLocation));
        }

        return Set.copyOf(tags);
    }
}
