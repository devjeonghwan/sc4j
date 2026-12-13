package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Holds the constant arrays that a capture keeps by reference ({@link StateSnapshotWriter#writeConstantBytes}) in the order they were written.
 * <p>
 * The values of the capture hold an entry for each array: the array length and the index of the array in this table, {@link #ENTRY_SIZE} bytes
 * in all, at the offset the table records. The inline form of the values ({@link #toInlineArray}) holds the array length and the bytes instead,
 * as {@link StateSnapshotWriter#writeBytes} writes them.
 */
final class SnapshotConstants {
    /**
     * The size of the entry of an array in the values: the array length and the index.
     */
    static final int ENTRY_SIZE = 2 * Integer.BYTES;

    /**
     * The first capacity of the table.
     */
    private static final int INITIAL_CAPACITY = 4;

    private static final @NotNull VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);

    private byte @NotNull [] @NotNull [] arrays;
    private int @NotNull [] offsets;
    private int count;

    /**
     * Creates an empty {@link SnapshotConstants} instance.
     */
    SnapshotConstants() {
        this.arrays  = new byte[INITIAL_CAPACITY][];
        this.offsets = new int[INITIAL_CAPACITY];
        this.count   = 0;
    }

    /**
     * @return the number of arrays
     */
    int getCount() {
        return this.count;
    }

    /**
     * @param index the index of the array, below {@link #getCount()}
     * @return the array, not copied
     */
    byte @NotNull [] get(int index) {
        return this.arrays[index];
    }

    /**
     * @param index the index of the array, below {@link #getCount()}
     * @return the offset of the array's entry in the values
     */
    int getOffset(int index) {
        return this.offsets[index];
    }


    /**
     * Adds an array whose entry is at an offset after the entries of the arrays added before.
     *
     * @param array  the array, kept by reference
     * @param offset the offset of its entry in the values
     * @return the index of the array
     */
    int add(byte @NotNull [] array, int offset) {
        int index = this.count;

        if (index == this.arrays.length) {
            this.arrays  = Arrays.copyOf(this.arrays, index * 2);
            this.offsets = Arrays.copyOf(this.offsets, index * 2);
        }

        this.arrays[index]  = array;
        this.offsets[index] = offset;
        this.count++;

        return index;
    }

    /**
     * Adds the arrays of another table whose entries lie in a range of its values that was copied into the values of this table, and writes
     * their new indices into the copied entries.
     *
     * @param source       the table of the copied values
     * @param sourceOffset the offset of the copied range in the source values
     * @param length       the length of the copied range
     * @param targetOffset the offset of the copy in the values of this table
     * @param targetValues the values of this table
     */
    void addCopied(@NotNull SnapshotConstants source, int sourceOffset, int length, int targetOffset, byte @NotNull [] targetValues) {
        for (int index = 0; index < source.count; index++) {
            int offset = source.offsets[index];

            if (offset >= sourceOffset && offset < sourceOffset + length) {
                int entry = targetOffset + offset - sourceOffset;

                INTS.set(targetValues, entry + Integer.BYTES, this.add(source.arrays[index], entry));
            }
        }
    }

    /**
     * Removes every array.
     */
    void clear() {
        Arrays.fill(this.arrays, 0, this.count, null);

        this.count = 0;
    }

    /**
     * Creates the inline form of a range of the values: each entry in the range is replaced by the array length and the array bytes.
     *
     * @param values the values
     * @param from   the offset of the first byte of the range
     * @param to     the offset past the last byte of the range
     * @return the created array
     */
    byte @NotNull [] toInlineArray(byte @NotNull [] values, int from, int to) {
        int length = to - from;

        for (int index = 0; index < this.count; index++) {
            if (this.offsets[index] >= from && this.offsets[index] < to) {
                length += this.arrays[index].length - Integer.BYTES;
            }
        }

        byte[] inline = new byte[length];
        int position = from;
        int written = 0;

        for (int index = 0; index < this.count; index++) {
            int offset = this.offsets[index];

            if (offset < from || offset >= to) {
                continue;
            }

            byte[] array = this.arrays[index];
            int head = offset + Integer.BYTES - position;

            // The values up to the entry and the array length, then the array bytes in place of the index.
            System.arraycopy(values, position, inline, written, head);
            System.arraycopy(array, 0, inline, written + head, array.length);

            written += head + array.length;
            position = offset + ENTRY_SIZE;
        }

        System.arraycopy(values, position, inline, written, to - position);

        return inline;
    }
}
