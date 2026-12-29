package org.fogofwarlabs.sc4j.base.text;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests which texts are web addresses.
 */
final class WebAddressUtilsTest {
    @ParameterizedTest
    @ValueSource(strings = {"https://example.org", "http://example.org:8080/a?b=c#d", "HTTPS://example.org/a", "https://[::1]/"})
    void parse_should_take_an_address_of_a_host(@NotNull String address) {
        Assertions.assertEquals(address, WebAddressUtils.parse(address).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "example.org", "file:///C:/Windows/System32/calc.exe", "ms-settings:", "C:/a.exe", "C:\\a.exe", "javascript:alert(1)",
                            "https:example.org", "https:///a", "https://example.org/a b", "https://example.com@other.net"})
    void parse_should_refuse_other_schemes_missing_hosts_and_user_names(@NotNull String address) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> WebAddressUtils.parse(address));
    }
}
