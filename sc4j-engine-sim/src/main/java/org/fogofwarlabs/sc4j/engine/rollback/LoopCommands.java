package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the commands of a game loop of a {@link RollbackTimeline}: the timeline asks for them at every run of the loop, the first one and every
 * run again after a rewind. The owner of the timeline implements it, for example over the inputs of a network session or over a replay.
 * <p>
 * Determinism contract: the commands of a loop depend only on the loop and on the game in its state before the loop; a change of them goes
 * through {@link RollbackTimeline#setCommands}.
 */
public interface LoopCommands {
    /**
     * Called before every run of the loop, before the timeline captures the loop's snapshot: the owner may complete the commands here, for
     * example with predicted inputs.
     *
     * @param game the game in its state before the loop
     * @param loop the game loop
     * @implSpec Does nothing.
     */
    default void prepareRun(@NotNull Game game, int loop) {
    }

    /**
     * Hands over the commands of the loop at its command point, in their order.
     *
     * @param game the game in its state before the loop's commands
     * @param loop the game loop
     * @param sink the sink of the commands
     */
    void submitCommands(@NotNull Game game, int loop, @NotNull CommandSink sink);
}
