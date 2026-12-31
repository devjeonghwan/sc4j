package org.fogofwarlabs.sc4j.engine.session;

/**
 * Tells what became of the one tick a held {@link SimulationPacer} may run ({@link SimulationPacer#setHeld}, {@link SimulationPacer#grantTick}).
 */
public enum HeldTick {
    /**
     * No update came since the pacer is held, and no tick is granted. A pacer that is not held always tells this.
     */
    NONE,
    /**
     * An update came while no tick was granted.
     */
    WANTED,
    /**
     * A tick is granted and no update came for it yet.
     */
    GRANTED,
    /**
     * An update ran the granted tick.
     */
    RAN,
    /**
     * An update came for the granted tick, but the pacer was paused, or the tick did not run or failed. The grant is used up.
     */
    REFUSED
}
