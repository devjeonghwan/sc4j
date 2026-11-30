package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.jetbrains.annotations.NotNull;

import java.util.function.LongSupplier;

/**
 * Receives a copy of every command a {@link Simulation} runs, once per tick, for example a replay recorder. The simulation calls
 * {@link #recordTick} at the command point of every tick it records, before the tick's first command, then {@link #submit} for each command of
 * the tick before it executes, in execution order. A driver whose ticks may run again with other commands (a rollback session) runs them
 * unrecorded and records each tick once its commands are final ({@link Simulation#recordTick}), with the hash of the tick's last run.
 * <p>
 * Determinism contract: a recorder only reads; it changes neither the game nor the commands, so a game runs the same with or without it.
 */
public interface TickRecorder extends CommandSink {
    /**
     * Called once per recorded tick, before the tick's commands.
     *
     * @param tick     the tick
     * @param tickHash supplies the state hash of the tick on demand: the game's state hash between ticks, before the tick's commands
     *                 ({@link Simulation#computeTickHash()})
     */
    void recordTick(int tick, @NotNull LongSupplier tickHash);
}
