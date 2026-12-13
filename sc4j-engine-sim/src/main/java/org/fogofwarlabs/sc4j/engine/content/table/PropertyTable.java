package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.column.ValueColumn;
import org.fogofwarlabs.sc4j.engine.content.property.*;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.state.MachineEntries;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Holds the per-game values of a list of properties of one content kind: one column per stored property, in registration order, each with
 * a fixed number of rows. The type table has one row per type; the player table one row per player and type.
 * <p>
 * Only the simulation writes the values. A write never changes the rows or the columns, and the engine does not validate the values.
 * <p>
 * The state hash mixes one {@code 64}-bit digest of the table: every column in registration order, each value in index order. The digest is
 * recomputed only after a write ({@link Column#getWriteCount()}). A table without rows or columns mixes nothing. The state snapshot holds the
 * row count, the column count and every column whole, in the order of the hash.
 * <p>
 * A column has the scope of its property ({@link TypeProperty#getScope()}): the shared state hash mixes the digest of the
 * {@link StateScope#SHARED} columns only, the full state hash that of every column. The snapshot holds every column, and a restore brings a
 * {@link StateScope#MACHINE} column back as any other.
 * <p>
 * The shared column of a property that declares machine entries ({@link TypeProperty#hasMachineEntries()}) has its {@link MachineEntries}: the
 * shared state hash mixes {@link MachineEntries#PLACEHOLDER} for the value of a marked entry, the full state hash the value; both mix the marks
 * of a column with marks after its values. The snapshot holds the marks after the columns. A column without marks is hashed as any other.
 * <p>
 * The typed accessors of the subclasses take the type (and the player). The column accessors ({@code getColumn}) give the column of a
 * property to read by index: the row of a type is its index ({@link #indexOf}); a property of width {@code n} ({@link TypeProperty#getWidth})
 * holds {@code n} values per row, row-major.
 *
 * @param <T> the identity type
 */
public abstract sealed class PropertyTable<T extends ContentType> implements StateHashContributor, SnapshotContributor permits TypeTable, PlayerTable {
    /**
     * The column index of a constant property, which has no column.
     */
    private static final int NO_COLUMN = -1;
    /**
     * The kept write count of a column whose hash is not kept.
     */
    private static final long NO_WRITE_COUNT = -1L;

    /**
     * Creates the machine entries of each column whose property declares them.
     *
     * @return {@code true} if a column has machine entries, {@code false} otherwise
     */
    private static boolean createMachineEntries(@NotNull TypeProperty<?> @NotNull [] properties,
                                                @NotNull Column @NotNull [] columns,
                                                @Nullable MachineEntries @NotNull [] entries) {
        boolean created = false;

        for (int column = 0; column < columns.length; column++) {
            if (properties[column].hasMachineEntries()) {
                entries[column] = new MachineEntries(columns[column].getLength());
                created         = true;
            }
        }

        return created;
    }


    private final @NotNull ContentDefinition content;
    private final @NotNull ContentKind<T> kind;
    private final @NotNull TypeRegistry<T> types;

    private final int rowCount;
    private final @NotNull TypeProperty<?> @NotNull [] properties;
    private final @NotNull Column @NotNull [] columns;
    private final int @NotNull [] columnIndices;
    private final boolean @NotNull [] sharedColumns;

    private final boolean machineColumns;

    private final @Nullable MachineEntries @NotNull [] machineEntries;
    private final boolean machineEntryColumns;

    private final @NotNull TableDigest digest;
    private final @NotNull TableDigest sharedDigest;

    private final @NotNull StateHash columnHash;
    private final long @NotNull [] columnHashes;
    private final long @NotNull [] columnHashWriteCounts;

    /**
     * Creates a {@link PropertyTable} instance with one column per stored property, every value at the property default.
     *
     * @param content    the content definition, whose registries resolve the type references
     * @param kind       the kind of the table
     * @param properties the properties in registration order; a constant property gets no column
     * @param rowCount   the number of rows
     */
    PropertyTable(@NotNull ContentDefinition content, @NotNull ContentKind<T> kind, @NotNull List<@NotNull TypeProperty<?>> properties, int rowCount) {
        List<TypeProperty<?>> stored = new ArrayList<>(properties.size());
        List<Column> columns = new ArrayList<>(properties.size());
        int[] columnIndices = new int[properties.size()];
        boolean[] sharedColumns = new boolean[properties.size()];
        boolean machineColumns = false;

        for (int index = 0; index < properties.size(); index++) {
            TypeProperty<?> property = properties.get(index);
            Column column = property.createColumn(rowCount, content);

            columnIndices[index] = NO_COLUMN;

            if (column != null) {
                columnIndices[index] = columns.size();
                sharedColumns[columns.size()] = property.getScope() == StateScope.SHARED;
                machineColumns |= !sharedColumns[columns.size()];

                stored.add(property);
                columns.add(column);
            }
        }

        this.content = content;
        this.kind    = kind;
        this.types   = content.getTypes(kind);

        this.rowCount      = rowCount;
        this.properties    = stored.toArray(new TypeProperty<?>[0]);
        this.columns       = columns.toArray(new Column[0]);
        this.columnIndices = columnIndices;
        this.sharedColumns = Arrays.copyOf(sharedColumns, this.columns.length);

        this.machineColumns = machineColumns;

        this.machineEntries      = new MachineEntries[this.columns.length];
        this.machineEntryColumns = createMachineEntries(this.properties, this.columns, this.machineEntries);

        this.digest       = new TableDigest();
        this.sharedDigest = new TableDigest();

        this.columnHash            = new StateHash();
        this.columnHashes          = new long[this.columns.length];
        this.columnHashWriteCounts = new long[this.columns.length];

        Arrays.fill(this.columnHashWriteCounts, NO_WRITE_COUNT);
    }

    /**
     * @return the kind of the table
     */
    public final @NotNull ContentKind<T> getKind() {
        return this.kind;
    }

    /**
     * @return the number of types of the kind
     */
    public final int getTypeCount() {
        return this.types.getCount();
    }

    /**
     * @return the number of columns, one per stored property
     */
    public final int getColumnCount() {
        return this.columns.length;
    }

    /**
     * Returns the stored property of a column.
     *
     * @param column the column index, the position of the property among the stored properties in registration order
     * @return the property
     * @throws IndexOutOfBoundsException if the column index is outside the columns
     */
    public final @NotNull TypeProperty<?> getColumnProperty(int column) {
        return this.properties[column];
    }

    /**
     * Returns the scope of a column, the scope of its property.
     *
     * @param column the column index ({@link #getColumnProperty})
     * @return the scope, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     * @throws IndexOutOfBoundsException if the column index is outside the columns
     */
    public final @NotNull StateScope getColumnScope(int column) {
        return this.properties[column].getScope();
    }

    /**
     * Checks whether a column of this table is {@link StateScope#MACHINE}, which the shared state hash leaves out.
     *
     * @return {@code true} if the table has a machine column, {@code false} otherwise
     */
    public final boolean hasMachineColumns() {
        return this.machineColumns;
    }

    /**
     * Checks whether this part may hold machine entries ({@link MachineEntries}), with which its shared pass differs from its full pass: whether
     * a column of this table has machine entries ({@link TypeProperty#hasMachineEntries()}).
     *
     * @return {@code true} if the table has a column with machine entries, {@code false} otherwise
     */
    @Override
    public final boolean hasMachineEntries() {
        return this.machineEntryColumns;
    }

    /**
     * Returns the machine entries of the column of a property that declares them ({@link TypeProperty#hasMachineEntries()}); their indices are
     * those of the column's values.
     *
     * @param property the property
     * @return the machine entries of the property's column
     * @throws IllegalArgumentException if the property is not a stored property of the table or does not declare machine entries
     */
    public final @NotNull MachineEntries getMachineEntries(@NotNull TypeProperty<?> property) {
        MachineEntries entries = this.machineEntries[this.requireColumnIndex(property)];

        if (entries == null) {
            throw Exceptions.newIllegalArgumentException("The property {0} of the {1} table declares no machine entries.", property, this.kind);
        }

        return entries;
    }

    /**
     * Returns the index of a type of the kind in the content definition, the row of its values in a type table. Allocates nothing.
     *
     * @param type the type
     * @return the type index, or {@link TypeRegistry#NO_INDEX} if the type is not registered in the content
     */
    public final int indexOf(@NotNull T type) {
        return this.types.indexOf(type);
    }

    /**
     * Returns the column of an {@code int} property.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull IntProperty property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a {@code boolean} property.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull BooleanColumn getColumn(@NotNull BooleanProperty property) {
        return (BooleanColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a type reference property: the index of the referenced type, {@link TypeRegistry#NO_INDEX} for none.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull ReferenceProperty<?> property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a cost property: one amount per resource kind and row, at {@code row * kindCount + kindIndex}.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull CostProperty property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a type set property: {@link TypeSetProperty#getWidth} words per row ({@link TypeSetProperty#contains}).
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull TypeSetProperty<?> property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of an amounts property: one amount per type of the amount kind and row, at {@code row * typeCount + typeIndex}.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull AmountsProperty<?> property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a footprint property: {@link FootprintProperty#VALUE_COUNT} values per row.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull FootprintProperty property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a collision shape property: {@link CollisionShapeProperty#VALUE_COUNT} values per row.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull CollisionShapeProperty property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a per-game value property: one immutable value object per row.
     *
     * @param <V>      the value type
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    @SuppressWarnings("unchecked")
    public final <V> @NotNull ValueColumn<V> getColumn(@NotNull ValueProperty<V> property) {
        // A value property creates a column of its own value type.
        return (ValueColumn<V>) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a stored property of any family, such as a mod's own.
     *
     * @param property the property
     * @return the column the property created
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull Column getColumn(@NotNull TypeProperty<?> property) {
        return this.columns[this.requireColumnIndex(property)];
    }

    /**
     * Checks whether a property is a stored property of the table.
     *
     * @param property the property
     * @return {@code true} if the table has a column of the property, {@code false} otherwise
     */
    public final boolean hasColumn(@NotNull TypeProperty<?> property) {
        int propertyIndex = property.getIndex();

        if (propertyIndex < 0 || propertyIndex >= this.columnIndices.length) {
            return false;
        }

        int columnIndex = this.columnIndices[propertyIndex];

        return columnIndex != NO_COLUMN && this.properties[columnIndex] == property;
    }


    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the digest of this table, recomputed if a hashed column was written or its marks changed since the last digest: in the shared pass
     * the digest of the shared columns as {@link #contributeColumnStateHash} mixes them, in the full pass that of every column with the marks of
     * each column that has marks after its values. Allocates nothing.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public final void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        if (this.rowCount == 0 || this.columns.length == 0) {
            return;
        }

        boolean sharedOnly = scope == StateScope.SHARED && (this.machineColumns || this.hasMarkedEntries());
        TableDigest current = sharedOnly ? this.sharedDigest : this.digest;
        long writeCount = this.getWriteCount(sharedOnly);

        if (current.needsUpdate(writeCount)) {
            StateHash values = current.start();

            for (int columnIndex = 0; columnIndex < this.columns.length; columnIndex++) {
                if (sharedOnly && !this.sharedColumns[columnIndex]) {
                    continue;
                }

                MachineEntries entries = this.machineEntries[columnIndex];
                boolean marked = entries != null && !entries.isEmpty();

                values.startPart();

                if (sharedOnly) {
                    this.contributeColumnStateHash(values, columnIndex);
                } else {
                    this.contributeValues(values, columnIndex, 0, this.columns[columnIndex].getLength());

                    if (marked) {
                        entries.contributeStateHash(values, scope);
                    }
                }

                // The kept hash of a column is that of the shared state hash, which a column with marks has in the shared digest only.
                if (sharedOnly || !marked) {
                    this.columnHashes[columnIndex]          = values.getPartValue();
                    this.columnHashWriteCounts[columnIndex] = this.getColumnVersion(columnIndex);
                }
            }

            current.finish(writeCount);
        }

        hash.mixLong(current.getValue());
    }

    /**
     * Mixes one column into the hash as the shared state hash holds it: every value in index order, {@link MachineEntries#PLACEHOLDER} for a
     * marked machine entry, then the marks of a column with marks ({@link MachineEntries#contributeStateHash}). The digest stays unchanged.
     * Allocates nothing.
     *
     * @param hash   the hash being computed
     * @param column the column index ({@link #getColumnProperty})
     * @throws IndexOutOfBoundsException if the column index is outside the columns
     */
    public final void contributeColumnStateHash(@NotNull StateHash hash, int column) {
        MachineEntries entries = this.machineEntries[column];

        this.contributeSharedValues(hash, column, 0, this.columns[column].getLength());

        if (entries != null && !entries.isEmpty()) {
            entries.contributeStateHash(hash, StateScope.SHARED);
        }
    }

    /**
     * Mixes the values of consecutive rows of one column into the hash, in index order, as the shared state hash holds them:
     * {@link MachineEntries#PLACEHOLDER} for a marked machine entry, without the marks. The digest stays unchanged. Allocates nothing.
     *
     * @param hash     the hash being computed
     * @param column   the column index ({@link #getColumnProperty})
     * @param firstRow the first row
     * @param rowCount the number of rows
     * @throws IndexOutOfBoundsException if the column index is outside the columns or the rows are outside the table
     */
    final void contributeColumnStateHash(@NotNull StateHash hash, int column, int firstRow, int rowCount) {
        int width = this.properties[column].getWidth(this.content);

        Objects.checkFromIndexSize(firstRow, rowCount, this.rowCount);

        this.contributeSharedValues(hash, column, firstRow * width, (firstRow + rowCount) * width);
    }

    /**
     * Computes the hash of one column alone: every value in index order mixed into a new hash, as {@link #contributeColumnStateHash} mixes them.
     * The hash is kept until the column is written or its marks change; recomputing the digest of the table keeps the hash of each column it
     * mixes too. Allocates nothing.
     *
     * @param column the column index ({@link #getColumnProperty})
     * @return the hash of the column
     * @throws IndexOutOfBoundsException if the column index is outside the columns
     */
    public final long computeColumnStateHash(int column) {
        long version = this.getColumnVersion(column);

        if (this.columnHashWriteCounts[column] != version) {
            this.contributeColumnStateHash(this.columnHash.reset(), column);

            this.columnHashes[column]          = this.columnHash.getValue();
            this.columnHashWriteCounts[column] = version;
        }

        return this.columnHashes[column];
    }

    /**
     * Writes this part of the simulation state: the row count, the column count, every column whole, then the marks of each column with machine
     * entries.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public final void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.rowCount);
        writer.writeInt(this.columns.length);

        for (Column column : this.columns) {
            column.writeSnapshot(writer);
        }

        for (MachineEntries entries : this.machineEntries) {
            if (entries != null) {
                entries.writeSnapshot(writer);
            }
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values. The next state hash recomputes the digest.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds other rows, columns or machine entries
     */
    @Override
    public final void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.rowCount);
        reader.readLength(this.columns.length);

        for (Column column : this.columns) {
            column.readSnapshot(reader);
        }

        for (int column = 0; column < this.columns.length; column++) {
            MachineEntries entries = this.machineEntries[column];

            if (entries == null) {
                continue;
            }

            entries.readSnapshot(reader);

            if (entries.getLength() != this.columns[column].getLength()) {
                throw Exceptions.newIOException("The state snapshot holds {0} machine entries for a column of {1} values.", entries.getLength(),
                                                this.columns[column].getLength());
            }
        }
    }

    /**
     * @return the content definition the table was created from
     */
    final @NotNull ContentDefinition getContent() {
        return this.content;
    }

    /**
     * Returns the index of a type that must be registered in the content.
     *
     * @param type the type
     * @return the type index
     * @throws IllegalArgumentException if the type is not registered in the content
     */
    final int requireIndex(@NotNull T type) {
        return this.types.requireIndex(type);
    }

    /**
     * @return the stored properties in registration order, the properties of the columns
     */
    final @NotNull TypeProperty<?> @NotNull [] getStoredProperties() {
        return this.properties;
    }

    /**
     * Writes the initial value of one row of a stored property.
     *
     * @param <V>      the value type
     * @param property the property
     * @param row      the row
     * @param value    the value
     * @throws IllegalArgumentException if the value names a type that is not registered in the content
     */
    final <V> void initialize(@NotNull TypeProperty<V> property, int row, @Nullable V value) {
        property.writeValue(this.getColumn(property), row, value, this.content);
    }

    /**
     * Returns the column index of a stored property.
     *
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    private int requireColumnIndex(@NotNull TypeProperty<?> property) {
        int propertyIndex = property.getIndex();

        if (propertyIndex >= 0 && propertyIndex < this.columnIndices.length) {
            int columnIndex = this.columnIndices[propertyIndex];

            if (columnIndex != NO_COLUMN && this.properties[columnIndex] == property) {
                return columnIndex;
            }
        }

        throw Exceptions.newIllegalArgumentException("The property {0} has no column in the {1} table.", property, this.kind);
    }

    /**
     * Checks whether a column with machine entries has a marked entry.
     */
    private boolean hasMarkedEntries() {
        if (!this.machineEntryColumns) {
            return false;
        }

        for (MachineEntries entries : this.machineEntries) {
            if (entries != null && !entries.isEmpty()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Mixes the values of one column from a start index up to an end index into the hash.
     */
    private void contributeValues(@NotNull StateHash hash, int column, int start, int end) {
        Column values = this.columns[column];

        for (int index = start; index < end; index++) {
            values.contributeStateHash(hash, index);
        }
    }

    /**
     * Mixes the values of one column from a start index up to an end index into the hash as the shared state hash holds them:
     * {@link MachineEntries#PLACEHOLDER} for a marked machine entry.
     */
    private void contributeSharedValues(@NotNull StateHash hash, int column, int start, int end) {
        MachineEntries entries = this.machineEntries[column];

        if (entries == null || entries.isEmpty()) {
            this.contributeValues(hash, column, start, end);

            return;
        }

        Column values = this.columns[column];

        for (int index = start; index < end; index++) {
            if (entries.isMarked(index)) {
                hash.mix(MachineEntries.PLACEHOLDER);
            } else {
                values.contributeStateHash(hash, index);
            }
        }
    }

    /**
     * Returns a count that grows with every write of a column and every change of its marks.
     */
    private long getColumnVersion(int column) {
        MachineEntries entries = this.machineEntries[column];
        long version = this.columns[column].getWriteCount();

        return entries == null ? version : version + entries.getChangeCount();
    }

    /**
     * Sums the versions of the hashed columns ({@link #getColumnVersion}): the shared columns only, or every column.
     */
    private long getWriteCount(boolean sharedOnly) {
        long writeCount = 0L;

        for (int column = 0; column < this.columns.length; column++) {
            if (!sharedOnly || this.sharedColumns[column]) {
                writeCount += this.getColumnVersion(column);
            }
        }

        return writeCount;
    }
}
