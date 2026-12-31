package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.net.lobby.GameStartSource;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Starts a game of its own without a lobby: the start it holds is there from its first poll on.
 */
final class FixedStartSource implements GameStartSource<NetworkAddress> {
    private final @NotNull GameNetwork<NetworkAddress> network;
    private final @NotNull NetworkGameStart<NetworkAddress> start;

    private boolean polled;
    private boolean closed;

    /**
     * Creates a {@link FixedStartSource} instance that was not polled.
     *
     * @param network the network of the machine
     * @param start   the start of the machine
     */
    FixedStartSource(@NotNull GameNetwork<NetworkAddress> network, @NotNull NetworkGameStart<NetworkAddress> start) {
        this.network = network;
        this.start   = start;

        this.polled = false;
        this.closed = false;
    }

    @Override
    public @NotNull GameNetwork<NetworkAddress> getNetwork() {
        return this.network;
    }

    @Override
    public @Nullable NetworkGameStart<NetworkAddress> findStart() {
        return this.polled ? this.start : null;
    }

    /**
     * @return {@code true} if the source was closed, {@code false} otherwise
     */
    boolean isClosed() {
        return this.closed;
    }


    @Override
    public void poll() {
        this.polled = true;
    }

    @Override
    public void close() {
        this.closed = true;
    }
}
