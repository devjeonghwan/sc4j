package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.net.PeerReachability;
import org.fogofwarlabs.sc4j.engine.net.Reachability;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Checks that the members of a room reach each other on the network (a full mesh) before their game starts, on any network's
 * {@link PeerReachability}: a member connects every other member the host names ({@link #setPeers}) and reports the ones it reaches
 * ({@link #findReachedPeers()}); the host keeps every member's report ({@link #setReport}) and starts only once every pair of members reach
 * each other ({@link #isComplete}). The host and a member reach each other through the lobby. A mod with a lobby of its own uses it the same
 * way.
 * <p>
 * The check is not thread-safe; it is used by the thread that polls the network.
 *
 * @param <A> the type of the network's addresses
 */
public final class MeshCheck<A> {
    private final @NotNull PeerReachability<A> reachability;

    private final @NotNull Set<A> peers;
    private final @NotNull Map<A, @NotNull Set<A>> reports;

    /**
     * Creates a {@link MeshCheck} instance without peers and reports.
     *
     * @param reachability the reachability of the network's peers
     */
    public MeshCheck(@NotNull PeerReachability<A> reachability) {
        this.reachability = reachability;

        this.peers   = new LinkedHashSet<>();
        this.reports = new HashMap<>();
    }

    /**
     * @return the peers this member connects, in the order they were named
     */
    public @NotNull Set<A> getPeers() {
        return Collections.unmodifiableSet(this.peers);
    }


    /**
     * Sets the peers this member connects: connects the new ones and disconnects the ones no longer named.
     *
     * @param named the other members' addresses, without this member's own and the host's
     */
    public void setPeers(@NotNull Collection<A> named) {
        for (Iterator<A> iterator = this.peers.iterator(); iterator.hasNext(); ) {
            A peer = iterator.next();

            if (!named.contains(peer)) {
                iterator.remove();
                this.reachability.disconnect(peer);
            }
        }

        for (A peer : named) {
            if (this.peers.add(peer)) {
                this.reachability.connect(peer);
            }
        }
    }

    /**
     * Finds the peers this member reaches now.
     *
     * @return the reachable peers, in the order they were named
     */
    public @NotNull Set<A> findReachedPeers() {
        Set<A> reached = new LinkedHashSet<>();

        for (A peer : this.peers) {
            if (this.reachability.getReachability(peer) == Reachability.REACHABLE) {
                reached.add(peer);
            }
        }

        return reached;
    }

    /**
     * Tells whether a peer this member connects cannot be reached.
     *
     * @param peer the peer's address
     * @return {@code true} if the peer is named and the network cannot reach it, {@code false} otherwise
     */
    public boolean isUnreachable(@NotNull A peer) {
        return this.peers.contains(peer) && this.reachability.getReachability(peer) == Reachability.UNREACHABLE;
    }

    /**
     * Keeps the report of a member at the host.
     *
     * @param member  the member's address
     * @param reached the addresses of the other members it reaches
     */
    public void setReport(@NotNull A member, @NotNull Collection<A> reached) {
        this.reports.put(member, Set.copyOf(reached));
    }

    /**
     * Forgets the report of a member that left.
     *
     * @param member the member's address
     */
    public void removeReport(@NotNull A member) {
        this.reports.remove(member);
    }

    /**
     * Tells whether every pair of members reach each other: every member's report holds every other member.
     *
     * @param members the members' addresses, without the host's
     * @return {@code true} if every pair reach each other, {@code false} otherwise
     */
    public boolean isComplete(@NotNull Collection<A> members) {
        for (A member : members) {
            Set<A> reached = this.reports.getOrDefault(member, Set.of());

            for (A other : members) {
                if (!other.equals(member) && !reached.contains(other)) {
                    return false;
                }
            }
        }

        return true;
    }

    /**
     * Disconnects every peer this member connects, for example when it leaves the room before the start.
     */
    public void disconnectPeers() {
        for (A peer : this.peers) {
            this.reachability.disconnect(peer);
        }

        this.peers.clear();
    }
}
