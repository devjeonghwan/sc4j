package org.fogofwarlabs.sc4j.engine.net.discovery;

import org.fogofwarlabs.sc4j.engine.identity.SessionIdentityMismatch;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;

/**
 * Holds a room the LAN room discovery found: the room as announced, the address of the host's network (the announcement's sender, where its
 * lobby is reached), how its session identity differs from the local one, and when it was last announced.
 */
public final class DiscoveredRoom {
    private final @NotNull LanRoom room;
    private final @NotNull InetSocketAddress hostAddress;
    private final @Nullable SessionIdentityMismatch mismatch;
    private final long seenTime;

    /**
     * Creates a {@link DiscoveredRoom} instance.
     *
     * @param room         the room as announced
     * @param hostAddress the address of the host's network
     * @param mismatch    the first part in which the room's session identity differs from the local one, or {@code null} if they are equal
     * @param seenTime    the time of the discovery's clock when the room was last announced
     */
    public DiscoveredRoom(@NotNull LanRoom room, @NotNull InetSocketAddress hostAddress, @Nullable SessionIdentityMismatch mismatch, long seenTime) {
        this.room        = room;
        this.hostAddress = hostAddress;
        this.mismatch    = mismatch;
        this.seenTime    = seenTime;
    }

    /**
     * @return the room as announced
     */
    public @NotNull LanRoom getRoom() {
        return this.room;
    }

    /**
     * @return the address of the host's network, where the room's lobby is reached
     */
    public @NotNull InetSocketAddress getHostAddress() {
        return this.hostAddress;
    }

    /**
     * @return the first part in which the room's session identity differs from the local one, or {@code null} if they are equal
     */
    public @Nullable SessionIdentityMismatch getMismatch() {
        return this.mismatch;
    }

    /**
     * @return the time of the discovery's clock when the room was last announced
     */
    public long getSeenTime() {
        return this.seenTime;
    }

    /**
     * @return {@code true} if the room runs the local session identity and takes joiners, {@code false} otherwise
     */
    public boolean isJoinable() {
        return this.mismatch == null && this.room.isOpen() && this.room.getMemberCount() < this.room.getCapacity();
    }


    /**
     * @return the room, its host address and the mismatch, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.room + " at " + this.hostAddress + (this.mismatch == null ? "" : ", other " + this.mismatch.getDescription());
    }
}
