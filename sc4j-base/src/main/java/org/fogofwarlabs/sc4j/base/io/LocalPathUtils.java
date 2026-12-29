package org.fogofwarlabs.sc4j.base.io;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.regex.Pattern;

/**
 * Reads path texts and follows links: the one place that decides which file a text names. {@link #parse} and {@link #resolveInside} look at the text
 * only and never touch the disk or a network.
 */
public final class LocalPathUtils {
    private static final boolean WINDOWS = File.separatorChar == '\\';
    /**
     * The Windows names that do not name the file they are written as: devices, streams and names that end in a dot or a space.
     */
    private static final @NotNull Pattern ALIAS_NAME = Pattern.compile(
            "(?i)(con|prn|aux|nul|com[0-9\u00b9\u00b2\u00b3]|lpt[0-9\u00b9\u00b2\u00b3]|conin\\$|conout\\$)( *[.:].*)?|.*[. ]"
    );
    private static final @NotNull Pattern DEVICE_ROOT = Pattern.compile("[\\\\/]{2}[.?][\\\\/].*");

    private static final int MAXIMUM_LINK_STEPS = 40;

    /**
     * Checks whether a path names a share of another computer, which Windows contacts as soon as the path is looked at.
     *
     * @param path the path
     * @return {@code true} if it does, {@code false} otherwise
     */
    public static boolean isNetworkShare(@NotNull Path path) {
        return WINDOWS && path.getRoot() != null && path.getRoot().toString().startsWith("\\\\");
    }

    /**
     * Checks whether a text is an absolute path.
     *
     * @param text the text
     * @return {@code true} if it is absolute, {@code false} if it is relative or depends on the current drive
     * @throws IllegalArgumentException if the text is no path or names a device
     */
    public static boolean isAbsolute(@NotNull String text) {
        return parseText(text).isAbsolute();
    }

    /**
     * Reads the text of an absolute path.
     *
     * @param text the text, such as {@code C:/Games} or {@code \\server\share\maps}
     * @return the absolute, normalized path
     * @throws IllegalArgumentException if the text is no path, is not absolute or names a device
     */
    public static @NotNull Path parse(@NotNull String text) {
        Path path = parseText(text);

        if (!path.isAbsolute()) {
            throw Exceptions.newIllegalArgumentException("The path is not absolute: {0}", text);
        }

        Path normalized = path.normalize();

        checkNames(normalized, text);

        return normalized;
    }

    /**
     * Resolves a path text inside a folder.
     *
     * @param folder the absolute, normalized folder
     * @param text   the relative path, or an absolute path inside the folder, with {@code /} or the separator of the system
     * @return the absolute, normalized path inside the folder, never the folder itself
     * @throws IllegalArgumentException if the text is no path, names a device or does not lie inside the folder
     */
    public static @NotNull Path resolveInside(@NotNull Path folder, @NotNull String text) {
        Path path = parseText(text);

        if (path.getRoot() != null && !path.isAbsolute()) {
            throw Exceptions.newIllegalArgumentException("The path depends on the current drive: {0}", text);
        }

        Path resolved = folder.resolve(path).normalize();

        if (!resolved.startsWith(folder) || resolved.equals(folder)) {
            throw Exceptions.newIllegalArgumentException("The path does not lie inside {0}: {1}", folder, text);
        }

        checkNames(folder.relativize(resolved), text);

        return resolved;
    }

    /**
     * Follows every link of a path. The part that does not exist yet stays as written.
     *
     * @param path the absolute, normalized path
     * @return the place on the disk that a use of the path reaches
     * @throws IOException if a link leads nowhere or the disk cannot be read
     */
    public static @NotNull Path resolveRealPath(@NotNull Path path) throws IOException {
        Path existing = path;

        while (isMissing(existing)) {
            Path parent = existing.getParent();

            if (parent == null) {
                return path;
            }

            existing = parent;
        }

        Path real = existing.toRealPath();

        return existing.equals(path) ? real : real.resolve(existing.relativize(path));
    }

    /**
     * Checks whether an entry is a symbolic link or a Windows junction.
     *
     * @param path the entry
     * @return {@code true} if it leads elsewhere, {@code false} otherwise
     * @throws IOException if the entry cannot be read
     */
    public static boolean isLink(@NotNull Path path) throws IOException {
        return isLink(Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
    }

    /**
     * Checks whether the attributes of an entry, read without following it, are those of a symbolic link or a Windows junction.
     *
     * @param attributes the attributes
     * @return {@code true} if the entry leads elsewhere, {@code false} otherwise
     */
    public static boolean isLink(@NotNull BasicFileAttributes attributes) {
        return attributes.isSymbolicLink() || attributes.isDirectory() && attributes.isOther();
    }

    /**
     * Finds the place that a link leads to without contacting another computer.
     *
     * @param link the link
     * @return the place without links, a share as the link names it, or {@code null} if the link leads nowhere
     */
    public static @Nullable Path findLinkTarget(@NotNull Path link) {
        Path current = link;

        try {
            for (int steps = 0; steps < MAXIMUM_LINK_STEPS && Files.isSymbolicLink(current); steps++) {
                current = current.resolveSibling(Files.readSymbolicLink(current)).normalize();

                if (isNetworkShare(current)) {
                    return current;
                }
            }

            return current.toRealPath();
        } catch (IOException exception) {
            return null;
        }
    }

    private static boolean isMissing(@NotNull Path path) throws IOException {
        try {
            Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);

            return false;
        } catch (NoSuchFileException exception) {
            return true;
        }
    }

    private static @NotNull Path parseText(@NotNull String text) {
        if (WINDOWS && DEVICE_ROOT.matcher(text).matches() && !text.startsWith("\\\\?\\")) {
            throw Exceptions.newIllegalArgumentException("The path names a device: {0}", text);
        }

        try {
            return Path.of(text);
        } catch (InvalidPathException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "Invalid path: {0}", text);
        }
    }

    private static void checkNames(@NotNull Path path, @NotNull String text) {
        if (!WINDOWS) {
            return;
        }

        for (Path name : path) {
            if (ALIAS_NAME.matcher(name.toString()).matches()) {
                throw Exceptions.newIllegalArgumentException("The name {0} does not name a file: {1}", name, text);
            }
        }
    }


    private LocalPathUtils() {
    }
}
