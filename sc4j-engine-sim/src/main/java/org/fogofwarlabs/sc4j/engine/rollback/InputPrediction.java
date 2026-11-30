package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.lockstep.CommandTurn;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Predicts the input of a remote participant for a tick whose input did not arrive yet, so that a rollback session runs the tick at
 * once: the default {@link #NO_COMMANDS} predicts that the participant gave no command. A prediction that turns out wrong costs a rollback,
 * never a wrong result: the session runs the tick again with the input that arrived.
 * <p>
 * Determinism contract: a prediction only decides what the local machine shows until the input arrives; it depends on nothing but its
 * arguments and never changes the game.
 */
@FunctionalInterface
public interface InputPrediction {
    /**
     * Predicts that the participant gave no command.
     */
    @NotNull InputPrediction NO_COMMANDS = (peer, player, tick, latest) -> CommandTurn.createEmpty(peer, player);

    /**
     * Predicts the input of a participant for a tick.
     *
     * @param peer   the participant
     * @param player the player the participant plays, or {@code null} for an observer, whose inputs carry no command
     * @param tick   the tick
     * @param latest the participant's latest input that arrived, or {@code null} if none arrived yet
     * @return the predicted input
     */
    @NotNull CommandTurn predict(@NotNull LockstepPeer peer, @Nullable Player player, int tick, @Nullable CommandTurn latest);
}
