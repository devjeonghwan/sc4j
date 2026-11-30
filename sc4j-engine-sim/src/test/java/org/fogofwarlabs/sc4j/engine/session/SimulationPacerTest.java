package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a {@link SimulationPacer} runs the ticks due at its current tick rate times its speed, that the tick rate changes at run time
 * without a burst, and that a paused pacer runs no tick.
 */
final class SimulationPacerTest {
    private static final int NOMINAL_MILLISECONDS = 50;
    private static final int FAST_MILLISECONDS = 20;
    private static final int SLOW_MILLISECONDS = 84;
    private static final int ELAPSED_MILLISECONDS = 100;
    private static final int DOUBLE_SPEED = 2;

    @Test
    void the_tick_rate_may_change_at_run_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS));

        Assertions.assertEquals(ELAPSED_MILLISECONDS / NOMINAL_MILLISECONDS, pacer.update(ELAPSED_MILLISECONDS, () -> true));

        pacer.setTickRate(TickRate.ofMilliseconds(FAST_MILLISECONDS));

        Assertions.assertEquals(TickRate.ofMilliseconds(FAST_MILLISECONDS), pacer.getTickRate());
        Assertions.assertEquals(ELAPSED_MILLISECONDS / FAST_MILLISECONDS, pacer.update(ELAPSED_MILLISECONDS, () -> true));

        pacer.setSpeed(DOUBLE_SPEED);
        pacer.setTickRate(TickRate.ofMilliseconds(SLOW_MILLISECONDS));

        Assertions.assertEquals(DOUBLE_SPEED * ELAPSED_MILLISECONDS / SLOW_MILLISECONDS, pacer.update(ELAPSED_MILLISECONDS, () -> true),
                                "the speed multiplies the current tick rate");
    }

    @Test
    void a_shorter_tick_rate_keeps_at_most_one_tick_of_pending_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS));

        Assertions.assertEquals(0, pacer.update(NOMINAL_MILLISECONDS - 1, () -> true));

        pacer.setTickRate(TickRate.ofMilliseconds(FAST_MILLISECONDS));

        Assertions.assertEquals(1, pacer.update(0, () -> true), "the pending time is limited to one new tick duration");

        pacer.setPaused(true);

        Assertions.assertEquals(0, pacer.update(ELAPSED_MILLISECONDS, () -> true));
    }
}
