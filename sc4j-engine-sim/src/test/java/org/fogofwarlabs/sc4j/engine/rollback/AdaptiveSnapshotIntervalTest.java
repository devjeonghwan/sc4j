package org.fogofwarlabs.sc4j.engine.rollback;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the snapshot interval that {@link AdaptiveSnapshotInterval} chooses from counted captures, restores and re-simulated ticks: a tick of
 * 42 ms, a tick's run of 7 ms and a restore of 7 ms, and the costs of a costly simulation and of a costly capture.
 */
final class AdaptiveSnapshotIntervalTest {
    private static final long TICK_NANOS = 42_000_000L;
    private static final long CAPTURE_NANOS = 5_000_000L;
    private static final long CHEAP_CAPTURE_NANOS = 100_000L;
    private static final long SIMULATION_NANOS = 7_000_000L;
    private static final long RESTORE_NANOS = 7_000_000L;
    private static final int WIDE_FRAME_PERCENT = 150;
    private static final int TICKS = 100;
    private static final int RESTORES = 5;

    /**
     * A tick of 20 ms with a simulation of 10.3 ms and a capture and restore of 3.8 ms each: a rollback frame of 17.9 ms with a snapshot before
     * every tick, of 28.2 ms every second tick.
     */
    private static final long SLOW_GAME_TICK_NANOS = 20_000_000L;
    private static final long SLOW_GAME_CAPTURE_NANOS = 3_786_435L;
    private static final long SLOW_GAME_SIMULATION_NANOS = 10_327_699L;
    /**
     * A tick of 12 ms with a simulation of 4.1 ms and a capture and restore of 9.5 ms each: no rollback frame fits, the tick work takes 13.6 ms
     * with a snapshot before every tick, 8.9 ms every second tick.
     */
    private static final long LARGE_GAME_TICK_NANOS = 12_000_000L;
    private static final long LARGE_GAME_CAPTURE_NANOS = 9_450_335L;
    private static final long LARGE_GAME_SIMULATION_NANOS = 4_145_353L;
    private static final long LARGE_GAME_SLOW_SIMULATION_NANOS = 13_000_000L;
    private static final int RARE_CAPTURES = 22;

    @Test
    void cheap_captures_keep_a_snapshot_before_every_tick() {
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval();

        chooser.count(TICKS, 4 * RESTORES, 12 * RESTORES);

        Assertions.assertEquals(1, chooser.chooseInterval(1, CHEAP_CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 1, TICK_NANOS));
    }

    @Test
    void costly_captures_take_the_interval_of_the_least_time_whose_rollback_frame_fits() {
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval();

        // A snapshot before each of 100 ticks of 5 ms and 5 rollbacks of one tick: the expected time is least at an interval of 5.
        chooser.count(TICKS, RESTORES, RESTORES);

        Assertions.assertEquals(3, chooser.chooseInterval(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 1, TICK_NANOS),
                                "the rollback frame of 4 takes 48.25 ms");

        chooser.setFramePercent(WIDE_FRAME_PERCENT);

        Assertions.assertEquals(5, chooser.chooseInterval(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 1, TICK_NANOS));

        chooser.setMaximumInterval(2);

        Assertions.assertEquals(2, chooser.chooseInterval(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 1, TICK_NANOS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> chooser.setMaximumInterval(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> chooser.setFramePercent(0));
    }

    @Test
    void without_a_fitting_rollback_frame_the_interval_of_the_shortest_frame_is_taken() {
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval();

        // Rollbacks of three ticks: 55 ms with a snapshot before every tick, 54.5 ms every second tick.
        chooser.count(TICKS, RESTORES, 3 * RESTORES);

        Assertions.assertEquals(2, chooser.chooseInterval(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 1, TICK_NANOS));
    }

    @Test
    void the_interval_changes_only_for_a_clearly_shorter_time_or_when_it_does_not_fit() {
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval();

        // The counts of the same ticks under an interval of 4: a quarter of the captures and half of 3 more ticks per rollback.
        chooser.count(TICKS / 4, RESTORES, 12);
        chooser.setFramePercent(WIDE_FRAME_PERCENT);

        Assertions.assertEquals(4, chooser.chooseInterval(4, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 1, TICK_NANOS),
                                "5 saves less than a tenth");

        chooser.setMaximumInterval(2);

        Assertions.assertEquals(2, chooser.chooseInterval(4, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 1, TICK_NANOS),
                                "the interval past the maximum goes");
    }

    @Test
    void without_a_fitting_rollback_frame_an_interval_whose_tick_work_fits_is_taken() {
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval();

        chooser.count(RARE_CAPTURES, 0, 0);

        Assertions.assertEquals(2, chooser.chooseInterval(1, LARGE_GAME_CAPTURE_NANOS, LARGE_GAME_SIMULATION_NANOS, LARGE_GAME_CAPTURE_NANOS, 0,
                                                          LARGE_GAME_TICK_NANOS),
                                "the rollback frame of 27.2 ms of the tick work of 8.9 ms against 23 ms of the tick work of 13.6 ms");
        Assertions.assertEquals(AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                chooser.chooseInterval(1, LARGE_GAME_CAPTURE_NANOS, LARGE_GAME_SLOW_SIMULATION_NANOS, LARGE_GAME_CAPTURE_NANOS, 0,
                                                       LARGE_GAME_TICK_NANOS),
                                "without a fitting tick work the least one");
    }

    @Test
    void an_interval_whose_rollback_frame_no_longer_fits_goes_without_captures_and_restores() {
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval();

        Assertions.assertEquals(1, chooser.chooseInterval(2, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_SIMULATION_NANOS, SLOW_GAME_CAPTURE_NANOS, 0,
                                                          SLOW_GAME_TICK_NANOS),
                                "nothing counted");

        chooser.count(0, 0, 0);

        Assertions.assertEquals(1, chooser.chooseInterval(2, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_SIMULATION_NANOS, SLOW_GAME_CAPTURE_NANOS, 0,
                                                          SLOW_GAME_TICK_NANOS),
                                "only confirmed ticks ran");
        Assertions.assertEquals(1, chooser.chooseInterval(1, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_SIMULATION_NANOS, SLOW_GAME_CAPTURE_NANOS, 0,
                                                          SLOW_GAME_TICK_NANOS));
    }

    @Test
    void without_captures_and_restores_a_fitting_interval_stays() {
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval();

        Assertions.assertEquals(3, chooser.chooseInterval(3, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 0, TICK_NANOS), "nothing counted");

        chooser.count(0, 0, 0);

        Assertions.assertEquals(3, chooser.chooseInterval(3, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS, 0, TICK_NANOS),
                                "only confirmed ticks ran");

        chooser.count(TICKS, 0, 0);

        Assertions.assertEquals(AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                chooser.chooseInterval(1, CAPTURE_NANOS, 1L, RESTORE_NANOS, 0, TICK_NANOS),
                                "captures without rollbacks take the longest interval");
    }
}
