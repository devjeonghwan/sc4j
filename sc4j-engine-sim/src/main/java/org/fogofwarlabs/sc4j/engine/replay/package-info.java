/**
 * Defines replay formats ({@link org.fogofwarlabs.sc4j.engine.replay.ReplayFormat}, the format of a mod's replay files) and the engine replay
 * format, the default of a mod without its own ({@link org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat}): a recorded game
 * ({@link org.fogofwarlabs.sc4j.engine.replay.EngineReplay}) with the identity of the recording mod, its setup, its commands and state hash
 * checkpoints; the recorder of the game's simulation ({@link org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder}), the tick inputs that play
 * a replay back ({@link org.fogofwarlabs.sc4j.engine.replay.ReplayController}) and the refusal of a replay of another session identity
 * ({@link org.fogofwarlabs.sc4j.engine.identity.SessionIdentityException}). A replay seek runs the replay's inputs through a
 * {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackTimeline}, which restores the nearest earlier snapshot and plays on from its tick, or
 * restores a {@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot} into a game that plays on with a controller from that tick
 * ({@link org.fogofwarlabs.sc4j.engine.replay.EngineReplay#createController(CheckpointMismatchListener, int)}).
 */
package org.fogofwarlabs.sc4j.engine.replay;
