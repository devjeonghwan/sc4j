/**
 * Defines the tick: the fixed simulation step and the parts of it the engine enforces.
 * <p>
 * A mod sets the ordered {@link org.fogofwarlabs.sc4j.engine.game.tick.TickPhase} list; the
 * {@link org.fogofwarlabs.sc4j.engine.game.tick.TickRunner} runs it inside the engine tick skeleton:
 * <ol>
 *     <li>The sync hash point: every {@code n}-th tick after the first starts with the state hash of the tick for the
 *     {@link org.fogofwarlabs.sc4j.engine.game.tick.SyncHashListener}.</li>
 *     <li>The random generator becomes active.</li>
 *     <li>The command application point: the {@link org.fogofwarlabs.sc4j.engine.game.tick.CommandSource} applies the
 *     commands due at this tick, the only external input of the simulation.</li>
 *     <li>If the game is not paused, the game time of the {@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock}
 *     advances and the running phases run in list order; if it is paused, only the phases that run while paused run.</li>
 *     <li>The tick number of the clock advances.</li>
 *     <li>The random generator becomes inactive, also when a phase throws.</li>
 * </ol>
 * The state hash of tick {@code n} is the game's state hash between ticks, before tick {@code n}'s commands, with the
 * clock at tick {@code n} ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeStateHash()}); the sync hash point, the
 * network sessions, the replay checkpoints and the state snapshots all use it. The random generator's active flag is not
 * part of it.
 * <p>
 * Setup ticks run the setup phases inside an active random range without commands, clock or hash, for worlds that
 * settle before the first tick.
 */
package org.fogofwarlabs.sc4j.engine.game.tick;
