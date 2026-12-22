package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces a unit in the game with a new type ({@link UnitLifecycle#setType}), for example one that morphs into another, or one that moves to
 * or from no type: the new type ({@link Unit#getType()}) is {@code null} for no type.
 */
public final class UnitTypeChangedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitTypeChangedEvent> TYPE = EventType.post("lifecycle.type-changed", UnitTypeChangedEvent.class,
                                                                                       UnitTypeChangedEvent::new);

    private @Nullable Unit unit;
    private @Nullable UnitType previousType;

    /**
     * Creates a {@link UnitTypeChangedEvent} instance that is not filled.
     */
    private UnitTypeChangedEvent() {
        this.unit         = null;
        this.previousType = null;
    }

    /**
     * @return the unit with its new type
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
     * @return the type the unit had before, or {@code null} if it had none
     */
    public @Nullable UnitType getPreviousType() {
        return this.previousType;
    }


    /**
     * Fills the event.
     *
     * @param unit         the unit with its new type
     * @param previousType the type the unit had before, or {@code null} if it had none
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @Nullable UnitType previousType) {
        this.checkFilling();

        this.unit         = unit;
        this.previousType = previousType;
    }
}
