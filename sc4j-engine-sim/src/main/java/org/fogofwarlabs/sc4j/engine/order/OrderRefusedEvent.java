package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells that an order was not given to a unit: the validator refused an issued order, a listener of {@link OrderIssuingEvent} refused it, or no
 * queued order was left ({@link ActionVerdict#QUEUE_FULL}); the unit's orders stay as they were. A preview publishes no event. An order behavior
 * also tells it for the current order that it finds cannot be carried out, such as a build order whose site does not take the building, before
 * the order ends.
 */
public final class OrderRefusedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<OrderRefusedEvent> TYPE = EventType.post("orders.order-refused", OrderRefusedEvent.class,
                                                                                    OrderRefusedEvent::new);

    private @Nullable Unit unit;

    private @Nullable OrderType orderType;
    private final @NotNull MutableOrderTarget target;
    private boolean queued;

    private @Nullable ActionVerdict refusal;

    /**
     * Creates an {@link OrderRefusedEvent} instance that is not filled.
     */
    private OrderRefusedEvent() {
        this.unit = null;

        this.orderType = null;
        this.target    = new MutableOrderTarget();
        this.queued    = false;

        this.refusal = null;
    }

    /**
     * @return the unit that did not take the order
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
     * @return the order type of the refused order
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull OrderType getOrderType() {
        OrderType filled = this.orderType;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return what the refused order was aimed at, with its operand
     */
    public @NotNull OrderTarget getTarget() {
        return this.target;
    }

    /**
     * @return {@code true} if the refused order would have been appended after the unit's orders, {@code false} if it would have replaced them
     */
    public boolean isQueued() {
        return this.queued;
    }

    /**
     * @return why the order was refused
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull ActionVerdict getRefusal() {
        ActionVerdict filled = this.refusal;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param unit      the unit that did not take the order
     * @param orderType the order type
     * @param target    what the order was aimed at, with its operand; the event keeps a copy
     * @param queued    whether the order would have been appended after the unit's orders instead of replacing them
     * @param refusal   why the order was refused
     * @throws IllegalArgumentException if the verdict allows the order
     * @throws IllegalStateException    if the event is not prepared or already published
     */
    public void set(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued, @NotNull ActionVerdict refusal) {
        this.checkFilling();

        if (refusal.isAllowed()) {
            throw Exceptions.newIllegalArgumentException("The verdict {0} refuses nothing.", refusal);
        }

        this.unit = unit;

        this.orderType = orderType;
        this.queued    = queued;

        this.target.set(target);

        this.refusal = refusal;
    }
}
