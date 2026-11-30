package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Compares the state hash a received turn of the engine format ({@link CommandFrame}) carries with the local state hash of its frame: the
 * {@link SyncCheck} of the engine sessions. The check keeps the latest local state hashes by frame ({@link #record}) for the turns that come
 * back with older hashes; a turn whose frame is no longer or not yet kept is a mismatch.
 */
public final class StateHashCheck implements SyncCheck {
    private final int @NotNull [] frames;
    private final long @NotNull [] hashes;
    private final @NotNull CommandInput input;

    private int count;
    private int next;

    /**
     * Creates a {@link StateHashCheck} instance without local state hash.
     *
     * @param capacity the local state hashes kept, at least {@code 1}
     * @throws IllegalArgumentException if the capacity is below {@code 1}
     */
    public StateHashCheck(int capacity) {
        if (capacity < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid state hash history capacity: {0}", capacity);
        }

        this.frames = new int[capacity];
        this.hashes = new long[capacity];
        this.input  = new CommandInput();

        this.count = 0;
        this.next  = 0;
    }

    /**
     * Records the local state hash of a frame; the oldest kept hash makes room once the check holds its capacity.
     *
     * @param frame the frame the hash belongs to
     * @param hash  the local state hash after the frame
     */
    public void record(int frame, long hash) {
        this.frames[this.next] = frame;
        this.hashes[this.next] = hash;

        this.next  = (this.next + 1) % this.frames.length;
        this.count = Math.min(this.count + 1, this.frames.length);
    }

    /**
     * Checks one received turn.
     *
     * @param turn the received turn
     * @return the description of the mismatch, or {@code null} if the turn matches or carries no sync value
     */
    @Override
    public @Nullable String check(@NotNull PeerTurn turn) {
        byte[] bytes = turn.getTurn();
        CommandInput header = this.input.reset(bytes, 0, bytes.length);
        int frame;
        long hash;

        try {
            if ((header.readUnsignedByte() & CommandFrame.STATE_HASH_FLAG) == 0) {
                return null;
            }

            frame = header.readInt();
            hash  = header.readUnsigned(CommandFrame.STATE_HASH_BYTES);
        } catch (IOException exception) {
            return "the turn of " + turn.getPeer() + " ends in its state hash";
        }

        int index = this.find(frame);

        if (index < 0) {
            return "frame " + frame + ": " + turn.getPeer() + " sent " + Long.toHexString(hash) + ", no local state hash";
        }

        if (this.hashes[index] != hash) {
            return "frame " + frame + ": " + turn.getPeer() + " sent " + Long.toHexString(hash) + ", local " + Long.toHexString(this.hashes[index]);
        }

        return null;
    }

    private int find(int frame) {
        for (int index = 0; index < this.count; index++) {
            if (this.frames[index] == frame) {
                return index;
            }
        }

        return -1;
    }
}
