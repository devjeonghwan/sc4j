/**
 * Defines the lockstep core: the participants' peers of a session ({@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer}), the transport
 * of their turns with its all-turns barrier ({@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport}), the turn exchange that keeps the
 * latency's turns in transit ({@link org.fogofwarlabs.sc4j.engine.lockstep.TurnExchange}), desync detection
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.DesyncMonitor}, {@link org.fogofwarlabs.sc4j.engine.lockstep.StateHashCheck}), departures
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture}), the waiting state of the barrier
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.WaitingPeers}), the engine turn format
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.CommandTurn}, {@link org.fogofwarlabs.sc4j.engine.lockstep.CommandTurnWriter}) and the
 * in-memory transport. The turn-based {@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession} adds only turn batching
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule}) to the shared session parts of {@code org.fogofwarlabs.sc4j.engine.session}.
 * <p>
 * A mod with its own turn protocol uses the transport, the exchange and the monitor with its own turn format and sync check; the engine
 * session gives a mod without one a complete lockstep game.
 */
package org.fogofwarlabs.sc4j.engine.lockstep;
