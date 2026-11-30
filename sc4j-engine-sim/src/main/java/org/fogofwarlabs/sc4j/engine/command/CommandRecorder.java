package org.fogofwarlabs.sc4j.engine.command;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Receives a copy of every command a game's command source applies, at the command point of each tick: a tee at the command source, for
 * example a replay recorder. The source calls {@link #startTick} at the command point of every tick, before the tick's first command,
 * then {@link #submit} for each command of the tick before it executes, in execution order. A rollback session records a tick once its
 * inputs are confirmed, which may be after the game ran past it: it calls {@link #startConfirmedTick} with the tick's state hash instead.
 * <p>
 * Determinism contract: a recorder only reads; it changes neither the game nor the commands, so a game runs the same with or without it.
 */
public interface CommandRecorder extends CommandSink {
    /**
     * Called at the command point of a tick, before the tick's commands.
     *
     * @param game the game, in its state after the previous tick
     */
    void startTick(@NotNull Game game);

    /**
     * Called in place of {@link #startTick} for a tick that the caller confirmed after the game ran past it (a rollback session): the
     * state hash of the game before the tick's commands is given instead of the game in that state.
     *
     * @param stateHash the state hash of the game in its state after the previous tick
     * @throws UnsupportedOperationException if the recorder records only ticks at the moment they run
     * @implSpec Throws {@link UnsupportedOperationException}.
     */
    default void startConfirmedTick(long stateHash) {
        throw Exceptions.newUnsupportedOperationException("{0} records only ticks at the moment they run.", this.getClass().getName());
    }
}
