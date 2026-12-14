package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Writes a snapshot part into state snapshot bytes and reads them back into another part, for the tests of parts outside the snapshot package.
 */
public final class SnapshotPartScenario {
    /**
     * Writes a part and reads the bytes back into another part, checking that the read takes every written byte.
     *
     * @param source the part that writes
     * @param target the part that reads
     * @throws IOException if the target refuses the bytes
     */
    public static void copy(@NotNull SnapshotContributor source, @NotNull SnapshotContributor target) throws IOException {
        StateSnapshotReader reader = createReader(source::writeSnapshot);

        target.readSnapshot(reader);

        Assertions.assertTrue(reader.isFinished(), "the read takes every written byte");
    }

    /**
     * Reads a part from bytes that a test writes directly.
     *
     * @param target the part that reads
     * @param values the action that writes the bytes
     * @throws IOException if the target refuses the bytes
     */
    public static void read(@NotNull SnapshotContributor target, @NotNull Consumer<@NotNull StateSnapshotWriter> values) throws IOException {
        target.readSnapshot(createReader(values));
    }

    private static @NotNull StateSnapshotReader createReader(@NotNull Consumer<@NotNull StateSnapshotWriter> values) {
        ContentRegistry types = new ContentRegistry();
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.reset(types);
        values.accept(writer);

        return new StateSnapshotReader(types, List.of(), writer.getBuffer(), writer.getLength());
    }

    private SnapshotPartScenario() {
    }
}
