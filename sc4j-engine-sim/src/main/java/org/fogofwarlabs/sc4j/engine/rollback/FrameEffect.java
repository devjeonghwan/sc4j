package org.fogofwarlabs.sc4j.engine.rollback;

/**
 * Represents one effect of a game loop that a client shows or plays (a sound, a message, a ping, a camera move), as a {@link FrameEffects}
 * journal plays it and cancels it when a rollback removes it again.
 */
public interface FrameEffect {
    /**
     * Plays the effect.
     */
    void play();

    /**
     * Cancels the effect after a rollback removed it from its game loop, where it can still be taken back (a long sound that still plays).
     *
     * @implSpec Does nothing: an effect that is over cannot be taken back.
     */
    default void cancel() {
    }
}
