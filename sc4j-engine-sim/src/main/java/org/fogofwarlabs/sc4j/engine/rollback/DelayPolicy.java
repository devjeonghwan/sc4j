package org.fogofwarlabs.sc4j.engine.rollback;

import org.jetbrains.annotations.NotNull;

/**
 * Chooses the input delay and the mode of the local machine in a frame-stamped network game from what its session measured: the default is
 * {@link AdaptiveDelayPolicy}. The session asks the policy at every new game loop and clamps the delay to the room's maximum; a mode the room
 * does not allow is replaced by {@link InputMode#DELAY}.
 * <p>
 * Determinism contract: the choice only decides at which game loop a local command runs and whether this machine waits or predicts; every
 * machine runs the confirmed inputs the same way whatever each one chose.
 */
@FunctionalInterface
public interface DelayPolicy {
    /**
     * Chooses the delay and the mode for the local inputs from the given game loop on.
     *
     * @param loop     the game loop whose local input the session stamps next
     * @param costs    what the session measured
     * @param settings the room's rules
     * @param current  the current choice
     * @return the choice, {@code current} to keep it
     */
    @NotNull DelayChoice choose(int loop, @NotNull RollbackCosts costs, @NotNull RollbackSettings settings, @NotNull DelayChoice current);
}
