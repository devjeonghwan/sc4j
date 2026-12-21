package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Identifies one kind of simulation event: its name, its event class and whether it is a pre-event or a post-event. The event class declares its
 * type as a constant {@code TYPE}; a mod declares the types of its own events the same way. Types compare by identity.
 * <p>
 * The interface of the publishing system says which events it publishes, so a replacement system publishes the same ones.
 *
 * @param <E> the event class
 */
public final class EventType<E extends GameEvent> {
    /**
     * Creates an {@link EventType} instance of a pre-event ({@link PreEvent}).
     *
     * @param <E>        the event class
     * @param name       the name, {@code <publishing system>.<what is decided>}, for diagnostics
     * @param eventClass the event class
     * @param factory    creates the reused event objects of a channel
     * @return the created {@link EventType} instance
     */
    public static <E extends PreEvent> @NotNull EventType<E> pre(@NotNull String name, @NotNull Class<E> eventClass,
                                                                 @NotNull Supplier<? extends E> factory) {
        return new EventType<>(name, eventClass, factory, true);
    }

    /**
     * Creates an {@link EventType} instance of a post-event ({@link PostEvent}).
     *
     * @param <E>        the event class
     * @param name       the name, {@code <publishing system>.<what happened>}, for diagnostics
     * @param eventClass the event class
     * @param factory    creates the reused event objects of a channel
     * @return the created {@link EventType} instance
     */
    public static <E extends PostEvent> @NotNull EventType<E> post(@NotNull String name, @NotNull Class<E> eventClass,
                                                                   @NotNull Supplier<? extends E> factory) {
        return new EventType<>(name, eventClass, factory, false);
    }

    private final @NotNull String name;
    private final @NotNull Class<E> eventClass;
    private final @NotNull Supplier<? extends E> factory;
    private final boolean pre;

    private EventType(@NotNull String name, @NotNull Class<E> eventClass, @NotNull Supplier<? extends E> factory, boolean pre) {
        this.name       = name;
        this.eventClass = eventClass;
        this.factory    = factory;
        this.pre        = pre;
    }

    /**
     * @return the name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the event class
     */
    public @NotNull Class<E> getEventClass() {
        return this.eventClass;
    }

    /**
     * @return {@code true} if the events of the type are pre-events, {@code false} if they are post-events
     */
    public boolean isPre() {
        return this.pre;
    }


    /**
     * Creates an event object of the type.
     *
     * @return the created event
     * @throws IllegalStateException if the factory creates an object of another class
     */
    @NotNull E createEvent() {
        E event = this.factory.get();

        if (!this.eventClass.isInstance(event)) {
            throw Exceptions.newIllegalStateException("The factory of the event type {0} created a {1}.", this.name, event.getClass().getName());
        }

        return event;
    }

    /**
     * @return the name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
