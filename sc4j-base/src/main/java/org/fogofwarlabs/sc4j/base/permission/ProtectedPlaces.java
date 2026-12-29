package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Knows the folders that SC4J keeps for itself: its programs, the mod jars, the accounts and what the user allowed. A place is protected if it is one of
 * them, lies in one or holds one. The storage folders of the mods lie in them and are open.
 */
public final class ProtectedPlaces {
    private static final @NotNull ProtectedPlaces NONE = new ProtectedPlaces(List.of(), null);

    /**
     * Creates a {@link ProtectedPlaces} instance. Reads the disk to follow the links of the folders.
     *
     * @param folders  the protected folders, which need not exist
     * @param storages the folder that holds the storage folders of the mods; it is protected itself
     * @return the created {@link ProtectedPlaces} instance
     */
    public static @NotNull ProtectedPlaces of(@NotNull List<@NotNull Path> folders, @NotNull Path storages) {
        return new ProtectedPlaces(folders.stream().map(ProtectedPlaces::follow).toList(), follow(storages));
    }

    /**
     * Returns the places of a test or tool that runs without an install: none.
     *
     * @return the shared instance without protected places
     */
    public static @NotNull ProtectedPlaces ofNone() {
        return NONE;
    }

    /**
     * Follows the links of a path as far as this computer can tell; a path that leads nowhere stays as written.
     */
    private static @NotNull Path follow(@NotNull Path path) {
        Path normalized = path.toAbsolutePath().normalize();

        try {
            return LocalPathUtils.isNetworkShare(normalized) ? normalized : LocalPathUtils.resolveRealPath(normalized);
        } catch (IOException exception) {
            return normalized;
        }
    }

    private static boolean isSamePlace(@NotNull Path first, @NotNull Path second) {
        try {
            return Files.isSameFile(first, second);
        } catch (IOException exception) {
            // A missing or closed place is not a folder that SC4J itself opens.
            return false;
        }
    }


    private final @NotNull List<@NotNull Path> folders;
    private final @Nullable Path storages;

    private ProtectedPlaces(@NotNull List<@NotNull Path> folders, @Nullable Path storages) {
        this.folders  = folders;
        this.storages = storages;
    }

    /**
     * Checks a place that a mod names or the user chose. Links are followed, but no other computer is contacted, so a share that leads back to this
     * computer passes here and is found by {@link #isRealProtected}.
     *
     * @param place the absolute path of a file or folder, which need not exist
     * @return {@code true} if no mod may be allowed the place, {@code false} otherwise
     */
    public boolean isProtected(@NotNull Path place) {
        return this.touches(follow(place));
    }

    /**
     * Checks a place that is about to be opened. A share is compared folder by folder with the protected ones, since it may lead back to this computer.
     *
     * @param real the absolute path without links
     * @return {@code true} if no mod may use the place, {@code false} otherwise
     */
    public boolean isRealProtected(@NotNull Path real) {
        if (this.touches(real)) {
            return true;
        }

        if (!LocalPathUtils.isNetworkShare(real)) {
            return false;
        }

        for (Path folder : this.folders) {
            for (Path current = real; current != null; current = current.getParent()) {
                if (isSamePlace(current, folder)) {
                    return this.touches(folder.resolve(current.relativize(real).toString()).normalize());
                }
            }

            for (Path current = folder.getParent(); current != null; current = current.getParent()) {
                if (isSamePlace(current, real)) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean touches(@NotNull Path place) {
        if (this.storages != null && place.startsWith(this.storages) && !place.equals(this.storages)) {
            return false;
        }

        return this.folders.stream().anyMatch(folder -> place.startsWith(folder) || folder.startsWith(place));
    }
}
