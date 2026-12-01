package org.fogofwarlabs.sc4j.engine.entity;

/**
 * Names where a unit is in its life ({@link Unit#getLifecycleState()}); the unit lifecycle of the game
 * ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle}) moves a unit from one state to the next.
 */
public enum UnitLifecycleState {
    /**
     * The unit was spawned and is not complete yet: it counts towards its owner's units but neither as completed nor towards the capacity it
     * provides.
     */
    SPAWNED,
    /**
     * The unit is a building under construction: like {@link #SPAWNED}, and it neither produces nor researches until it is complete.
     */
    UNDER_CONSTRUCTION,
    /**
     * The unit is complete: it counts as completed and provides its capacity.
     */
    COMPLETE,
    /**
     * The unit is not in the game: its slot is free, never used or freed by a removal.
     */
    REMOVED
}
