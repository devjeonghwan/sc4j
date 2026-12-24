package org.fogofwarlabs.sc4j.engine.resource;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.channels.ReadableByteChannel;

/**
 * Reads one resource file from any offset ({@link ResourceFiles#open}). Each {@link #openChannel} call opens a channel of its own, so several
 * threads may read the same file at once; the bytes of a file do not change while it is open. An input reads only while the files it came
 * from stay open; after they close, {@link #openChannel} may throw {@link IOException}.
 * <p>
 * How fast a channel reaches its offset depends on the files: a folder seeks to it, a stored (uncompressed) entry of a zip archive or jar
 * seeks to it, and a compressed entry is decompressed from its start up to the offset.
 */
public interface ResourceInput {
    /**
     * Creates a {@link ResourceInput} instance over file contents in memory, without a copy: the caller does not change the array afterwards.
     *
     * @param contents the file contents, which the input keeps
     * @return the created {@link ResourceInput} instance
     */
    static @NotNull ResourceInput of(byte @NotNull [] contents) {
        return new ArrayResourceInput(contents);
    }


    /**
     * @return the size of the file in bytes
     */
    long getSize();


    /**
     * Opens a channel that reads the file from an offset to its end. The caller closes the channel.
     *
     * @param offset the offset of the first byte to read, from {@code 0} to {@link #getSize()}
     * @return the opened channel
     * @throws IllegalArgumentException if the offset is negative or past the end of the file
     * @throws IOException              if the file cannot be opened or read up to the offset
     */
    @NotNull ReadableByteChannel openChannel(long offset) throws IOException;
}
