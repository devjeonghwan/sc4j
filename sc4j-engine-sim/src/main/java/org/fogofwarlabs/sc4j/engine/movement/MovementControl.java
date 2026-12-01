package org.fogofwarlabs.sc4j.engine.movement;

/**
 * Says what controls the speed of a moving object in the motion model ({@link MotionModel#updateSpeed}).
 */
public enum MovementControl {
    /**
     * The object accelerates, brakes and turns by its motion profile.
     */
    MOTION_PROFILE,
    /**
     * The object moves by its motion profile but stops at once at its destination.
     */
    INSTANT_STOP,
    /**
     * The speed of the object comes from its walking animation (its next speed).
     */
    ANIMATION
}
