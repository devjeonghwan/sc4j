package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the rings of a {@link SplashProfile}: the share of the first ring that reaches a distance, nothing beyond the last ring, and the ring order.
 */
final class SplashProfileTest {
    private static final int INNER_RADIUS = 6;
    private static final int OUTER_RADIUS = 18;
    private static final int INNER_PERCENT = 100;
    private static final int OUTER_PERCENT = 25;

    @Test
    void get_percent_at_should_take_the_first_ring_that_reaches_the_distance() {
        SplashProfile splash = new SplashProfile.Builder().addRing(INNER_RADIUS, INNER_PERCENT).addRing(OUTER_RADIUS, OUTER_PERCENT).build();

        Assertions.assertEquals(2, splash.getRingCount());
        Assertions.assertEquals(OUTER_RADIUS, splash.getOuterRadius());
        Assertions.assertEquals(INNER_PERCENT, splash.getPercentAt(0));
        Assertions.assertEquals(INNER_PERCENT, splash.getPercentAt((long) INNER_RADIUS * INNER_RADIUS));
        Assertions.assertEquals(OUTER_PERCENT, splash.getPercentAt((long) INNER_RADIUS * INNER_RADIUS + 1));
        Assertions.assertEquals(OUTER_PERCENT, splash.getPercentAt((long) OUTER_RADIUS * OUTER_RADIUS));
        Assertions.assertEquals(0, splash.getPercentAt((long) OUTER_RADIUS * OUTER_RADIUS + 1));
    }

    @Test
    void builder_should_keep_rings_ordered_and_build_none_without_rings() {
        SplashProfile.Builder builder = new SplashProfile.Builder().addRing(OUTER_RADIUS, OUTER_PERCENT);

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addRing(INNER_RADIUS, INNER_PERCENT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addRing(OUTER_RADIUS, INNER_PERCENT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addRing(OUTER_RADIUS + 1, -1));
        Assertions.assertSame(SplashProfile.NONE, new SplashProfile.Builder().build());
        Assertions.assertTrue(SplashProfile.NONE.isEmpty());
        Assertions.assertEquals(0, SplashProfile.NONE.getPercentAt(0));
    }
}
