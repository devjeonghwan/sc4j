package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.controller.PlayerController;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Runs one machine's part of an engine network game: the turn-based {@link LockstepSession} or the frame-stamped
 * {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}. A client drives either the same way: it submits the local player's commands to
 * {@link #getOutgoingSink()}, makes the session's {@link #getController()} the game's command source controller, {@link #attach}es the session
 * to the game and calls {@link #runFrame} at its game speed. The waiting state ({@link #getWaitingPeers()}) and the drop button
 * ({@link #dropWaitingPeers()}) feed the client's waiting dialog.
 * <p>
 * Determinism contract: every machine runs the same commands at the same game loop, in the transport's execution order of the participants
 * and each participant's submission order.
 */
public interface NetworkSession {
    /**
     * @return the local participant
     */
    @NotNull LockstepPeer getLocalPeer();

    /**
     * Returns the player a participant plays.
     *
     * @param peer the participant
     * @return the player of this machine's game the participant plays, or {@code null} for an observer or a peer number without entry
     */
    @Nullable Player getPlayer(@NotNull LockstepPeer peer);

    /**
     * @return the sink of the local player's commands: they go out with the next outgoing turn
     */
    @NotNull CommandSink getOutgoingSink();

    /**
     * @return the controller that hands over every participant's commands at the game loop they run, for the game's command source
     */
    @NotNull PlayerController getController();

    /**
     * @return the desync detection of the received state hashes
     */
    @NotNull DesyncMonitor getDesyncMonitor();

    /**
     * @return the departures the session took from its transport so far, in their order
     */
    @NotNull List<@NotNull PeerDeparture> getDepartures();

    /**
     * @return the transport's waiting state of the session, or {@code null} for a transport that never drops a participant
     */
    @Nullable WaitingPeers getWaitingPeers();


    /**
     * Attaches the session to this machine's game before its first game loop, for the session's state hashes.
     *
     * @param game the game of this machine
     */
    void attach(@NotNull Game game);

    /**
     * Runs the next game loop of the game if it may run now; the frame runner applies the commands through the session's controller.
     *
     * @param game the game of this machine
     * @return {@code true} if a new game loop ran, {@code false} otherwise (the session waits for a participant)
     */
    boolean runFrame(@NotNull Game game);

    /**
     * Leaves the session through its transport.
     *
     * @param reason the departure reason, the session's own code
     */
    void leave(int reason);

    /**
     * Drops the overdue participants on a person's request, the waiting dialog's drop button.
     */
    void dropWaitingPeers();
}
