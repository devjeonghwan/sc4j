package org.fogofwarlabs.sc4j.engine.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

/**
 * Holds which entries of a part of the simulation state hold machine state: values a machine may hold differently from the other machines
 * without the simulation diverging, such as a value the game derived from the machine's own input. The owner of the entries numbers them from
 * {@code 0}, such as the values of a content column ({@link org.fogofwarlabs.sc4j.engine.content.table.PropertyTable#getMachineEntries}) or
 * the records of a system, and marks and unmarks them as the simulation runs.
 * <p>
 * In the shared pass of the state hash ({@link StateScope#SHARED}) the owner mixes {@link #PLACEHOLDER} in place of the value of a marked
 * entry, so that the layout of the hash stays the same; in the full pass ({@link StateScope#MACHINE}) it mixes the value. Both passes mix the
 * marks ({@link #contributeStateHash}), so a machine that marks other entries gives another shared state hash. The snapshot of the owner holds
 * the marks ({@link #writeSnapshot}), and a restore brings them back with the values.
 * <p>
 * Only the simulation marks and unmarks entries. The instance is not thread-safe.
 */
public final class MachineEntries implements StateHashContributor, SnapshotContributor {
    /**
     * The value the shared pass of the state hash mixes in place of the value of a marked entry.
     */
    public static final int PLACEHOLDER = 0x4D414348;

    /**
     * The shift from an entry index to the index of the word that holds its mark.
     */
    private static final int WORD_SHIFT = 6;

    /**
     * Returns the number of words that hold the marks of a number of entries.
     */
    private static int getWordCount(int length) {
        return (length + Long.SIZE - 1) >>> WORD_SHIFT;
    }

    private int length;
    private long @NotNull [] words;

    private int count;
    private long changeCount;

    /**
     * Creates a {@link MachineEntries} instance without marks.
     *
     * @param length the number of entries, {@code 0} or more
     * @throws IllegalArgumentException if the length is negative
     */
    public MachineEntries(int length) {
        if (length < 0) {
            throw Exceptions.newIllegalArgumentException("The number of machine entries must not be negative: {0}", length);
        }

        this.length = length;
        this.words  = new long[getWordCount(length)];

        this.count       = 0;
        this.changeCount = 0L;
    }

    /**
     * @return the number of entries
     */
    public int getLength() {
        return this.length;
    }

    /**
     * Sets the number of entries. The entries below both lengths keep their marks; the marks of the entries past a shorter length are dropped,
     * and the entries past a longer length are not marked.
     *
     * @param length the number of entries, {@code 0} or more
     * @throws IllegalArgumentException if the length is negative
     */
    public void setLength(int length) {
        if (length < 0) {
            throw Exceptions.newIllegalArgumentException("The number of machine entries must not be negative: {0}", length);
        }

        if (length == this.length) {
            return;
        }

        int wordCount = getWordCount(length);

        if (wordCount != this.words.length) {
            this.words = Arrays.copyOf(this.words, wordCount);
        }

        if (length < this.length && (length & Long.SIZE - 1) != 0) {
            this.words[wordCount - 1] &= -1L >>> -length;
        }

        this.length = length;
        this.count  = this.countMarks();
        this.changeCount++;
    }

    /**
     * @return the number of marked entries
     */
    public int getCount() {
        return this.count;
    }

    /**
     * @return {@code true} if no entry is marked, {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.count == 0;
    }

    /**
     * Returns a count that grows with every change of the marks or of the number of entries, a snapshot read included, such as to tell when a
     * kept hash of the owner is out of date. It only grows.
     *
     * @return the change count
     */
    public long getChangeCount() {
        return this.changeCount;
    }

    /**
     * Checks whether an entry holds machine state.
     *
     * @param index the index of the entry
     * @return {@code true} if the entry is marked, {@code false} otherwise
     * @throws IndexOutOfBoundsException if the index is outside the entries
     */
    public boolean isMarked(int index) {
        Objects.checkIndex(index, this.length);

        return (this.words[index >>> WORD_SHIFT] & 1L << index) != 0;
    }


