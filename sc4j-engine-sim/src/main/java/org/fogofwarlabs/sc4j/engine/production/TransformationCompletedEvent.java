package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that the transformation of a unit completed, after the unit has the target type and runs no transformation.
 */
public final class TransformationCompletedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<TransformationCompletedEvent> TYPE = EventType.post("transformation.completed",
                                                                                               TransformationCompletedEvent.class,
                                                                                               TransformationCompletedEvent::new);

    private @Nullable Unit unit;
    private @Nullable UnitType previousType;
    private @Nullable Transformation transformation;

    /**
     * Creates a {@link TransformationCompletedEvent} instance that is not filled.
     */
    private TransformationCompletedEvent() {
        this.unit           = null;
        this.previousType   = null;
        this.transformation = null;
    }

    /**
     * @return the unit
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
     * @return the type the unit had before the transformation started
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull UnitType getPreviousType() {
        UnitType filled = this.previousType;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the transformation
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Transformation getTransformation() {
        Transformation filled = this.transformation;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param unit           the unit
     * @param previousType   the type the unit had before the transformation started
     * @param transformation the transformation
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @NotNull UnitType previousType, @NotNull Transformation transformation) {
        this.checkFilling();

        this.unit           = unit;
        this.previousType   = previousType;
        this.transformation = transformation;
    }
}
