package org.fogofwarlabs.sc4j.engine.state;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotPartScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that machine entries keep their marks across a length change and a snapshot and mix them into both passes of the state hash.
 */
final class MachineEntriesTest {
    private static final int LENGTH = 130;
    private static final int SHORT_LENGTH = 70;
    private static final int FIRST_ENTRY = 3;
    private static final int LAST_ENTRY = 129;
    private static final int MIDDLE_ENTRY = 69;

    private static long hash(@NotNull MachineEntries entries, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        entries.contributeStateHash(hash, scope);

        return hash.getValue();
    }

    @Test
    void mark_and_unmark_should_count_each_entry_once() {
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
