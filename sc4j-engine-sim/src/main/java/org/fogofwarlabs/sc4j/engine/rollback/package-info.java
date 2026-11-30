/**
 * Defines the frame-stamped network session ({@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}) next to the turn-based
 * {@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession}: every participant sends one input per game loop over a
 * {@link org.fogofwarlabs.sc4j.engine.lockstep.FrameInputTransport} and chooses its own input delay and mode
 * ({@link org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy}, by default {@link org.fogofwarlabs.sc4j.engine.rollback.AdaptiveDelayPolicy}
 * from the measured {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackCosts}) within the room's
 * {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSettings}: it waits for missing inputs (delay mode) or predicts them
 * ({@link org.fogofwarlabs.sc4j.engine.rollback.InputPrediction}) and rolls back on a wrong prediction (rollback mode). Both give the same
 * confirmed game. The effects of the game loops that may run again go through a
 * {@link org.fogofwarlabs.sc4j.engine.rollback.FrameEffects} journal, fed by a {@link org.fogofwarlabs.sc4j.engine.rollback.FrameListener}.
 */
package org.fogofwarlabs.sc4j.engine.rollback;
