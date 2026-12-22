package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that the construction of a building completed; the building is complete.
 */
public final class ConstructionCompletedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ConstructionCompletedEvent> TYPE = EventType.post("construction.completed",
                                                                                             ConstructionCompletedEvent.class,
                                                                                             ConstructionCompletedEvent::new);

    private @Nullable Unit building;

    /**
     * Creates a {@link ConstructionCompletedEvent} instance that is not filled.
     */
    private ConstructionCompletedEvent() {
        this.building = null;
    }

    /**
     * @return the building
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getBuilding() {
        Unit filled = this.building;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param building the building
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit building) {
        this.checkFilling();

        this.building = building;
    }
}
