package org.fogofwarlabs.sc4j.engine.rollback;

/**
 * Names how a machine of a tick-stamped network game treats a tick whose remote inputs did not arrive yet ({@link RollbackSession}).
 */
public enum InputMode {
    /**
     * The machine waits until every input of the tick arrived, as in classic lockstep; its input delay covers the network latency.
     */
    DELAY,
    /**
     * The machine predicts the missing inputs and runs the tick; an arrived input that differs from its prediction rolls the game back to the
     * tick and runs it again.
     */
    ROLLBACK
}
