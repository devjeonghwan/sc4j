package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces a complete unit that is under construction again ({@link UnitLifecycle#restartConstruction}), for example one that morphs into a
 * building: it is {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#UNDER_CONSTRUCTION} and no longer counts as completed nor
 * provides its capacity.
 */
public final class UnitConstructionRestartedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitConstructionRestartedEvent> TYPE = EventType.post("lifecycle.construction-restarted",
                                                                                                 UnitConstructionRestartedEvent.class,
                                                                                                 UnitConstructionRestartedEvent::new);

    private @Nullable Unit unit;

    /**
     * Creates a {@link UnitConstructionRestartedEvent} instance that is not filled.
     */
    private UnitConstructionRestartedEvent() {
        this.unit = null;
    }

    /**
     * @return the unit under construction again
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
     * @param unit the unit under construction again
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;
    }
}
