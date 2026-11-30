package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Records a running game for the engine replay format: the {@link TickRecorder} of the game's simulation
 * ({@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#setRecorder}), so it hears every tick once and every command the game runs, of every
 * input (the local person, the network turns, a mod's own stream), at the tick it runs. Computer players act in their system's phase and send
 * no command; a replay runs them again. Every {@link #getCheckpointInterval() checkpoint interval} ticks it also keeps the tick's state hash,
 * which a replay viewer compares with its own. {@link #createReplay()} gives the replay recorded so far; {@link EngineReplayFormat#write}
 * writes it.
 * <p>
 * The recorder is set on the simulation before the game's first tick and used on the game's thread. It encodes each command's payload when
 * the command runs, so a command object changed later does not change the recording.
 */
public final class ReplayRecorder implements TickRecorder {
    private final @NotNull SessionIdentity identity;
    private final @NotNull GameSetup setup;
    private final @NotNull HashSchedule checkpointSchedule;

    private final @NotNull CommandOutput payload;
    private final @NotNull List<@NotNull RecordedCommand> commands;
    private final @NotNull List<@NotNull StateCheckpoint> checkpoints;
    private int tickCount;

    /**
     * Creates a {@link ReplayRecorder} instance before the game's first tick. {@link EngineReplayFormat#createRecorder} creates it with the
     * format's identity.
     *
     * @param identity           the identity of the mod that records the game
     * @param setup              the setup the game was created from
     * @param checkpointInterval the ticks between two state hash checkpoints, {@code 0} for none
     * @throws IllegalArgumentException if the interval is negative
     */
    ReplayRecorder(@NotNull SessionIdentity identity, @NotNull GameSetup setup, int checkpointInterval) {
        if (checkpointInterval < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid replay checkpoint interval: {0}", checkpointInterval);
        }

        this.identity           = identity;
        this.setup              = setup;
        this.checkpointSchedule = checkpointInterval == 0 ? HashSchedule.NONE : HashSchedule.every(checkpointInterval);

        this.payload     = new CommandOutput();
        this.commands    = new ArrayList<>();
        this.checkpoints = new ArrayList<>();
        this.tickCount   = 0;
    }

    /**
     * @return the ticks between two state hash checkpoints, {@code 0} for none
     */
    public int getCheckpointInterval() {
        return this.checkpointSchedule.getInterval();
    }

    /**
     * @return the ticks recorded so far
     */
    public int getTickCount() {
        return this.tickCount;
    }


    /**
     * Called once per recorded tick, before the tick's commands: counts the tick and, at every checkpoint interval after the first tick, keeps
     * the state hash of the tick.
     *
     * @param tick     the tick, the next one the recorder has not recorded
     * @param tickHash supplies the state hash of the tick on demand
     * @throws IllegalStateException if the tick is not the next unrecorded one
     */
    @Override
    public void recordTick(int tick, @NotNull LongSupplier tickHash) {
        if (tick != this.tickCount) {
            throw Exceptions.newIllegalStateException("The replay recorder records tick {0} after {1} recorded ticks.", tick, this.tickCount);
        }

        if (this.checkpointSchedule.isHashTick(tick)) {
            this.checkpoints.add(new StateCheckpoint(tick, tickHash.getAsLong()));
        }

        this.tickCount++;
    }

    /**
     * Submits one command of a player: records it with the current tick and its encoded payload.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     * @throws IllegalStateException    if no tick started yet
     * @throws IllegalArgumentException if the player, the type id or the payload does not fit the replay format
     */
    @Override
    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
        if (this.tickCount == 0) {
            throw Exceptions.newIllegalStateException("A command of {0} is recorded before the first tick.", player);
        }

        if (player.getIndex() > EngineReplayFormat.MAXIMUM_PLAYER_INDEX || type.getId() > EngineReplayFormat.MAXIMUM_FIELD_VALUE) {
            throw Exceptions.newIllegalArgumentException("The command id {0} of {1} does not fit the replay format.", type.getId(), player);
        }

        this.payload.clear();
        type.write(command, this.payload);

        if (this.payload.getLength() > EngineReplayFormat.MAXIMUM_FIELD_VALUE) {
            throw Exceptions.newIllegalArgumentException("The payload of {0} bytes of command id {1} does not fit the replay format.",
                                                         this.payload.getLength(), type.getId());
        }

        this.commands.add(new RecordedCommand(this.tickCount - 1, player.getIndex(), type, this.payload.toByteArray()));
    }

    /**
     * Creates the replay of the game recorded so far: the commands and checkpoints of the ticks recorded until now.
     *
     * @return the created {@link EngineReplay} instance
     */
    public @NotNull EngineReplay createReplay() {
        return new EngineReplay(this.identity, this.setup, this.tickCount, this.commands, this.checkpoints);
    }
}
