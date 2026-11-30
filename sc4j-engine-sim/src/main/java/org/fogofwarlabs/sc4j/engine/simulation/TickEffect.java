package org.fogofwarlabs.sc4j.engine.simulation;

/**
 * Represents one effect of a tick that a client shows or plays (a sound, a message, a ping, a camera move), as a {@link TickEffects}
 * journal plays it and cancels it when a rollback removes it again.
 */
public interface TickEffect {
    /**
     * Plays the effect.
     */
    void play();

    /**
     * Cancels the effect after a rollback removed it from its tick, where it can still be taken back (a long sound that still plays).
     *
     * @implSpec Does nothing: an effect that is over cannot be taken back.
     */
    default void cancel() {
    }
}
