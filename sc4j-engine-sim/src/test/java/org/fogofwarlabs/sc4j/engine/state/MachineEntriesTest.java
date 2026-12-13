package org.fogofwarlabs.sc4j.engine.state;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotPartScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that machine entries mark ranges as single entries do, keep their marks across a length change and a snapshot and mix them into both
 * passes of the state hash.
 */
final class MachineEntriesTest {
    private static final int LENGTH = 130;
    private static final int SHORT_LENGTH = 70;
    private static final int FIRST_ENTRY = 3;
    private static final int LAST_ENTRY = 129;
    private static final int MIDDLE_ENTRY = 69;

    /**
     * Ranges as {@code fromIndex, toIndex} pairs: inside one word, across a word boundary, ending on a word boundary, whole words, the last
     * partial word, every entry and empty ranges.
     */
    private static final int @NotNull [] @NotNull [] RANGES = {
            {5, 9}, {60, 70}, {0, 64}, {64, 128}, {1, 127}, {100, LENGTH}, {0, LENGTH}, {7, 7}, {LENGTH, LENGTH}
    };

    private static long hash(@NotNull MachineEntries entries, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        entries.contributeStateHash(hash, scope);

        return hash.getValue();
    }

    private static void markEach(@NotNull MachineEntries entries, int fromIndex, int toIndex) {
        for (int index = fromIndex; index < toIndex; index++) {
            entries.mark(index);
        }
    }

    private static void assertSameMarks(@NotNull MachineEntries expected, @NotNull MachineEntries actual) {
        Assertions.assertEquals(expected.getLength(), actual.getLength());
        Assertions.assertEquals(expected.getCount(), actual.getCount());
        Assertions.assertEquals(expected.getChangeCount(), actual.getChangeCount());

        for (int index = 0; index < expected.getLength(); index++) {
            Assertions.assertEquals(expected.isMarked(index), actual.isMarked(index), "entry " + index);
        }

        Assertions.assertEquals(hash(expected, StateScope.SHARED), hash(actual, StateScope.SHARED));
    }

