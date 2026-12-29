package org.fogofwarlabs.sc4j.base.text;

import java.net.URI;
import java.net.URISyntaxException;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Checks the web addresses that a mod wants to open.
 */
public final class WebAddressUtils {
    /**
     * Reads a web address.
     *
     * @param address the address
     * @return the address
     * @throws IllegalArgumentException if it is not an {@code http} or {@code https} address of a host, or names a user before the host
     */
    public static @NotNull URI parse(@NotNull String address) {
        URI uri;

        try {
            uri = new URI(address);
        } catch (URISyntaxException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "Not a web address: {0}", address);
        }

        boolean web = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());

        // A user name such as in https://example.com@other.net makes the address look like another host's.
        if (!web || uri.getHost() == null || uri.getRawUserInfo() != null) {
            throw Exceptions.newIllegalArgumentException("Not a web address: {0}", address);
        }

        return uri;
    }


    private WebAddressUtils() {
    }
}
