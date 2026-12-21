package org.fogofwarlabs.sc4j.engine.event;

/**
 * Holds an event that a system publishes after it decided, on every path that makes the change: a command, a trigger, a change method called by a
 * listener and a replacement system. The event is read-only for its listeners: its fill methods fail once it is published
 * ({@link #checkFilling()}).
 * <p>
 * A listener sees the decided state. A change it makes takes effect from the next step of the publishing routine; the publishing system reads no
 * stale local value after the publish. Any other use is the listener's own responsibility; the engine does not guard against it.
 * <p>
 * The name of a post-event class ends in the past participle of what happened ({@code UnitRemovedEvent}), the name of its type starts with the
 * publishing system ({@code lifecycle.unit-removed}).
 */
public abstract class PostEvent extends GameEvent {
    /**
     * Creates a {@link PostEvent} instance that is neither filled nor dispatched.
     */
    protected PostEvent() {
    }
}
