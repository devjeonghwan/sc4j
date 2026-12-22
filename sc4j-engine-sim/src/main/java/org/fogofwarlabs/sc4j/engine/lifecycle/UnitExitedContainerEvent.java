package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells that a unit off the map came back onto it ({@link UnitLifecycle#exitContainer}). The unit is on the map ({@link Unit#isInWorld()}) at
 * the position it exited at and inside no container.
 */
public final class UnitExitedContainerEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitExitedContainerEvent> TYPE = EventType.post("lifecycle.unit-exited-container",
                                                                                           UnitExitedContainerEvent.class,
                                                                                           UnitExitedContainerEvent::new);

    private @Nullable Unit unit;
    private @Nullable Unit container;

    private UnitExitedContainerEvent() {
        this.unit      = null;
        this.container = null;
    }

    /**
     * @return the unit that came back onto the map
     * @throws IllegalStateException if the event was never filled
     */
    public @NotNull Unit getUnit() {
        Unit filled = this.unit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} holds no unit.", TYPE);
        }

        return filled;
    }

    /**
     * @return the container the unit exited, or {@code null} if it was off the map without one
     */
    public @Nullable Unit findContainer() {
        return this.container;
    }

    /**
     * Fills the event.
     *
     * @param unit      the unit that came back onto the map
     * @param container the container the unit exited, or {@code null} for none
     * @throws IllegalStateException if the event is not prepared or already published
     */
    public void set(@NotNull Unit unit, @Nullable Unit container) {
        this.checkFilling();

        this.unit      = unit;
        this.container = container;
    }
}
