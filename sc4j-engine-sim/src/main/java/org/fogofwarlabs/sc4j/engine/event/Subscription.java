package org.fogofwarlabs.sc4j.engine.event;

/**
 * Controls the registration of one listener ({@link EventBus#addListener}). Whether the listener is enabled or removed is game state: it is part
 * of the state hash and the snapshot, so a restore brings it back. Changing it is a simulation step, made by deterministic simulation code such as
 * a tick phase, a command or another listener.
 * <p>
 * A listener registered by a method reference is removed through its subscription, as another evaluation of the same reference is another
 * object ({@link EventBus#removeListener}).
 */
public interface Subscription extends AutoCloseable {
    /**
     * @return {@code true} if the listener is called, {@code false} if it is disabled or removed
     */
    boolean isEnabled();

    /**
     * Sets whether the listener is called. A dispatch that runs keeps the listeners it started with; the change applies from the next publish.
     *
     * @param enabled whether the listener is called
     * @throws IllegalStateException if the subscription is closed
     */
    void setEnabled(boolean enabled);

    /**
     * Removes the listener for good. Closing a closed subscription changes nothing.
     */
    @Override
    void close();
}
