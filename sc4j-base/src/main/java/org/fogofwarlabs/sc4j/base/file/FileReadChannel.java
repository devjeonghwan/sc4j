package org.fogofwarlabs.sc4j.base.file;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Path;

/**
 * Reads a file at any position. An interrupt of a reading thread does not close it.
 */
final class FileReadChannel implements SeekableByteChannel {
    private static final int BLOCK_SIZE = 0x2000;

    private final @NotNull RandomAccessFile file;

    private volatile boolean open;

    /**
     * Creates a {@link FileReadChannel} instance.
     *
     * @param path the file
     * @throws IOException if the file cannot be opened
     */
    FileReadChannel(@NotNull Path path) throws IOException {
        this.file = new RandomAccessFile(path.toFile(), "r");

        this.open = true;
    }

    @Override
    public synchronized int read(@NotNull ByteBuffer target) throws IOException {
        if (!target.hasRemaining()) {
            return 0;
        }

        if (target.hasArray()) {
            int count = this.file.read(target.array(), target.arrayOffset() + target.position(), target.remaining());

            if (count > 0) {
                target.position(target.position() + count);
            }

            return count;
        }

        byte[] block = new byte[Math.min(target.remaining(), BLOCK_SIZE)];
        int count = this.file.read(block);

        if (count > 0) {
            target.put(block, 0, count);
        }

        return count;
    }

    @Override
    public int write(@NotNull ByteBuffer source) {
        throw new NonWritableChannelException();
    }

    @Override
    public long position() throws IOException {
        return this.file.getFilePointer();
    }

    @Override
    public @NotNull SeekableByteChannel position(long position) throws IOException {
        this.file.seek(position);

        return this;
    }

    @Override
    public long size() throws IOException {
        return this.file.length();
    }

    @Override
    public @NotNull SeekableByteChannel truncate(long size) {
        throw new NonWritableChannelException();
    }

    @Override
    public boolean isOpen() {
        return this.open;
    }

    @Override
    public void close() throws IOException {
        this.open = false;
        this.file.close();
    }
}
