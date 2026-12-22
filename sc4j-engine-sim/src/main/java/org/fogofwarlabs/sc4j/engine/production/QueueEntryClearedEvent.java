package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a queue slot of a producer became empty, for example because the unit of its entry was made and placed.
 */
public final class QueueEntryClearedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<QueueEntryClearedEvent> TYPE = EventType.post("production.entry-cleared", QueueEntryClearedEvent.class,
                                                                                         QueueEntryClearedEvent::new);

    private @Nullable Unit producer;
    private int slot;

    /**
     * Creates a {@link QueueEntryClearedEvent} instance that is not filled.
     */
    private QueueEntryClearedEvent() {
        this.producer = null;
        this.slot     = 0;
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
     * @return the emptied slot
     */
    public int getSlot() {
        return this.slot;
    }


    /**
     * Fills the event.
     *
     * @param producer the producing unit
     * @param slot     the emptied slot
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit producer, int slot) {
        this.checkFilling();

        this.producer = producer;
        this.slot     = slot;
    }
}
