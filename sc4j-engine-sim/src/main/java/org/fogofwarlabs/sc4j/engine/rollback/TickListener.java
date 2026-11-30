package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Observes the ticks a session runs, for the presentation that derives effects from the simulation ({@link TickEffects}): every run
 * of a tick, the first one and every run again after a rollback, and every restore of the game to an earlier tick.
 * <p>
 * Determinism contract: a listener only reads the game; it changes neither the game nor the commands.
 */
public interface TickListener {
    /**
     * Called after a tick ran, for the first time or again after a rollback.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    void onTick(@NotNull Game game, int tick);

    /**
     * Called after the game was restored to its state before a tick, which runs next: state derived from the later ticks is stale.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     * @implSpec Does nothing.
     */
    default void onRestore(@NotNull Game game, int tick) {
    }
}
