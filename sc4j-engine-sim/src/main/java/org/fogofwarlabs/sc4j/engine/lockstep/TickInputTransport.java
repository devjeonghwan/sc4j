package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Carries the tick-stamped inputs of a session between its participants: a {@link LockstepTransport} whose turn sequence number is the game
 * tick the turn runs on. Every participant sends one input per tick, in tick order without gap, so the {@code n}-th turn of a participant
 * is its input of tick {@code n}. The receive ({@link #receiveTurns()}) is the barrier of the confirmed ticks: it takes the next tick once the
 * input of every participant arrived, with the departures and the waiting state of {@link LockstepTransport}.
 * <p>
 * A rollback session also reads the inputs that arrived before their tick is confirmed ({@link #getHeldTurns}, {@link #peekTurn}) to correct
 * its predictions early, and balances its speed against the other participants: the transport carries the local tick
 * ({@link #setLocalTick}) to the others and reports theirs ({@link #getRemoteTick}, {@link #getRemoteAdvantage}) with the round trip time
 * ({@link #getRoundTripMillis}).
 * <p>
 * Determinism contract: the confirmed ticks are the same on every machine, with the same inputs in the same order (the transport's execution
 * order); the peeked inputs and the timing values depend on the network and only steer when a machine runs a tick, never what a confirmed tick
 * holds.
 */
public interface TickInputTransport extends LockstepTransport {
    /**
     * The value of a remote tick or round trip time that the transport does not know yet.
     */
    int UNKNOWN = -1;

    /**
     * @return every participant in execution order, the local one included
     */
    @NotNull List<@NotNull LockstepPeer> getPeers();

    /**
     * Returns how many inputs of a participant the transport holds without gap from its first one: the participant's inputs of the ticks
     * below the returned count arrived. A participant that departed holds no input past its last one.
     *
     * @param peer the participant
     * @return the count of the participant's inputs held without gap, the local participant's sent inputs for itself
     */
    int getHeldTurns(@NotNull LockstepPeer peer);

    /**
     * Returns a held input of a participant without taking it: the receive still takes it at its tick.
     *
     * @param peer the participant
     * @param tick the tick of the input
     * @return the input bytes, without copying, or {@code null} if the transport does not hold it (not arrived yet, or forgotten after its tick was confirmed)
     */
    byte @Nullable [] peekTurn(@NotNull LockstepPeer peer, int tick);

    /**
     * Sets the local tick the transport reports to the other participants with its next inputs.
     *
     * @param tick the next tick the local participant runs
     */
    void setLocalTick(int tick);

    /**
     * Returns the latest tick a participant reported.
     *
     * @param peer the participant
     * @return the participant's latest reported tick, or {@link #UNKNOWN} before its first report
     */
    int getRemoteTick(@NotNull LockstepPeer peer);

    /**
     * Returns how many ticks a participant reported to run ahead of the local participant, as it saw the local tick: its own loop less
     * the latest local tick it received.
     *
     * @param peer the participant
     * @return the participant's reported advantage in ticks, negative if it runs behind, {@code 0} before its first report
     */
    int getRemoteAdvantage(@NotNull LockstepPeer peer);

    /**
     * Returns the measured round trip time to a participant.
     *
     * @param peer the participant
     * @return the round trip time in milliseconds, {@link #UNKNOWN} before the first measurement
     */
    long getRoundTripMillis(@NotNull LockstepPeer peer);
}
