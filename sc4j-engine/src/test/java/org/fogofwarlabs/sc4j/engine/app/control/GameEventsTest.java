package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.WasmtimeTestResources;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * Tests the ends that {@link GameEvents} stores and describes.
 */
final class GameEventsTest {
    private static final int TICKS = 6;

    private final @NotNull SimulationControl simulation;
    private final @NotNull GameEvents events;

    GameEventsTest() {
        ScriptInspector inspector = new ScriptInspector("Test inspector", WasmtimeTestResources.getWork());

        this.simulation = new SimulationControl();
        this.events     = new GameEvents(this.simulation, new ControlConsole(inspector, WasmtimeTestResources.getWork()));

        this.simulation.addListener(this.events);
    }

    @Test
    void an_end_during_a_tick_has_the_tick_count_after_the_tick() {
        SimulationEnd end = new SimulationEnd.Builder("own").build();

        this.simulation.end(end);
        this.events.onTick(TICKS);

        Map<String, Object> described = GameEvents.describeEnd(end, TICKS);

        Assertions.assertEquals(described, this.events.describeLastEnd());

        this.simulation.end(new SimulationEnd.Builder("next").build());
        this.events.onTick(TICKS + 1);

        List<Map<String, Object>> pending = this.events.removePendingEnds();

        Assertions.assertEquals(2, pending.size());
        Assertions.assertEquals(described, pending.getFirst(), "a tick after the next end does not change the first one");
        Assertions.assertEquals(List.of(), this.events.removePendingEnds());
        Assertions.assertEquals(pending.getLast(), this.events.describeLastEnd());
    }
}
