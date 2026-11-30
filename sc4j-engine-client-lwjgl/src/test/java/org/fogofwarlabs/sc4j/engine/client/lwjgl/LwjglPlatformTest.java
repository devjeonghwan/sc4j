package org.fogofwarlabs.sc4j.engine.client.lwjgl;

import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsHostTickClock;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Tests the operating system parts of the LWJGL platform without a window: the pointer speed extra, the tick clock and the given video
 * decoder, with the Windows services where the tests run on Windows. The pointer speed is only read, never set.
 */
final class LwjglPlatformTest {
    /**
     * The longest time between two clock readings of the test, in milliseconds.
     */
    private static final int CLOCK_TOLERANCE_MILLISECONDS = 10_000;
    private static final @NotNull String OPERATING_SYSTEM_PROPERTY = "os.name";
    private static final @NotNull String WINDOWS_PREFIX = "windows";

    private static boolean isWindows() {
        return System.getProperty(OPERATING_SYSTEM_PROPERTY, "").toLowerCase(Locale.ROOT).startsWith(WINDOWS_PREFIX);
    }

    @Test
    void pointer_speed_extra_reads_the_platform_speed_in_range() {
        SystemPointerSpeed speed = new LwjglPlatform(VideoDecoder.NONE).getExtras().findPointerSpeed();

        Assertions.assertEquals(isWindows(), speed != null);

        if (speed != null) {
            int current = speed.readSpeed();

            Assertions.assertTrue(current == -1 || current >= SystemPointerSpeed.MINIMUM_SPEED && current <= SystemPointerSpeed.MAXIMUM_SPEED,
                                  "speed " + current);
        }
    }

    @Test
    void tick_clock_counts_forward_in_milliseconds() {
        HostTickClock clock = new LwjglPlatform(VideoDecoder.NONE).getTickClock();
        int first = clock.readTicks();
        int second = clock.readTicks();

        Assertions.assertTrue(Integer.toUnsignedLong(second - first) <= CLOCK_TOLERANCE_MILLISECONDS);
        Assertions.assertEquals(isWindows(), clock instanceof WindowsHostTickClock);
    }

    @Test
    void video_decoder_is_the_given_one() {
        Assertions.assertSame(VideoDecoder.NONE, new LwjglPlatform(VideoDecoder.NONE).getVideoDecoder());
    }
}
