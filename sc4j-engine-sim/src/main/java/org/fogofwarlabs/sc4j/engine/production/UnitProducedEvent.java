package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a producer made the unit of its front queue entry and placed it in the game, after the entry left the queue.
 */
public final class UnitProducedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitProducedEvent> TYPE = EventType.post("production.unit-produced", UnitProducedEvent.class,
                                                                                    UnitProducedEvent::new);

    private @Nullable Unit producer;
    private @Nullable Unit unit;

    /**
     * Creates a {@link UnitProducedEvent} instance that is not filled.
     */
    private UnitProducedEvent() {
        this.producer = null;
        this.unit     = null;
    }

    /**
     * @return the producing unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getProducer() {
        Unit filled = this.producer;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the made unit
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
     * @param producer the producing unit
     * @param unit     the made unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit producer, @NotNull Unit unit) {
        this.checkFilling();

        this.producer = producer;
        this.unit     = unit;
    }
}
