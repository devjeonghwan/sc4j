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
     * An attack animation is starting: the motion neither starts nor stops the walking animation, and an animation-controlled object does not
     * accelerate.
     */
    STARTING_ATTACK,
    /**
     * The object follows a path step.
     */
    MOVING,
    /**
     * The motion continues through the destination: the next order moves the object on, so it does not stop there.
     */
    PASSING_THROUGH,
    /**
     * The object brakes on its next path step.
     */
    BRAKE_ON_PATH_STEP;

    /**
     * @return the bit of the flag in {@link MovementFlags#getBits()}
     */
    public int getMask() {
        return 1 << this.ordinal();
    }
}