    /**
     * Marks an entry as machine state; a marked entry stays marked.
     *
     * @param index the index of the entry
     * @throws IndexOutOfBoundsException if the index is outside the entries
     */
    public void mark(int index) {
        Objects.checkIndex(index, this.length);

        long bit = 1L << index;
        int word = index >>> WORD_SHIFT;

        if ((this.words[word] & bit) != 0) {
            return;
        }

        this.words[word] |= bit;
        this.count++;
        this.changeCount++;
    }

    /**
     * Marks a range of entries as machine state, with the same marks, count and change count as {@link #mark} on each entry of the range; a
     * marked entry stays marked.
     *
     * @param fromIndex the index of the first entry of the range
     * @param toIndex   the index after the last entry of the range
     * @throws IndexOutOfBoundsException if the range is outside the entries or {@code fromIndex} is greater than {@code toIndex}
     */
    public void markRange(int fromIndex, int toIndex) {
        Objects.checkFromToIndex(fromIndex, toIndex, this.length);

        if (fromIndex == toIndex) {
            return;
        }

        int firstWord = fromIndex >>> WORD_SHIFT;
        int lastWord = toIndex - 1 >>> WORD_SHIFT;
        long firstBits = -1L << fromIndex;
        long lastBits = -1L >>> -toIndex;
        int marked;

        if (firstWord == lastWord) {
            marked = this.markWord(firstWord, firstBits & lastBits);
        } else {
            marked = this.markWord(firstWord, firstBits) + this.markWord(lastWord, lastBits);

            for (int word = firstWord + 1; word < lastWord; word++) {
                marked += this.markWord(word, -1L);
            }
        }

        if (marked == 0) {
            return;
        }

        this.count += marked;
        this.changeCount += marked;
    }

    /**
     * Unmarks an entry, so that it is shared state again; an unmarked entry stays unmarked.
     *
     * @param index the index of the entry
     * @throws IndexOutOfBoundsException if the index is outside the entries
     */
    public void unmark(int index) {
        Objects.checkIndex(index, this.length);

        long bit = 1L << index;
        int word = index >>> WORD_SHIFT;

        if ((this.words[word] & bit) == 0) {
            return;
        }

        this.words[word] &= ~bit;
        this.count--;
        this.changeCount++;
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the marks, the same in both passes: their count, then, if any entry is marked, every word of the marks in index order.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mix(this.count);

        if (this.count == 0) {
            return;
        }

        for (long word : this.words) {
            hash.mixLong(word);
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the number of entries, the number of marks, then, if any entry is marked, every word of the marks.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.length);
        writer.writeInt(this.count);

        if (this.count != 0) {
            writer.writeLongs(this.words);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Takes the number of entries of the snapshot ({@link #setLength}), then its marks.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds a negative number of entries or marks that do not fit their count or the entries
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int length = reader.readInt();

        if (length < 0) {
            throw Exceptions.newIOException("The state snapshot holds {0} machine entries.", length);
        }

        this.setLength(length);

        int count = reader.readInt();

        if (count == 0) {
            Arrays.fill(this.words, 0L);
        } else {
            reader.readLongs(this.words);
        }

        int marked = this.countMarks();
        boolean fitting = (length & Long.SIZE - 1) == 0 || (this.words[this.words.length - 1] & -1L << length) == 0;

        this.count = marked;
        this.changeCount++;

        if (marked != count || !fitting) {
            Arrays.fill(this.words, 0L);

            this.count = 0;

            throw Exceptions.newIOException("The state snapshot holds {0} marks of {1} machine entries that do not fit them.", count, length);
        }
    }

    /**
     * Marks the entries of the set bits of a word of the marks and returns how many of them were not marked.
     */
    private int markWord(int word, long bits) {
        long added = bits & ~this.words[word];

        this.words[word] |= added;

        return Long.bitCount(added);
    }

    /**
     * Counts the set bits of the marks.
     */
    private int countMarks() {
        int marked = 0;

        for (long word : this.words) {
            marked += Long.bitCount(word);
        }

        return marked;
    }
}
