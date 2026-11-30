package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.controller.ControllerSource;
import org.fogofwarlabs.sc4j.engine.controller.PlayerController;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.TickCommands;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Plays an {@link EngineReplay} back: the {@link ControllerSource#REPLAY} controller of a replay session (the client's
 * {@code GameSessionFactory#createReplay}) of a game created from the replay's setup. Each tick it hands over the recorded commands of
 * that tick, every player's, in their recorded order, and compares the game's state hash with the tick's checkpoint, if the recording took
 * one; a mismatch is counted and reported to its {@link CheckpointMismatchListener}. After the last recorded tick it hands over nothing.
 * <p>
 * The controller is the first controller of its session, so the checkpoints are compared where the recorder took them, at the command point
 * before any command of the tick. One controller plays one game; {@link EngineReplay#createController} creates one per playback, from
 * the first tick or, for a seek, from the tick of a restored state snapshot.
 * <p>
 * As {@link TickCommands} the controller hands over the commands of any tick of the replay, for a replay seek through a
 * {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackTimeline}: it runs every tick the first time with the timeline and the ticks it runs
 * again after a rewind. A checkpoint is compared once, at the first run of its tick.
 * <p>
 * Determinism contract: what the controller hands over at a tick depends only on the replay.
 */
public final class ReplayController implements PlayerController, TickCommands {
    private static <C> void submit(@NotNull CommandType<C> type, @NotNull CommandInput input, @NotNull Player player,
                                   @NotNull CommandSink sink) throws IOException {
        sink.submit(player, type, type.read(input));
    }


    private final @NotNull List<@NotNull RecordedCommand> commands;
    private final @NotNull List<@NotNull StateCheckpoint> checkpoints;
    private final int tickCount;
    private final @Nullable CheckpointMismatchListener listener;

    private final @NotNull CommandInput input;
    private int tick;
    private int comparedTicks;
    private int nextCommand;
    private int nextCheckpoint;
    private int mismatchCount;

    /**
     * Creates a {@link ReplayController} instance at a tick of the replay: the first command and checkpoint it hands over or compares are
     * the first ones of that tick or later.
     *
     * @param replay    the replay
     * @param listener  the receiver of the checkpoint mismatches, or {@code null} to only count them
     * @param startTick the tick to start at, {@code 0} up to the replay's tick count
     */
    ReplayController(@NotNull EngineReplay replay, @Nullable CheckpointMismatchListener listener, int startTick) {
        this.commands    = replay.getCommands();
        this.checkpoints = replay.getCheckpoints();
        this.tickCount   = replay.getTickCount();
        this.listener    = listener;

        this.input          = new CommandInput();
        this.tick           = 0;
        this.comparedTicks  = startTick;
        this.nextCommand    = 0;
        this.nextCheckpoint = 0;
        this.mismatchCount  = 0;

        this.moveTo(startTick);
    }

    /**
     * @return where the commands of this controller come from: {@link ControllerSource#REPLAY}, the recorded game
     */
    @Override
    public @NotNull ControllerSource getSource() {
        return ControllerSource.REPLAY;
    }

    /**
     * @return the ticks played back so far, the start tick of a seek included
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return {@code true} if every recorded tick was played back, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.tick >= this.tickCount;
    }

    /**
     * @return the checkpoints the replayed game did not reach so far
     */
    public int getMismatchCount() {
        return this.mismatchCount;
    }


    /**
     * Hands over the commands due at the tick about to run, in their order: the recorded commands of the current tick, after the tick's
     * checkpoint, if any, was compared with the game's state hash.
     *
     * @param game the game
     * @param sink the sink of the commands
     * @throws IndexOutOfBoundsException if a recorded player is not a player of the game
     */
    @Override
    public void collectCommands(@NotNull Game game, @NotNull CommandSink sink) {
        this.collectTick(game, this.tick, sink);
    }

    /**
     * Hands over the commands of a tick of the replay at its command point, in their recorded order, after the tick's checkpoint, if any,
     * was compared with the game's state hash at the first run of the tick. The playback continues at the next tick.
     *
     * @param game the game in its state before the tick's commands
     * @param tick the tick, {@code 0} or later; a tick after the replay's last one has no command
     * @param sink the sink of the commands
     * @throws IndexOutOfBoundsException if a recorded player is not a player of the game
     */
    @Override
    public void submitCommands(@NotNull Game game, int tick, @NotNull CommandSink sink) {
        this.collectTick(game, tick, sink);
    }

    private void collectTick(@NotNull Game game, int tick, @NotNull CommandSink sink) {
        if (tick != this.tick) {
            this.moveTo(tick);
        }

        while (this.nextCheckpoint < this.checkpoints.size() && this.checkpoints.get(this.nextCheckpoint).getTick() == tick) {
            StateCheckpoint checkpoint = this.checkpoints.get(this.nextCheckpoint++);

            if (tick >= this.comparedTicks) {
                this.checkCheckpoint(game, checkpoint);
            }
        }

        this.comparedTicks = Math.max(this.comparedTicks, tick + 1);

        while (this.nextCommand < this.commands.size() && this.commands.get(this.nextCommand).getTick() == tick) {
            RecordedCommand command = this.commands.get(this.nextCommand++);
            byte[] payload = command.getPayload();

            try {
                submit(command.getType(), this.input.reset(payload, 0, payload.length), game.getPlayer(command.getPlayerIndex()), sink);
            } catch (IOException exception) {
                // The format read every payload with its type when it read the replay.
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        this.tick = tick + 1;
    }

    /**
     * Moves the playback to a tick: the next command and checkpoint are the first ones of that tick or later.
     */
    private void moveTo(int tick) {
        if (tick < this.tick) {
            this.nextCommand    = 0;
            this.nextCheckpoint = 0;
        }

        while (this.nextCommand < this.commands.size() && this.commands.get(this.nextCommand).getTick() < tick) {
            this.nextCommand++;
        }

        while (this.nextCheckpoint < this.checkpoints.size() && this.checkpoints.get(this.nextCheckpoint).getTick() < tick) {
            this.nextCheckpoint++;
        }

        this.tick = tick;
    }

    private void checkCheckpoint(@NotNull Game game, @NotNull StateCheckpoint checkpoint) {
        long localHash = game.computeStateHash();

        if (localHash == checkpoint.getStateHash()) {
            return;
        }

        this.mismatchCount++;

        CheckpointMismatchListener mismatchListener = this.listener;

        if (mismatchListener != null) {
            mismatchListener.onCheckpointMismatch(checkpoint.getTick(), checkpoint.getStateHash(), localHash, this.mismatchCount);
        }
    }
}
