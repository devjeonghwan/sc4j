package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Applies the commands due at a tick: the only point where input from players, the network or a replay changes the
 * simulation.
 * <p>
 * Determinism contract: the tick runner calls {@link #applyCommands} once per tick, before the game time
 * advances and before any phase, inside the active random range. The source applies the due commands in their recorded
 * order; which commands are due depends only on the turn and command stream, never on a clock of this machine.
 */
@FunctionalInterface
public interface CommandSource {
    /**
     * Applies the commands due at the tick about to run.
     *
     * @param game the game
     */
    void applyCommands(@NotNull Game game);
}
