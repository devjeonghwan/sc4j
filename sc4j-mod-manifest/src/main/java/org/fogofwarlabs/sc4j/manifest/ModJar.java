package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Holds one mod jar open, so that its manifest, its digest, its check and its class loader read the same file. The class files are read once
 * and kept: what was checked is what the class loader defines.
 * <p>
 * Only the entry names count. The jar manifest ({@code Class-Path}, {@code Multi-Release}), signatures and the versioned classes of
 * {@code META-INF/versions/} have no effect, and of two entries with one name only the one the zip directory finds is read.
 */
@ClosedToMods("The engine reads the jars of mods.")
public final class ModJar implements AutoCloseable {
    private static final @NotNull String CLASS_SUFFIX = ".class";
    private static final @NotNull String META_FOLDER = "META-INF/";
    private static final @NotNull String MODULE_DESCRIPTOR = "module-info.class";

    /**
     * Opens a mod jar.
     *
     * @param path the mod jar
     * @return the opened {@link ModJar} instance, closed by the caller
     * @throws IOException if the file cannot be read as a zip file
     */
    public static @NotNull ModJar open(@NotNull Path path) throws IOException {
        return new ModJar(path, new ZipFile(path.toFile()));
    }

    private static boolean isClassFile(@NotNull String entryName) {
        return entryName.endsWith(CLASS_SUFFIX) && !entryName.startsWith(META_FOLDER) && !entryName.equals(MODULE_DESCRIPTOR);
    }


    private final @NotNull Path path;
    private final @NotNull ZipFile zip;

    private final @NotNull SortedSet<@NotNull String> entryNames;
    private @Nullable SortedMap<@NotNull String, byte @NotNull []> classFiles;

    /**
     * Creates a {@link ModJar} instance.
     *
     * @param path the mod jar
     * @param zip  the opened zip file
     */
    private ModJar(@NotNull Path path, @NotNull ZipFile zip) {
        this.path = path;
        this.zip  = zip;

        this.entryNames = new TreeSet<>();
        this.classFiles = null;

        for (ZipEntry entry : Collections.list(zip.entries())) {
            if (!entry.isDirectory()) {
                this.entryNames.add(entry.getName());
            }
        }
    }

    /**
     * @return the mod jar
     */
    public @NotNull Path getPath() {
        return this.path;
    }

    /**
     * @return the names of the files in the jar, sorted, each once
     */
    public @NotNull SortedSet<@NotNull String> getEntryNames() {
        return Collections.unmodifiableSortedSet(this.entryNames);
    }

    /**
     * Opens a file of the jar.
     *
     * @param entryName the entry name, such as {@code meta/icon.png}
     * @return the contents, closed by the caller; for a class file the bytes of {@link #getClassFiles}
     * @throws IOException if the jar has no such file or it cannot be read
     */
    public @NotNull InputStream openEntry(@NotNull String entryName) throws IOException {
        if (!this.entryNames.contains(entryName)) {
            throw new NoSuchFileException(this.path.toString(), entryName, "The jar has no such file.");
        }

        if (isClassFile(entryName)) {
            return new ByteArrayInputStream(this.getClassFiles().get(entryName.substring(0, entryName.length() - CLASS_SUFFIX.length())));
        }

        return this.zip.getInputStream(this.zip.getEntry(entryName));
    }

    /**
     * Returns the classes of the jar, read on the first call.
     *
     * @return the class files by the internal class name their entry gives, such as {@code org/example/ExampleMod}, sorted; not to be changed
     * @throws IOException if an entry cannot be read
     */
    public synchronized @NotNull SortedMap<@NotNull String, byte @NotNull []> getClassFiles() throws IOException {
        if (this.classFiles == null) {
            SortedMap<String, byte[]> read = new TreeMap<>();

            for (String entryName : this.entryNames) {
                if (!isClassFile(entryName)) {
                    continue;
                }

                try (InputStream input = this.zip.getInputStream(this.zip.getEntry(entryName))) {
                    read.put(entryName.substring(0, entryName.length() - CLASS_SUFFIX.length()), input.readAllBytes());
                }
            }

            this.classFiles = Collections.unmodifiableSortedMap(read);
        }

        return this.classFiles;
    }

    /**
     * Closes the jar file. Class files that were read stay available.
     *
     * @throws IOException if the file cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.zip.close();
    }
}
