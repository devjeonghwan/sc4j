package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the reasons and messages of the {@link SimulationEnd}s that the factory methods create.
 */
final class SimulationEndTest {
    @Test
    void of_failure_should_use_the_message_of_the_failure_or_its_class_name() {
        SimulationEnd described = SimulationEnd.ofFailure(Exceptions.newIllegalStateException("The map is missing."));
        SimulationEnd unnamed = SimulationEnd.ofFailure(new StackOverflowError());

        Assertions.assertEquals(SimulationEnd.ERROR_REASON, described.getReason());
        Assertions.assertEquals("The map is missing.", described.getMessage());
        Assertions.assertEquals(StackOverflowError.class.getName(), unnamed.getMessage());
    }
}
