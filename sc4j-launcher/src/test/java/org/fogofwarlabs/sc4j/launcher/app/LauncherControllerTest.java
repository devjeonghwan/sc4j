package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseClient;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.fogofwarlabs.sc4j.catalog.test.ReleaseServerScenario;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettings;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.fogofwarlabs.sc4j.launcher.update.PackagePlatform;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Tests when the launcher looks for and offers a newer launcher version: the Update dialog of a newer version opens by itself once per
 * version and run, once logged in, while no game runs and not for a skipped version; the automatic look for it is due again a period after
 * the last one.
 */
final class LauncherControllerTest {
    private static final @NotNull String UPDATE_REPOSITORY = "owner/sc4j";

    @Test
    void is_update_offered_should_open_the_dialog_once_for_a_newer_version_that_is_not_skipped(@TempDir @NotNull Path directory) throws Exception {
        try (ReleaseServerScenario server = ReleaseServerScenario.start()) {
            LauncherUpdater updater = new LauncherUpdater(InstallLayout.of(directory), new ReleaseClient(server.getApi()), PackagePlatform.LINUX_X64);
            ReleaseRepository repository = ReleaseRepository.parse(UPDATE_REPOSITORY);
            SemanticVersion olderSkipped = SemanticVersion.parseTag("1.1.5");
            LauncherRelease newer;
            LauncherSettings skipped;

            Assertions.assertNotNull(repository);
            Assertions.assertNotNull(olderSkipped);
            server.addCheckedRelease(UPDATE_REPOSITORY, "v1.2.0", Map.of("SC4J-1.2.0-linux-x64.zip", new byte[]{1}));
            newer = updater.findUpdate(repository, SemanticVersion.parseTag("1.1.0"));
            Assertions.assertNotNull(newer);
            skipped = LauncherSettings.DEFAULT.withSkippedVersion(newer.getVersion());

            Assertions.assertTrue(LauncherController.isUpdateOffered(newer, LauncherSettings.DEFAULT, true, false, null), "newer");
            Assertions.assertFalse(LauncherController.isUpdateOffered(updater.findUpdate(repository, SemanticVersion.parseTag("1.2.0")),
                                                                      LauncherSettings.DEFAULT, true, false, null), "same");
            Assertions.assertFalse(LauncherController.isUpdateOffered(newer, skipped, true, false, null), "skipped");
            Assertions.assertTrue(LauncherController.isUpdateOffered(newer, LauncherSettings.DEFAULT.withSkippedVersion(olderSkipped), true, false, null),
                                  "a release after the skipped one");
            Assertions.assertFalse(LauncherController.isUpdateOffered(newer, LauncherSettings.DEFAULT, true, true, null), "running game");
            Assertions.assertFalse(LauncherController.isUpdateOffered(newer, LauncherSettings.DEFAULT, false, false, null), "login step");
            Assertions.assertFalse(LauncherController.isUpdateOffered(newer, LauncherSettings.DEFAULT, true, false, SemanticVersion.parseTag("v1.2.0")),
                                   "once per version");
            Assertions.assertTrue(LauncherController.isUpdateOffered(newer, LauncherSettings.DEFAULT, true, false, olderSkipped),
                                  "a release after the one offered");
        }
    }

    @Test
    void is_update_check_due_should_wait_the_period_after_the_last_check() {
        Instant start = Instant.parse("2026-11-21T10:00:00Z");

        Assertions.assertTrue(LauncherController.isUpdateCheckDue(null, start), "the first check");
        Assertions.assertFalse(LauncherController.isUpdateCheckDue(start, start.plus(Duration.ofMinutes(29))), "within the period");
        Assertions.assertTrue(LauncherController.isUpdateCheckDue(start, start.plus(Duration.ofMinutes(30))), "after the period");
        Assertions.assertTrue(LauncherController.isUpdateCheckDue(start, start.plus(Duration.ofDays(1))), "after a long sleep");
    }
}
