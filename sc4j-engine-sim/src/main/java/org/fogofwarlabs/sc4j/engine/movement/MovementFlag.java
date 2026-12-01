package org.fogofwarlabs.sc4j.engine.movement;

/**
 * Names one movement flag of a moving object that the motion model ({@link MotionModel}) reads and writes; a set of them is a
 * {@link MovementFlags} value.
 */
public enum MovementFlag {
    /**
     * Set with every new destination; cleared once the object faces the direction of its waypoint.
     */
    ORDERED,
    /**
     * The object is away from its destination and accelerating.
     */
    ACCELERATING,
    /**
     * The object is braking; cleared by a new destination.
     */
    BRAKING,
    /**
     * The object heads through a waypoint short of its destination without braking.
     */
    MOVING;

    /**
     * @return the bit of the flag in {@link MovementFlags#getBits()}
     */
    public int getMask() {
        return 1 << this.ordinal();
    }
}
