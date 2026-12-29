package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds an IP address and a port: where a socket is bound, a datagram goes to or came from. It never holds a host name, so creating, comparing and
 * printing one reaches no network. The port {@value #ANY_PORT} binds any free port.
 */
public final class NetworkAddress {
    /**
     * The port that binds any free port.
     */
    public static final int ANY_PORT = 0;
    /**
     * The largest port.
     */
    public static final int MAXIMUM_PORT = 0xFFFF;

    /**
     * The bytes of an IPv4 address.
     */
    public static final int IPV4_LENGTH = 4;
    /**
     * The bytes of an IPv6 address.
     */
    public static final int IPV6_LENGTH = 16;

    /**
     * Creates a {@link NetworkAddress} instance.
     *
     * @param ip   the bytes of the IP address, {@value #IPV4_LENGTH} or {@value #IPV6_LENGTH}, in network order
     * @param port the port
     * @return the created {@link NetworkAddress} instance
     * @throws IllegalArgumentException if the bytes are no IP address or the port is out of range
     */
    public static @NotNull NetworkAddress of(byte @NotNull [] ip, int port) {
        try {
            return new NetworkAddress(new InetSocketAddress(InetAddress.getByAddress(ip), port));
        } catch (UnknownHostException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "An IP address has {0} or {1} bytes, not {2}.", IPV4_LENGTH, IPV6_LENGTH, ip.length);
        }
    }

    /**
     * Creates a {@link NetworkAddress} instance from the text of an IP address, such as {@code 192.168.0.2}. A host name is refused, not looked up.
     *
     * @param ip   the text of the IP address
     * @param port the port
     * @return the created {@link NetworkAddress} instance
     * @throws IllegalArgumentException if the text is no IP address or the port is out of range
     */
    public static @NotNull NetworkAddress parse(@NotNull String ip, int port) {
        return new NetworkAddress(new InetSocketAddress(InetAddress.ofLiteral(ip), port));
    }

    /**
     * Creates the address that binds a port of every interface.
     *
     * @param port the port, {@value #ANY_PORT} for any free one
     * @return the created {@link NetworkAddress} instance
     * @throws IllegalArgumentException if the port is out of range
     */
    public static @NotNull NetworkAddress ofEveryInterface(int port) {
        return new NetworkAddress(new InetSocketAddress(port));
    }

    /**
     * Creates the address of this machine that no other machine reaches.
     *
     * @param port the port, {@value #ANY_PORT} for any free one
     * @return the created {@link NetworkAddress} instance
     * @throws IllegalArgumentException if the port is out of range
     */
    public static @NotNull NetworkAddress ofLoopback(int port) {
        return new NetworkAddress(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
    }

    /**
     * Creates a {@link NetworkAddress} instance of an address of the JDK, for the sockets of the engine.
     *
     * @param address the address, whose host is resolved
     * @return the created {@link NetworkAddress} instance
     * @throws IllegalArgumentException if the address is not resolved
     */
    public static @NotNull NetworkAddress of(@NotNull InetSocketAddress address) {
        if (address.isUnresolved()) {
            throw Exceptions.newIllegalArgumentException("The address {0} is not resolved.", address);
        }

        return new NetworkAddress(address);
    }

    /**
     * Looks up a host name and waits for the answer. The text of an IP address needs no lookup.
     *
     * @param host the host name or IP address
     * @param port the port
     * @return the addresses of the host at the port, at least one
     * @throws IOException              if the host is unknown
     * @throws IllegalArgumentException if the port is out of range
     */
    @ClosedToMods("Use NetworkAccess.findAddresses.")
    public static @NotNull List<@NotNull NetworkAddress> lookUp(@NotNull String host, int port) throws IOException {
        List<NetworkAddress> found = new ArrayList<>();

        for (InetAddress address : InetAddress.getAllByName(host)) {
            found.add(new NetworkAddress(new InetSocketAddress(address, port)));
        }

        return List.copyOf(found);
    }


    private final @NotNull InetSocketAddress address;

    private NetworkAddress(@NotNull InetSocketAddress address) {
        this.address = address;
    }

    /**
     * @return a copy of the bytes of the IP address, {@value #IPV4_LENGTH} or {@value #IPV6_LENGTH}, in network order
     */
    public byte @NotNull [] getIp() {
        return this.address.getAddress().getAddress();
    }

    /**
     * @return the port
     */
    public int getPort() {
        return this.address.getPort();
    }

    /**
     * @return {@code true} if the IP address reaches only this machine, {@code false} otherwise
     */
    public boolean isLoopback() {
        return this.address.getAddress().isLoopbackAddress();
    }

    /**
     * @return {@code true} if the address stands for every interface ({@link #ofEveryInterface}), {@code false} otherwise
     */
    public boolean isEveryInterface() {
        return this.address.getAddress().isAnyLocalAddress();
    }

    /**
     * @return the address of the JDK, for the sockets of the engine
     */
    public @NotNull InetSocketAddress toSocketAddress() {
        return this.address;
    }


    /**
     * Returns the same IP address at another port.
     *
     * @param port the port
     * @return the created {@link NetworkAddress} instance
     * @throws IllegalArgumentException if the port is out of range
     */
    public @NotNull NetworkAddress withPort(int port) {
        return new NetworkAddress(new InetSocketAddress(this.address.getAddress(), port));
    }

    /**
     * @param other the object to compare with
     * @return {@code true} if both hold the same IP address and port, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof NetworkAddress that && this.address.equals(that.address);
    }

    /**
     * @return a hash code of the IP address and the port
     */
    @Override
    public int hashCode() {
        return this.address.hashCode();
    }

    /**
     * @return the IP address and the port, such as {@code 192.168.0.2:6120}
     */
    @Override
    public @NotNull String toString() {
        String ip = this.address.getAddress().getHostAddress();

        return (ip.indexOf(':') >= 0 ? "[" + ip + "]" : ip) + ":" + this.address.getPort();
    }
}
