package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Observes the game loops a session runs, for the presentation that derives effects from the simulation ({@link FrameEffects}): every run
 * of a loop, the first one and every run again after a rollback, and every restore of the game to an earlier loop.
 * <p>
 * Determinism contract: a listener only reads the game; it changes neither the game nor the commands.
 */
public interface FrameListener {
    /**
     * Called after a game loop ran, for the first time or again after a rollback.
     *
     * @param game the game in its state after the loop
     * @param loop the game loop, {@code 0} for the first
     */
    void onFrame(@NotNull Game game, int loop);

    /**
     * Called after the game was restored to its state before a game loop, which runs next: state derived from the later loops is stale.
     *
     * @param game the game in its restored state
     * @param loop the game loop that runs next
     * @implSpec Does nothing.
     */
    default void onRestore(@NotNull Game game, int loop) {
    }
}
