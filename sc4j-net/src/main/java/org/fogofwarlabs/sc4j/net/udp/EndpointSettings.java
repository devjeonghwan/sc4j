package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;

/**
 * Holds what a {@link UdpDatagramEndpoint} is opened with: the local address, the longest datagram, whether other programs share the port, and how far
 * multicast datagrams go.
 */
public final class EndpointSettings {
    /**
     * The hops a multicast datagram goes by default: only the local network.
     */
    public static final int DEFAULT_MULTICAST_HOPS = 1;
    /**
     * The most hops a multicast datagram goes.
     */
    public static final int MAXIMUM_MULTICAST_HOPS = 255;

    /**
     * Builds the settings of an endpoint.
     */
    public static final class Builder {
        private final @NotNull NetworkAddress address;

        private int maximumDatagramLength;
        private boolean portShared;

        private int multicastHops;
        private boolean multicastLoopback;

        /**
         * Creates a {@link Builder} instance with the defaults: datagrams of at most {@value UdpDatagramEndpoint#DEFAULT_MAXIMUM_DATAGRAM_LENGTH} bytes, a
         * port of its own, multicast on the local network that this machine receives too.
         *
         * @param address the local IPv4 address, with the port {@value NetworkAddress#ANY_PORT} for any free one
         */
        public Builder(@NotNull NetworkAddress address) {
            this.address = address;

            this.maximumDatagramLength = UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH;
            this.portShared            = false;

            this.multicastHops     = DEFAULT_MULTICAST_HOPS;
            this.multicastLoopback = true;
        }

        /**
         * Sets the longest datagram the endpoint carries.
         *
         * @param length the length in bytes, {@code 1} to {@value UdpDatagramEndpoint#LARGEST_DATAGRAM_LENGTH}
         * @return this builder
         * @throws IllegalArgumentException if the length is out of range
         */
        public @NotNull Builder setMaximumDatagramLength(int length) {
            if (length < 1 || length > UdpDatagramEndpoint.LARGEST_DATAGRAM_LENGTH) {
                throw Exceptions.newIllegalArgumentException("Invalid UDP datagram length: {0}", length);
            }

            this.maximumDatagramLength = length;

            return this;
        }

        /**
         * Sets whether other programs may bind the port too, as the port of a multicast service needs.
         *
         * @param shared {@code true} to share the port, {@code false} to keep it
         * @return this builder
         */
        public @NotNull Builder setPortShared(boolean shared) {
            this.portShared = shared;

            return this;
        }

        /**
         * Sets how many networks a multicast datagram goes through.
         *
         * @param hops the hops, {@code 0} to {@value #MAXIMUM_MULTICAST_HOPS}
         * @return this builder
         * @throws IllegalArgumentException if the number is out of range
         */
        public @NotNull Builder setMulticastHops(int hops) {
            if (hops < 0 || hops > MAXIMUM_MULTICAST_HOPS) {
                throw Exceptions.newIllegalArgumentException("Invalid multicast hops: {0}", hops);
            }

            this.multicastHops = hops;

            return this;
        }

        /**
         * Sets whether the programs of this machine receive the multicast datagrams it sends.
         *
         * @param loopback {@code true} if they do, {@code false} otherwise
         * @return this builder
         */
        public @NotNull Builder setMulticastLoopback(boolean loopback) {
            this.multicastLoopback = loopback;

            return this;
        }

        /**
         * @return the created {@link EndpointSettings} instance
         */
        public @NotNull EndpointSettings build() {
            return new EndpointSettings(this);
        }
    }


    private final @NotNull NetworkAddress address;

    private final int maximumDatagramLength;
    private final boolean portShared;

    private final int multicastHops;
    private final boolean multicastLoopback;

    private EndpointSettings(@NotNull Builder builder) {
        this.address = builder.address;

        this.maximumDatagramLength = builder.maximumDatagramLength;
        this.portShared            = builder.portShared;

        this.multicastHops     = builder.multicastHops;
        this.multicastLoopback = builder.multicastLoopback;
    }

    /**
     * @return the local address the endpoint binds
     */
    public @NotNull NetworkAddress getAddress() {
        return this.address;
    }

    /**
     * @return the longest datagram the endpoint carries, in bytes
     */
    public int getMaximumDatagramLength() {
        return this.maximumDatagramLength;
    }

    /**
     * @return {@code true} if other programs may bind the port too, {@code false} otherwise
     */
    public boolean isPortShared() {
        return this.portShared;
    }

    /**
     * @return the networks a multicast datagram goes through
     */
    public int getMulticastHops() {
        return this.multicastHops;
    }

    /**
     * @return {@code true} if the programs of this machine receive the multicast datagrams it sends, {@code false} otherwise
     */
    public boolean isMulticastLoopback() {
        return this.multicastLoopback;
    }
}
