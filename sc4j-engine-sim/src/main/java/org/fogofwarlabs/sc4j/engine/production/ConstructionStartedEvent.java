package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a builder placed a building on its site and its construction started; the building is under construction.
 */
public final class ConstructionStartedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ConstructionStartedEvent> TYPE = EventType.post("construction.started", ConstructionStartedEvent.class,
                                                                                           ConstructionStartedEvent::new);

    private @Nullable Unit builder;
    private @Nullable Unit building;

    /**
     * Creates a {@link ConstructionStartedEvent} instance that is not filled.
     */
    private ConstructionStartedEvent() {
        this.builder  = null;
        this.building = null;
    }

    /**
     * @return the unit that placed the building
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getBuilder() {
        Unit filled = this.builder;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the placed building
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
     * @param builder  the unit that placed the building
     * @param building the placed building
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit builder, @NotNull Unit building) {
        this.checkFilling();

        this.builder  = builder;
        this.building = building;
    }
}
