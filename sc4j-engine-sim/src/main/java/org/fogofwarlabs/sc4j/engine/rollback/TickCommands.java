package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the commands of a tick of a {@link RollbackTimeline}: the timeline asks for them at every run of the tick, the first one and every
 * run again after a rewind. The owner of the timeline implements it, for example over the inputs of a network session or over a replay.
 * <p>
 * Determinism contract: the commands of a tick depend only on the tick and on the game in its state before the tick; a change of them goes
 * through {@link RollbackTimeline#setCommands}.
 */
public interface TickCommands {
    /**
     * Called before every run of the tick, before the timeline captures the tick's snapshot: the owner may complete the commands here, for
     * example with predicted inputs.
     *
     * @param game the game in its state before the tick
     * @param tick the tick
     * @implSpec Does nothing.
     */
    default void prepareRun(@NotNull Game game, int tick) {
    }

    /**
     * Hands over the commands of the tick at its command point, in their order.
     *
     * @param game the game in its state before the tick's commands
     * @param tick the tick
     * @param sink the sink of the commands
     */
    void submitCommands(@NotNull Game game, int tick, @NotNull CommandSink sink);
}
