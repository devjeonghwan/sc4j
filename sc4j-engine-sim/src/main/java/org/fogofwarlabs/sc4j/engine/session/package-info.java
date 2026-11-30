/**
 * Defines the headless game session: a {@link org.fogofwarlabs.sc4j.engine.session.GameSession} holds one game this machine runs (local,
 * replay or network) with its simulation, the driver of its ticks, the local player and the sink of the local player's commands; the
 * {@link org.fogofwarlabs.sc4j.engine.session.SessionFactory} creates it from a created game, and the
 * {@link org.fogofwarlabs.sc4j.engine.session.SimulationPacer} paces its ticks in real time at a speed. A client shows a session on top; a
 * headless run, a server or a test uses it alone.
 */
package org.fogofwarlabs.sc4j.engine.session;
