package org.fogofwarlabs.sc4j.install;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the package platform of the JVM's operating system and architecture names and the Windows check.
 */
final class PackagePlatformTest {
    @Test
    void find_should_return_the_package_platform_of_the_jvm_names() {
        Assertions.assertEquals(PackagePlatform.WINDOWS_X64, PackagePlatform.find("Windows 11", "amd64"));
        Assertions.assertEquals(PackagePlatform.LINUX_ARM64, PackagePlatform.find("Linux", "aarch64"));
        Assertions.assertEquals(PackagePlatform.MACOS_X64, PackagePlatform.find("Mac OS X", "x86_64"));
        Assertions.assertNull(PackagePlatform.find("Windows 11", "aarch64"));
        Assertions.assertNull(PackagePlatform.find("FreeBSD", "amd64"));
    }

    @Test
    void is_windows_should_accept_windows_names_on_any_architecture() {
        Assertions.assertTrue(PackagePlatform.isWindows("Windows 11"));
        Assertions.assertTrue(PackagePlatform.isWindows("windows server 2022"));
        Assertions.assertFalse(PackagePlatform.isWindows("Linux"));
        Assertions.assertFalse(PackagePlatform.isWindows("Mac OS X"));
    }

    @Test
    void is_mac_should_accept_macos_names_on_any_architecture() {
        Assertions.assertTrue(PackagePlatform.isMac("Mac OS X"));
        Assertions.assertTrue(PackagePlatform.isMac("macOS"));
        Assertions.assertFalse(PackagePlatform.isMac("Linux"));
        Assertions.assertFalse(PackagePlatform.isMac("Windows 11"));
    }

    @Test
    void find_by_id_should_return_the_platform_of_its_id() {
        for (PackagePlatform platform : PackagePlatform.values()) {
            Assertions.assertSame(platform, PackagePlatform.findById(platform.getId()));
        }

        Assertions.assertNull(PackagePlatform.findById("windows-arm64"));
    }
}
