package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the state of one game between two ticks like a {@link StateSnapshot}, in arrays that every capture reuses and grows when needed.
 * <p>
 * A capture keeps the game's state hash on request, and a checked restore compares against it. The shared state and the local section are
 * kept apart: {@link #restore(SnapshotSubject, boolean)} reads both, {@link #restoreShared} reads the shared state only. Either way the game then
 * rebuilds its remaining local state ({@link LocalStateRebuilder}).
 * <p>
 * A capture keeps the frame of the shared state, the values the game writes outside its parts, apart from the parts
 * ({@link StateSnapshotWriter#writePart}): each part is written into an array and a table of constant arrays of its own. The frame with each
 * part at its place holds the values one writer would write, and a restore reads each part from its own values
 * ({@link StateSnapshotReader#readPart}). The parts are written in part order: a part that cannot be written concurrently
 * ({@link SnapshotContributor#canCaptureConcurrently()}) is written alone, after every part before it and before every part after it, and the
 * other parts between two such parts are written as one batch. If parts fail, the failure of the lowest part index is thrown.
 * <p>
 * A capture may name a compute lane: a batch of two or more parts then runs through the lane ({@link ComputeLane#forEachIndex}), each part on
 * any thread of the lane, the capturing thread included. Without a lane, for a batch of one part and when the lane's scope is closed, the parts
 * run in part order on the capturing thread. Either way the capture holds the same values.
 * <p>
 * A capture may name a reference capture of the same game: a part whose revision did not change since then is copied from it
 * ({@link SnapshotContributor#getSnapshotRevision()}).
 * <p>
 * A capture keeps the constant arrays of the game ({@link StateSnapshotWriter#writeConstantBytes}) by reference; its size counts their entries,
 * not their bytes ({@link #getSize()}), and {@link #toSnapshot()} writes their bytes into the snapshot.
 * <p>
 * A buffer is mutable and not thread-safe; {@link #toSnapshot()} copies its capture into an immutable {@link StateSnapshot}.
 */
public final class StateSnapshotBuffer {
    /**
     * Returns the writer of a part in the reference capture if it holds the part at the same index with the same tracked revision.
     *
     * @return the writer of the part in the reference capture, or {@code null} if the part is to be written
     */
    private static @Nullable StateSnapshotWriter findCopySource(@Nullable StateSnapshotBuffer reference, int index,
                                                                @NotNull SnapshotContributor part, long revision) {
        if (reference == null || revision == SnapshotContributor.UNTRACKED_REVISION || index >= reference.frame.getPartCount()) {
            return null;
        }

        StateSnapshotWriter referenceFrame = reference.frame;

        if (referenceFrame.getPart(index) != part || referenceFrame.getPartRevision(index) != revision) {
            return null;
        }

        return reference.segments[index];
    }

    /**
     * Returns the constant table of a writer of the buffer, which every writer of the buffer has.
     */
    private static @NotNull SnapshotConstants requireConstants(@NotNull StateSnapshotWriter writer) {
        SnapshotConstants constants = writer.getConstants();

        if (constants == null) {
            throw Exceptions.newIllegalStateException("The snapshot writer keeps no constant arrays by reference.");
        }

        return constants;
    }

    private final @NotNull StateSnapshotWriter frame;
    private @NotNull StateSnapshotWriter @NotNull [] segments;
    private final @NotNull StateSnapshotWriter local;

    private @Nullable StateSnapshotWriter @NotNull [] copySources;
    private int @NotNull [] concurrentParts;
    private long @NotNull [] partNanos;
    private boolean @NotNull [] partCopied;
    private @Nullable Throwable @NotNull [] partFailures;

    private @Nullable SnapshotSubject subject;
    private boolean captured;

    private int tick;
    private long stateHash;
    private boolean hashed;

    private int sharedSize;

    /**
     * Creates a {@link StateSnapshotBuffer} instance without capture.
     */
    public StateSnapshotBuffer() {
        this.frame    = new StateSnapshotWriter(new SnapshotConstants(), true);
        this.segments = new StateSnapshotWriter[0];
        this.local    = new StateSnapshotWriter(new SnapshotConstants());

        this.copySources     = new StateSnapshotWriter[0];
        this.concurrentParts = new int[0];
        this.partNanos       = new long[0];
        this.partCopied      = new boolean[0];
        this.partFailures    = new Throwable[0];

        this.subject  = null;
        this.captured = false;

        this.tick      = 0;
        this.stateHash = 0L;
        this.hashed    = false;

        this.sharedSize = 0;
    }

    /**
     * @return {@code true} if the buffer holds a capture, {@code false} otherwise
     */
    public boolean isCaptured() {
        return this.captured;
    }

    /**
     * @return the tick of the captured game, the next tick it runs, {@code 0} without capture
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the state hash of the captured game, {@code 0} without a capture that keeps it ({@link #isHashed()})
     */
    public long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return {@code true} if the buffer holds a capture with the game's state hash, {@code false} otherwise
     */
    public boolean isHashed() {
        return this.hashed;
    }

    /**
     * @return the number of bytes of the captured shared state and local section, a constant array counted by its entry, {@code 0} without capture
     */
    public int getSize() {
        return this.captured ? this.sharedSize + this.local.getLength() : 0;
    }

    /**
     * @return the number of bytes of the captured local section, {@code 0} without capture
     */
    public int getLocalSize() {
        return this.captured ? this.local.getLength() : 0;
    }

    /**
     * @return the number of bytes of the arrays that hold the captured values, at least {@link #getSize()}
     */
    public int getCapacity() {
        int capacity = this.frame.getBuffer().length + this.local.getBuffer().length;

        for (StateSnapshotWriter segment : this.segments) {
            capacity += segment.getBuffer().length;
        }

        return capacity;
    }


    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture. Every part writes its values.
     *
     * @param game   the game
     * @param hashed {@code true} to keep the state hash, {@code false} to compute none
     * @throws IllegalStateException if a part of the game cannot write its state or the scratch slot of a pool is held
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed) {
        this.capture(game, hashed, null, null);
    }

    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture. A shared part with the same revision in
     * the reference capture is copied from it. A reference that is this buffer or holds no capture of this game is ignored. Once every part is
     * in the capture, the listener learns of each part in part order, then the game writes its local section.
     * <p>
     * A failed capture leaves the buffer without capture.
     *
     * @param game      the game
     * @param hashed    {@code true} to keep the state hash, {@code false} to compute none
     * @param reference an earlier capture of the game, or {@code null} to let every part write its values
     * @param listener  the listener of the shared parts, or {@code null} for none
     * @throws IllegalStateException if a part of the game cannot write its state or the scratch slot of a pool is held
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed,
                        @Nullable StateSnapshotBuffer reference, @Nullable SnapshotPartListener listener) {
        this.capture(game, hashed, reference, listener, null);
    }

    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture, as the capture without compute lane does,
     * and writes each batch of two or more parts that can be written concurrently through a compute lane. The listener still learns of the
     * parts in part order on the calling thread, once every part is in the capture.
     * <p>
     * A failed capture leaves the buffer without capture.
     *
     * @param game      the game
     * @param hashed    {@code true} to keep the state hash, {@code false} to compute none
     * @param reference an earlier capture of the game, or {@code null} to let every part write its values
     * @param listener  the listener of the shared parts, or {@code null} for none
     * @param compute   the compute lane of the batches, or {@code null} to write every part on the calling thread
     * @throws IllegalStateException if a part of the game cannot write its state or the scratch slot of a pool is held
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed, @Nullable StateSnapshotBuffer reference,
                        @Nullable SnapshotPartListener listener, @Nullable ComputeLane compute) {
        StateSnapshotBuffer source = reference != null && reference != this && reference.captured && reference.subject == game ? reference : null;
        TypeResolver types = game.getTypes();

        this.captured = false;
        this.hashed   = false;
        this.subject  = game;
        this.frame.reset(types);

        game.writeSnapshot(this.frame);

        int partCount = this.frame.getPartCount();
        int sharedSize = this.frame.getLength();

        this.writeParts(types, source, compute);

        for (int index = 0; index < partCount; index++) {
            sharedSize += this.segments[index].getLength();
        }

        if (listener != null) {
            for (int index = 0; index < partCount; index++) {
                StateSnapshotWriter segment = this.segments[index];

                listener.onPartWritten(index, this.frame.getPart(index), segment.getLength(), this.partNanos[index], this.partCopied[index]);
            }
        }

        this.local.reset(types);

        game.writeLocalSnapshot(this.local);

        this.sharedSize = sharedSize;
        this.tick       = game.getTick();
        this.stateHash  = hashed ? game.computeStateHash() : 0L;
        this.hashed     = hashed;
        this.captured   = true;
    }

    /**
     * Restores the capture into a game created from the definition and the setup of the captured game, replacing its shared state and local
     * section, then rebuilds the remaining local state. The buffer keeps its capture.
     * <p>
     * A checked restore checks the state hash as {@link StateSnapshot#restore} does and needs a capture with the hash ({@link #isHashed()}). An
     * unchecked restore computes no state hash.
     *
     * @param game    the game
     * @param checked {@code true} to check the restored state against the captured state hash, {@code false} to compute none
     * @throws IOException           if the values do not fit the game, or a checked restore does not reach the captured state hash
     * @throws IllegalStateException if the buffer holds no capture, a checked capture has no hash, a part cannot read its state or the rebuild changed the hash
     */
    public void restore(@NotNull SnapshotSubject game, boolean checked) throws IOException {
        this.restoreParts(game, checked, true);
    }

    /**
     * Restores the shared state of the capture as {@link #restore(SnapshotSubject, boolean)} does, without reading the local section.
     *
     * @param game    the game
     * @param checked {@code true} to check the restored state against the captured state hash, {@code false} to compute none
     * @throws IOException           if the values do not fit the game, or a checked restore does not reach the captured state hash
     * @throws IllegalStateException if the buffer holds no capture, a checked capture has no hash, a part cannot read its state or the rebuild changed the hash
     */
    public void restoreShared(@NotNull SnapshotSubject game, boolean checked) throws IOException {
        this.restoreParts(game, checked, false);
    }

    /**
     * Reads the shared state, checked on request, then the local section on request, and rebuilds the game's local state.
     */
    private void restoreParts(@NotNull SnapshotSubject game, boolean checked, boolean local) throws IOException {
        if (!this.captured) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture.");
        }

        if (checked && !this.hashed) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture with the state hash.");
        }

        StateSnapshotWriter frameWriter = this.frame;
        StateSnapshotReader reader = StateSnapshot.createReader(game, frameWriter.getBuffer(), 0, frameWriter.getLength(), frameWriter.getConstants());

        reader.setSegments(frameWriter, this.segments, game == this.subject);

        StateSnapshot.readValues(game, reader);

        if (checked) {
            StateSnapshot.checkStateHash(game, this.stateHash);
        }

        if (local) {
            StateSnapshot.readLocalValues(game, this.local.getBuffer(), 0, this.local.getLength(), this.local.getConstants());
        }

        if (checked) {
            game.rebuildLocalState(this.stateHash);
        } else {
            game.rebuildLocalState();
        }
    }

    /**
     * Creates an immutable snapshot of the capture: the frame with each part at its place, and the local section, each constant array written
     * with its bytes.
     *
     * @return the created {@link StateSnapshot} instance
     * @throws IllegalStateException if the buffer holds no capture with the game's state hash
     */
    public @NotNull StateSnapshot toSnapshot() {
        if (!this.captured || !this.hashed) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture with the state hash.");
        }

        StateSnapshotWriter frameWriter = this.frame;
        SnapshotConstants frameConstants = requireConstants(frameWriter);
        byte[] frameValues = frameWriter.getBuffer();
        int partCount = frameWriter.getPartCount();
        int length = frameConstants.getInlineLength(0, frameWriter.getLength());

        for (int index = 0; index < partCount; index++) {
            StateSnapshotWriter segment = this.segments[index];

            length += requireConstants(segment).getInlineLength(0, segment.getLength());
        }

        byte[] values = new byte[length];
        int position = 0;
        int written = 0;

        for (int index = 0; index < partCount; index++) {
            StateSnapshotWriter segment = this.segments[index];
            int offset = frameWriter.getPartOffset(index);

            written  = frameConstants.writeInline(frameValues, position, offset, values, written);
            written  = requireConstants(segment).writeInline(segment.getBuffer(), 0, segment.getLength(), values, written);
            position = offset;
        }

        frameConstants.writeInline(frameValues, position, frameWriter.getLength(), values, written);

        byte[] localValues = requireConstants(this.local).toInlineArray(this.local.getBuffer(), 0, this.local.getLength());

        return new StateSnapshot(this.tick, this.stateHash, values, localValues);
    }

    /**
     * Writes the recorded parts of the frame into their writers in part order. The parts copied from the reference capture and the parts that
     * can be written concurrently are written in batches through {@link #writeConcurrentParts}; each other part is written alone, once the
     * batch before it is written. Throws the failure of the lowest part index, if any.
     */
    private void writeParts(@NotNull TypeResolver types, @Nullable StateSnapshotBuffer reference, @Nullable ComputeLane compute) {
        int partCount = this.frame.getPartCount();
        int batchStart = 0;
        int concurrentCount = 0;

        this.ensurePartCapacity(partCount);

        Arrays.fill(this.partFailures, 0, partCount, null);

        try {
            for (int index = 0; index < partCount; index++) {
                SnapshotContributor part = this.frame.getPart(index);
                StateSnapshotWriter source = findCopySource(reference, index, part, this.frame.getPartRevision(index));

                this.segments[index].resetPart(types);
                this.copySources[index] = source;

                if (source != null || part.canCaptureConcurrently()) {
                    this.concurrentParts[concurrentCount] = index;
                    concurrentCount++;
                } else {
                    this.writeConcurrentParts(batchStart, concurrentCount, compute);
                    this.writePart(index);

                    batchStart = concurrentCount;
                }
            }

            this.writeConcurrentParts(batchStart, concurrentCount, compute);
        } finally {
            Arrays.fill(this.copySources, 0, partCount, null);
        }

        this.throwFirstFailure(partCount);
    }

    /**
     * Writes one batch of the parts listed in the concurrent parts, from a start position to an end position in the list. With a compute lane,
     * a batch of two or more parts runs through it: each part on any thread of the lane, the calling thread included. The lane returns once every
     * part ended, and its join makes what each part kept at its own index (its writer, time, copy flag and failure) visible to the calling thread.
     * Without a lane, for a batch of one part and when the lane's scope is closed, the parts run in index order on the calling thread.
     */
    private void writeConcurrentParts(int start, int end, @Nullable ComputeLane compute) {
        int count = end - start;

        if (compute != null && count >= 2) {
            try {
                compute.forEachIndex(count, position -> this.writePart(this.concurrentParts[start + position]));

                return;
            } catch (IllegalStateException exception) {
                // The lane's scope is closed: the lane ran no part, as a part never throws.
            }
        }

        for (int position = start; position < end; position++) {
            this.writePart(this.concurrentParts[position]);
        }
    }

    /**
     * Writes one recorded part into its writer, reset for the part, or copies it from its copy source, and keeps its time and any failure. Touches
     * only the entries of the part's index, so the parts of a batch can be written on different threads; it never throws.
     */
    private void writePart(int index) {
        StateSnapshotWriter segment = this.segments[index];
        StateSnapshotWriter source = this.copySources[index];
        long start = System.nanoTime();

        try {
            if (source != null) {
                segment.copyPart(source);
            } else {
                this.frame.getPart(index).writeSnapshot(segment);
            }
        } catch (Throwable failure) {
            this.partFailures[index] = failure;
        }

        this.partNanos[index]  = System.nanoTime() - start;
        this.partCopied[index] = source != null;
    }

    /**
     * Throws the failure of the lowest part index, if any, with the failures of the other parts as suppressed exceptions, and clears every kept
     * failure.
     */
    private void throwFirstFailure(int partCount) {
        Throwable first = null;
        int firstIndex = 0;

        for (int index = 0; index < partCount; index++) {
            Throwable failure = this.partFailures[index];

            if (failure != null) {
                this.partFailures[index] = null;

                if (first == null) {
                    first      = failure;
                    firstIndex = index;
                } else {
                    first.addSuppressed(failure);
                }
            }
        }

        if (first instanceof RuntimeException exception) {
            throw exception;
        }

        if (first instanceof Error error) {
            throw error;
        }

        if (first != null) {
            throw Exceptions.newIllegalStateException(first, "The part {0} of the game failed to write its state.", firstIndex);
        }
    }

    /**
     * Grows the part arrays to hold a number of parts.
     */
    private void ensurePartCapacity(int partCount) {
        int previousCapacity = this.segments.length;

        if (partCount <= previousCapacity) {
            return;
        }

        int capacity = Math.max(partCount, previousCapacity * 2);

        this.segments        = Arrays.copyOf(this.segments, capacity);
        this.copySources     = Arrays.copyOf(this.copySources, capacity);
        this.concurrentParts = Arrays.copyOf(this.concurrentParts, capacity);
        this.partNanos       = Arrays.copyOf(this.partNanos, capacity);
        this.partCopied      = Arrays.copyOf(this.partCopied, capacity);
        this.partFailures    = Arrays.copyOf(this.partFailures, capacity);

        for (int index = previousCapacity; index < capacity; index++) {
            this.segments[index] = new StateSnapshotWriter(new SnapshotConstants());
        }
    }
}
