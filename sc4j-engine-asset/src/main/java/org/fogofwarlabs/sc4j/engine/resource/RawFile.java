package org.fogofwarlabs.sc4j.engine.resource;

import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;

/**
 * Holds the contents of a resource file that the engine does not read itself, such as a dialog definition that a client reads with its own
 * reader ({@link ResourceTypes#FILE}).
 */
public final class RawFile {
    private final @NotNull String location;
    private final byte @NotNull [] contents;

    /**
     * Creates a {@link RawFile} instance.
     *
     * @param location the location of the file, for diagnostics
     * @param contents the file contents; the file keeps a copy
     */
    public RawFile(@NotNull String location, byte @NotNull [] contents) {
        this.location = location;
        this.contents = contents.clone();
    }

    /**
     * @return the location of the file, for diagnostics
     */
    public @NotNull String getLocation() {
        return this.location;
    }

    /**
     * @return a copy of the file contents
     */
    public byte @NotNull [] getContents() {
        return this.contents.clone();
    }

    /**
     * @return the file contents decoded as UTF-8 text
     */
    public @NotNull String getText() {
        return new String(this.contents, StandardCharsets.UTF_8);
    }
}
