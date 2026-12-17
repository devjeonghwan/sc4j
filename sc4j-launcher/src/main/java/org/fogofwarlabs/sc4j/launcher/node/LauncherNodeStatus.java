package org.fogofwarlabs.sc4j.launcher.node;

import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.BootstrapState;
import org.fogofwarlabs.sc4j.beaconlink.peer.reachability.Reachability;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;

/**
 * Holds a snapshot of the launcher's node: its settings, its local address, its observed address, the result of its reachability self-test,
 * its network join state and its node counts. Instances are immutable.
 */
public final class LauncherNodeStatus {
    private final @NotNull NodeSettings settings;

    private final @NotNull InetSocketAddress localAddress;
    private final @Nullable InetSocketAddress observedAddress;

    private final @NotNull Reachability reachability;
    private final @NotNull BootstrapState bootstrapState;

    private final int liveNodeCount;
    private final int learnedPeerCount;

    /**
     * Creates a {@link LauncherNodeStatus} instance.
     *
     * @param settings         the settings the node runs with
     * @param localAddress     the address the node listens on
     * @param observedAddress  the node's address as another peer observed it, or {@code null} if not known yet
     * @param reachability     the result of the reachability self-test so far
     * @param bootstrapState   the node's network join state
     * @param liveNodeCount    the number of live nodes
     * @param learnedPeerCount the number of learned peers kept for later starts
     */
    public LauncherNodeStatus(@NotNull NodeSettings settings, @NotNull InetSocketAddress localAddress, @Nullable InetSocketAddress observedAddress,
                              @NotNull Reachability reachability, @NotNull BootstrapState bootstrapState, int liveNodeCount, int learnedPeerCount) {
        this.settings = settings;

        this.localAddress    = localAddress;
        this.observedAddress = observedAddress;

        this.reachability   = reachability;
        this.bootstrapState = bootstrapState;

        this.liveNodeCount    = liveNodeCount;
        this.learnedPeerCount = learnedPeerCount;
    }

    /**
     * @return the settings the node runs with
     */
    public @NotNull NodeSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the address the node listens on
     */
    public @NotNull InetSocketAddress getLocalAddress() {
        return this.localAddress;
    }

    /**
     * @return the node's address as another peer observed it, or {@code null} if not known yet
     */
    public @Nullable InetSocketAddress getObservedAddress() {
        return this.observedAddress;
    }

    /**
     * @return the result of the reachability self-test so far, whose {@link Reachability#isFullPeer()} tells whether the node is a full peer
     */
    public @NotNull Reachability getReachability() {
        return this.reachability;
    }

    /**
     * @return the node's network join state
     */
    public @NotNull BootstrapState getBootstrapState() {
        return this.bootstrapState;
    }

    /**
     * @return the number of live nodes
     */
    public int getLiveNodeCount() {
        return this.liveNodeCount;
    }

    /**
     * @return the number of learned peers kept for later starts
     */
    public int getLearnedPeerCount() {
        return this.learnedPeerCount;
    }
}
