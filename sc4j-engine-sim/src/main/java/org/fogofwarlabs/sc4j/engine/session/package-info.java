/**
 * Defines the headless game session and the shared parts of the network sessions.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.session.GameSession} holds one game this machine runs (local, replay or network) with its simulation,
 * tick driver, local player and command sink. The {@link org.fogofwarlabs.sc4j.engine.session.SessionFactory} creates sessions, the
 * {@link org.fogofwarlabs.sc4j.engine.session.SimulationPacer} paces their ticks in real time, and a
 * {@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer} plays, pauses, speeds and seeks a replay. A
 * {@link org.fogofwarlabs.sc4j.engine.session.SimulationWatchdog} reports a tick that does not return. A
 * {@link org.fogofwarlabs.sc4j.engine.session.TickWatch} requests the end of a tick that exceeds the
 * {@link org.fogofwarlabs.sc4j.engine.session.TickTimeLimit} of a {@link org.fogofwarlabs.sc4j.engine.session.SimulationControl}.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.session.SimulationControl} holds the shown game and the client time, runs a requested number of ticks
 * ({@link org.fogofwarlabs.sc4j.engine.session.SimulationAdvance}) and reports how each shown game ended
 * ({@link org.fogofwarlabs.sc4j.engine.session.SimulationEnd}). The code that runs a game shows it through the
 * {@link org.fogofwarlabs.sc4j.engine.session.GameStage} that the control implements.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.session.NetworkSession} runs one machine's part of a network game under its
 * {@link org.fogofwarlabs.sc4j.engine.session.SessionRules} and reports its {@link org.fogofwarlabs.sc4j.engine.session.SessionStatus}. The
 * engine's sessions share the participants ({@link org.fogofwarlabs.sc4j.engine.session.SessionRoster}), the state hash exchange
 * ({@link org.fogofwarlabs.sc4j.engine.session.HashExchange}) and the departures ({@link org.fogofwarlabs.sc4j.engine.session.DepartureLog}).
 * A tick-stamped session runs over a {@link org.fogofwarlabs.sc4j.engine.session.TickInputTransport}.
 */
package org.fogofwarlabs.sc4j.engine.session;