    @Test
    void mark_and_unmark_count_each_entry_once() {
        MachineEntries entries = new MachineEntries(LENGTH);
        long changes = entries.getChangeCount();

        entries.mark(FIRST_ENTRY);
        entries.mark(FIRST_ENTRY);
        entries.mark(LAST_ENTRY);

        Assertions.assertEquals(2, entries.getCount());
        Assertions.assertTrue(entries.isMarked(LAST_ENTRY));
        Assertions.assertFalse(entries.isMarked(MIDDLE_ENTRY));
        Assertions.assertEquals(changes + 2, entries.getChangeCount(), "a repeated mark changes nothing");

        entries.unmark(FIRST_ENTRY);
        entries.unmark(FIRST_ENTRY);

        Assertions.assertEquals(1, entries.getCount());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> entries.mark(LENGTH));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new MachineEntries(-1));
    }

    @Test
    void mark_range_should_match_marking_each_entry_of_the_range() {
        for (int[] range : RANGES) {
            MachineEntries expected = new MachineEntries(LENGTH);
            MachineEntries actual = new MachineEntries(LENGTH);

            expected.mark(FIRST_ENTRY);
            expected.mark(MIDDLE_ENTRY);
            actual.mark(FIRST_ENTRY);
            actual.mark(MIDDLE_ENTRY);
            markEach(expected, range[0], range[1]);
            actual.markRange(range[0], range[1]);

            assertSameMarks(expected, actual);
        }
    }

    @Test
    void mark_range_should_change_nothing_when_every_entry_of_the_range_is_marked() {
        MachineEntries entries = new MachineEntries(LENGTH);

        entries.markRange(0, LENGTH);

        long changes = entries.getChangeCount();

        entries.markRange(FIRST_ENTRY, LAST_ENTRY);
        entries.markRange(MIDDLE_ENTRY, MIDDLE_ENTRY);

        Assertions.assertEquals(LENGTH, entries.getCount());
        Assertions.assertEquals(changes, entries.getChangeCount());
    }

    @Test
    void mark_range_should_reject_ranges_outside_the_entries() {
        MachineEntries entries = new MachineEntries(LENGTH);

        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> entries.markRange(-1, FIRST_ENTRY));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> entries.markRange(FIRST_ENTRY, LENGTH + 1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> entries.markRange(MIDDLE_ENTRY, FIRST_ENTRY));
        Assertions.assertTrue(entries.isEmpty(), "a refused range marks nothing");
        Assertions.assertEquals(0L, entries.getChangeCount());
    }

    @Test
    void mark_range_should_keep_matching_after_a_length_change_and_a_snapshot() throws IOException {
        MachineEntries expected = new MachineEntries(LENGTH);
        MachineEntries actual = new MachineEntries(LENGTH);

        markEach(expected, FIRST_ENTRY, LENGTH);
        actual.markRange(FIRST_ENTRY, LENGTH);
        expected.setLength(SHORT_LENGTH);
        actual.setLength(SHORT_LENGTH);
        expected.setLength(LENGTH);
        actual.setLength(LENGTH);
        markEach(expected, MIDDLE_ENTRY, LAST_ENTRY);
        actual.markRange(MIDDLE_ENTRY, LAST_ENTRY);

        assertSameMarks(expected, actual);

        MachineEntries expectedRestored = new MachineEntries(SHORT_LENGTH);
        MachineEntries actualRestored = new MachineEntries(SHORT_LENGTH);

        SnapshotPartScenario.copy(expected, expectedRestored);
        SnapshotPartScenario.copy(actual, actualRestored);

        assertSameMarks(expectedRestored, actualRestored);
    }

    @Test
    void set_length_should_drop_the_marks_past_a_shorter_length() {
        MachineEntries entries = new MachineEntries(LENGTH);

        entries.mark(FIRST_ENTRY);
        entries.mark(MIDDLE_ENTRY);
        entries.mark(LAST_ENTRY);
        entries.setLength(SHORT_LENGTH);

        Assertions.assertEquals(2, entries.getCount());

        entries.setLength(LENGTH);

        Assertions.assertEquals(2, entries.getCount());
        Assertions.assertTrue(entries.isMarked(MIDDLE_ENTRY));
        Assertions.assertFalse(entries.isMarked(LAST_ENTRY), "a longer length adds unmarked entries");
    }

    @Test
    void contribute_state_hash_should_mix_the_marks_in_both_passes() {
        MachineEntries entries = new MachineEntries(LENGTH);
        MachineEntries other = new MachineEntries(LENGTH);

        Assertions.assertEquals(hash(entries, StateScope.SHARED), hash(other, StateScope.SHARED));

        entries.mark(FIRST_ENTRY);
        other.mark(MIDDLE_ENTRY);

        Assertions.assertNotEquals(hash(entries, StateScope.SHARED), hash(other, StateScope.SHARED), "other marks give another shared hash");
        Assertions.assertEquals(hash(entries, StateScope.SHARED), hash(entries, StateScope.MACHINE));
    }

    @Test
    void read_snapshot_should_restore_the_length_and_the_marks() throws IOException {
        MachineEntries entries = new MachineEntries(LENGTH);
        MachineEntries restored = new MachineEntries(SHORT_LENGTH);

        entries.mark(FIRST_ENTRY);
        entries.mark(LAST_ENTRY);
        restored.mark(MIDDLE_ENTRY);

        SnapshotPartScenario.copy(entries, restored);

        Assertions.assertEquals(LENGTH, restored.getLength());
        Assertions.assertEquals(2, restored.getCount());
        Assertions.assertTrue(restored.isMarked(LAST_ENTRY));
        Assertions.assertFalse(restored.isMarked(MIDDLE_ENTRY));
        Assertions.assertEquals(hash(entries, StateScope.SHARED), hash(restored, StateScope.SHARED));
    }

    @Test
    void read_snapshot_should_reject_marks_that_do_not_fit_their_count() {
        MachineEntries entries = new MachineEntries(LENGTH);

        Assertions.assertThrows(IOException.class, () -> SnapshotPartScenario.read(entries, writer -> {
            writer.writeInt(LENGTH);
            writer.writeInt(1);
            writer.writeLongs(new long[]{3L, 0L, 0L});
        }));
        Assertions.assertTrue(entries.isEmpty(), "refused marks leave no mark");
    }
}
