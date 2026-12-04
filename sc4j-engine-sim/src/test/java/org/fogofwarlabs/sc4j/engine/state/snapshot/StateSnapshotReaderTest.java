package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests that the reader of a state snapshot reads back the {@code short} arrays, the byte arrays whose length the snapshot decides and the
 * presence of optional parts that the writer wrote, and refuses lengths and presences that do not fit with an {@link IOException}.
 */
final class StateSnapshotReaderTest {
    private static final short @NotNull [] SHORTS = {0, -1, Short.MIN_VALUE, Short.MAX_VALUE, 0x1234};
    private static final byte @NotNull [] BYTES = {1, -1, Byte.MIN_VALUE, Byte.MAX_VALUE};

    private static final @NotNull String PART_NAME = "optional table";

    private static @NotNull StateSnapshotReader createReader(@NotNull StateSnapshotWriter writer) {
        return new StateSnapshotReader(new ContentRegistry(), List.of(), writer.getBuffer(), writer.getLength());
    }

    @Test
    void read_shorts_should_read_the_written_values() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeShorts(SHORTS);
        writer.writeShorts(new short[0]);

        StateSnapshotReader reader = createReader(writer);
        short[] values = new short[SHORTS.length];

        reader.readShorts(values);
        reader.readShorts(new short[0]);

        Assertions.assertArrayEquals(SHORTS, values);
        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void read_shorts_should_refuse_an_array_of_another_length() {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeShorts(SHORTS);

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertThrows(IOException.class, () -> reader.readShorts(new short[SHORTS.length + 1]));
    }

    @Test
    void read_byte_array_should_read_an_array_of_the_written_length() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeBytes(BYTES);
        writer.writeBytes(new byte[0]);

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertArrayEquals(BYTES, reader.readByteArray());
        Assertions.assertArrayEquals(new byte[0], reader.readByteArray());
        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void read_byte_array_should_refuse_a_length_that_the_unread_bytes_do_not_hold() {
        StateSnapshotWriter largeLength = new StateSnapshotWriter();
        StateSnapshotWriter negativeLength = new StateSnapshotWriter();
        StateSnapshotWriter cutValues = new StateSnapshotWriter();

        largeLength.writeInt(Integer.MAX_VALUE);
        negativeLength.writeInt(-1);
        cutValues.writeInt(BYTES.length);
        cutValues.writeBoolean(true);

        Assertions.assertThrows(IOException.class, () -> createReader(largeLength).readByteArray());
        Assertions.assertThrows(IOException.class, () -> createReader(negativeLength).readByteArray());
        Assertions.assertThrows(IOException.class, () -> createReader(cutValues).readByteArray());
    }

    @Test
    void read_presence_should_accept_a_part_that_the_game_and_the_snapshot_agree_on() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        Assertions.assertTrue(writer.writePresence(BYTES));
        Assertions.assertFalse(writer.writePresence(null));

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertTrue(reader.readPresence(SHORTS, PART_NAME));
        Assertions.assertFalse(reader.readPresence(null, PART_NAME));
        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void read_presence_should_refuse_a_part_that_only_the_game_or_only_the_snapshot_has() {
        StateSnapshotWriter writtenPart = new StateSnapshotWriter();
        StateSnapshotWriter missingPart = new StateSnapshotWriter();

        writtenPart.writePresence(BYTES);
        missingPart.writePresence(null);

        IOException snapshotOnly = Assertions.assertThrows(IOException.class, () -> createReader(writtenPart).readPresence(null, PART_NAME));
        IOException gameOnly = Assertions.assertThrows(IOException.class, () -> createReader(missingPart).readPresence(BYTES, PART_NAME));

        Assertions.assertTrue(snapshotOnly.getMessage().contains(PART_NAME), snapshotOnly.getMessage());
        Assertions.assertTrue(gameOnly.getMessage().contains(PART_NAME), gameOnly.getMessage());
    }
}
