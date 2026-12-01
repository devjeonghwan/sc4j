package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/**
 * Declares one reference to a type of another kind per constant of an enum, such as an order per controller kind. A row of the column holds
 * one type index per key, at the key ordinal ({@code row * keyCount + ordinal}), {@link TypeRegistry#NO_INDEX} for none; a data file writes an
 * object from key names (the constant name in lower case with hyphens) to content ids.
 *
 * @param <K> the key enum
 * @param <R> the referenced identity type
 */
public final class KeyedReferenceProperty<K extends Enum<K>, R extends ContentType> extends TypeProperty<Map<K, R>> {
    private final @NotNull Class<K> keyType;
    private final @NotNull ContentKind<R> referencedKind;
    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates a {@link KeyedReferenceProperty} instance; the default is no type for every key.
     *
     * @param name           the field name in data files
     * @param keyType        the key enum
     * @param referencedKind the kind of the referenced types
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public KeyedReferenceProperty(@NotNull String name, @NotNull Class<K> keyType, @NotNull ContentKind<R> referencedKind) {
        super(name);

        this.keyType        = keyType;
        this.referencedKind = referencedKind;
        this.columnKey      = ColumnKey.ofInt(name, TypeRegistry.NO_INDEX, ColumnReset.KEEP);
    }

    /**
     * @return the kind of the referenced types
     */
    public @NotNull ContentKind<R> getReferencedKind() {
        return this.referencedKind;
    }

    /**
     * @return the empty map, no type for every key
     */
    @Override
    public @NotNull Map<K, R> getDefaultValue() {
        return Map.of();
    }

    /**
     * Returns the number of values one row of the column holds: the number of keys.
     *
     * @param content the content the column is created for
     * @return the number of constants of the key enum
     */
    @Override
    public int getWidth(@NotNull TypeResolver content) {
        return this.keyType.getEnumConstants().length;
    }


    /**
     * Returns the value a definition keeps: an unmodifiable copy of the map.
     *
     * @param value the value a definition builder receives
     * @return the copy
     */
    @Override
    public @NotNull Map<K, R> copyValue(@NotNull Map<K, R> value) {
        return Map.copyOf(value);
    }

    /**
     * Creates the column of the property for a table, every value at {@link TypeRegistry#NO_INDEX}.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} times the key count values
     */
    @Override
    public @NotNull IntColumn createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount * this.getWidth(content));
    }

    /**
     * Writes one row of the column: the index of the type of each key, {@link TypeRegistry#NO_INDEX} for a key without type.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the types by key
     * @param content the content the column was created for, which owns the indices
     * @throws IllegalArgumentException if a type is not registered in the content
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull Map<K, R> value, @NotNull TypeResolver content) {
        IntColumn indices = (IntColumn) column;
        TypeRegistry<R> types = content.getTypes(this.referencedKind);
        K[] keys = this.keyType.getEnumConstants();

        for (K key : keys) {
            indices.set(row * keys.length + key.ordinal(), types.requireIndex(value.get(key)));
        }
    }

    /**
     * Reads the value of the property from a data file: an object from key names to content ids.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids
     * @return the types by key
     * @throws IOException if the value is not such an object, names an unknown key or names a missing type
     */
    @Override
    public @NotNull Map<K, R> readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        JsonObjectReader object = JsonObjectReader.of(value, location);
        Map<K, R> types = new EnumMap<>(this.keyType);

        for (Object name : object.getNames()) {
            String key = String.valueOf(name);
            String keyLocation = object.getLocation(key);

            types.put(parseConstant(this.keyType, key, keyLocation), context.resolve(this.referencedKind, object.getText(key), keyLocation));
        }

        return Map.copyOf(types);
    }
}
