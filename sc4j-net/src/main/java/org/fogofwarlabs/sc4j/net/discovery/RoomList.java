package org.fogofwarlabs.sc4j.net.discovery;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the room list of a room screen over any {@link RoomDirectory}: the rooms of the last complete search, the joinable ones first and the
 * rooms of another version or content of the mod after them, while the next search runs. On a LAN it is a {@link LanRoomDirectory}, over an
 * overlay the network's own directory; a screen shows the list the same way on every network.
 * <p>
 * The directory's owner polls the directory, which carries the searches out; {@link #update()} takes the rooms of a search once it is complete
 * and starts the next one, so the list follows the network without a refresh. It is not thread-safe.
 *
 * @param <A> the type of the network's addresses
 */
public final class RoomList<A> {
    private final @NotNull RoomDirectory<A> directory;

    private @NotNull RoomSearch<A> search;
    private @NotNull List<@NotNull FoundRoom<A>> rooms;
    private boolean failed;

    /**
     * Creates a {@link RoomList} instance without rooms and starts its first search.
     *
     * @param directory the room directory, which the list neither polls nor closes
     * @throws IllegalStateException if the directory is closed
     */
    public RoomList(@NotNull RoomDirectory<A> directory) {
        this.directory = directory;

        this.search = directory.search();
        this.rooms  = List.of();
        this.failed = false;
    }

    /**
     * @return the rooms of the last complete search, the joinable ones first, then those of another version or content of the mod
     */
    public @NotNull List<@NotNull FoundRoom<A>> getRooms() {
        return this.rooms;
    }

    /**
     * @return {@code true} if the last complete search could ask no source of rooms, {@code false} otherwise
     */
    public boolean isFailed() {
        return this.failed;
    }


    /**
     * Takes the rooms of the running search once it is complete and starts the next search.
     *
     * @return {@code true} if a search completed and the list now holds its rooms, with their latest descriptions and latencies,
     *         {@code false} while the search runs
     * @throws IllegalStateException if the directory is closed
     */
    public boolean update() {
        RoomSearch<A> running = this.search;

        if (!running.isComplete()) {
            return false;
        }

        List<FoundRoom<A>> found = new ArrayList<>(running.getRooms().size() + running.getOtherRooms().size());

        found.addAll(running.getRooms());
        found.addAll(running.getOtherRooms());

        this.rooms  = List.copyOf(found);
        this.failed = running.isFailed();
        this.search = this.directory.search();

        return true;
    }

    /**
     * Drops the running search and starts a new one, for example after the player asked for a refresh; the list keeps its rooms until the new
     * search is complete.
     *
     * @throws IllegalStateException if the directory is closed
     */
    public void refresh() {
        this.search = this.directory.search();
    }
}
