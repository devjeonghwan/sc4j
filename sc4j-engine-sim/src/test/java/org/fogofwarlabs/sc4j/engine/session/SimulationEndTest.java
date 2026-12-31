package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Tests the reasons, messages and details of the {@link SimulationEnd}s that the factory methods create.
 */
final class SimulationEndTest {
    private static final int STALLED_TICK = 3;
    private static final long TICK_TIME_LIMIT = 200L;

    private static @NotNull TickTimeLimit createLimit() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build();

        return new TickTimeLimit(Game.create(new GameDefinition.Builder().build(), setup).getTickRunner(), TICK_TIME_LIMIT);
    }

    @Test
    void of_failure_should_use_the_message_of_the_failure_or_its_class_name() {
        SimulationEnd described = SimulationEnd.ofFailure(Exceptions.newIllegalStateException("The map is missing."));
        SimulationEnd unnamed = SimulationEnd.ofFailure(new StackOverflowError());

        Assertions.assertEquals(SimulationEnd.ERROR_REASON, described.getReason());
        Assertions.assertEquals("The map is missing.", described.getMessage());
        Assertions.assertEquals(StackOverflowError.class.getName(), unnamed.getMessage());
    }

    @Test
    void of_failure_should_have_the_stalled_reason_when_a_stalled_tick_caused_the_failure() {
        StalledTickException stalled = StalledTickException.create(STALLED_TICK);
        IllegalStateException failure = Exceptions.newIllegalStateException(stalled, "The game failed.");
        SimulationEnd limited = SimulationEnd.ofFailure(failure, createLimit());
        SimulationEnd unlimited = SimulationEnd.ofFailure(failure);

        Assertions.assertEquals(SimulationEnd.STALLED_REASON, limited.getReason());
        Assertions.assertEquals(stalled.getMessage(), limited.getMessage());
        Assertions.assertEquals(Map.of(SimulationEnd.MILLISECONDS_DETAIL, TICK_TIME_LIMIT), limited.getDetails());

        Assertions.assertEquals(SimulationEnd.STALLED_REASON, unlimited.getReason());
        Assertions.assertEquals(stalled.getMessage(), unlimited.getMessage());
        Assertions.assertEquals(Map.of(), unlimited.getDetails());
    }
}
