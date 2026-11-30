package org.fogofwarlabs.sc4j.engine.net;

/**
 * Names how a {@link DatagramLockstepTransport} gets the local turns to the other participants despite lost datagrams.
 */
public enum TurnDelivery {
    /**
     * Each turn goes out once and again after the resend interval until the participant acknowledged it: the turns of a turn-based lockstep
     * session.
     */
    RESEND,
    /**
     * Each datagram repeats the oldest unacknowledged turns, up to the transport's redundancy window, with the sender's game loop and its
     * acknowledgement of the receiver's turns, so a lost datagram costs no resend wait: the frame-stamped inputs of a rollback session, one per
     * game loop. A datagram goes out again after the resend interval only while no new turn carries the unacknowledged ones.
     */
    REDUNDANT
}
