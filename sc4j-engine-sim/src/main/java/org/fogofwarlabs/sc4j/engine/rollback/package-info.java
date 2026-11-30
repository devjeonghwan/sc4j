/**
 * Defines the network-free rollback core and the tick-stamped network session built on it. A
 * {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackTimeline} runs a game's ticks through the game's
 * {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation} with each tick's {@link org.fogofwarlabs.sc4j.engine.simulation.TickInputs},
 * captures state snapshots before the ticks whose inputs may still change, rewinds to a tick, runs the ticks after replaced inputs again within
 * a budget and releases what confirmed ticks no longer need; a replay seek uses it alone. The tick-stamped network session
 * ({@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}), next to the turn-based {@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession},
 * drives a timeline: every participant sends one input per tick over a {@link org.fogofwarlabs.sc4j.engine.lockstep.TickInputTransport} and
 * chooses its own input delay and mode ({@link org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy}, by default
 * {@link org.fogofwarlabs.sc4j.engine.rollback.AdaptiveDelayPolicy} from the measured {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackCosts})
 * within the room's {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSettings}: it waits for missing inputs (delay mode) or predicts them
 * ({@link org.fogofwarlabs.sc4j.engine.rollback.InputPrediction}) and rolls back on a wrong prediction (rollback mode). Both give the same
 * confirmed game. The effects of the ticks that may run again go through the simulation's
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickEffects} journal, fed by its {@link org.fogofwarlabs.sc4j.engine.simulation.TickListener}s.
 */
package org.fogofwarlabs.sc4j.engine.rollback;
