package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Runs one machine's part of an engine network game: the turn-based {@link LockstepSession} or the tick-stamped
 * {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}. A session is bound to this machine's game when it is created and runs the
 * game's {@link Simulation} with every participant's commands as its inputs, as its {@link SimulationDriver}. A client drives either the same
 * way: it submits the local player's commands to {@link #getOutgoingSink()} and calls {@link #runTick} at its game speed. The waiting state
 * ({@link #getWaitingPeers()}) and the drop of the overdue participants ({@link #dropWaitingPeers()}) feed the client's waiting dialog.
 * <p>
 * Determinism contract: every machine runs the same commands at the same tick, in the transport's execution order of the participants
 * and each participant's submission order.
 */
public interface NetworkSession extends SimulationDriver {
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
     * Leaves the session through its transport.
     *
     * @param reason the departure reason, the session's own code
     */
    void leave(int reason);

    /**
     * Drops the overdue participants on a person's request.
     */
    void dropWaitingPeers();
}
