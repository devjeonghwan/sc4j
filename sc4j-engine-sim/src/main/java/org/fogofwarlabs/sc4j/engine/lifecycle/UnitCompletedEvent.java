package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces a completed unit ({@link UnitLifecycle#complete}): it is {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#COMPLETE}.
 */
public final class UnitCompletedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitCompletedEvent> TYPE = EventType.post("lifecycle.unit-completed", UnitCompletedEvent.class,
                                                                                     UnitCompletedEvent::new);

    private @Nullable Unit unit;

    /**
     * Creates a {@link UnitCompletedEvent} instance that is not filled.
     */
    private UnitCompletedEvent() {
        this.unit = null;
    }

    /**
     * @return the completed unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getUnit() {
        Unit filled = this.unit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param unit the completed unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;
    }
}
