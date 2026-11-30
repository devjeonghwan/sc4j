package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.controller.ControllerSource;
import org.fogofwarlabs.sc4j.engine.controller.PlayerController;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.LoopCommands;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Plays an {@link EngineReplay} back: the {@link ControllerSource#REPLAY} controller of a replay session (the client's
 * {@code GameSessionFactory#createReplay}) of a game created from the replay's setup. Each game loop it hands over the recorded commands of
 * that loop, every player's, in their recorded order, and compares the game's state hash with the loop's checkpoint, if the recording took
 * one; a mismatch is counted and reported to its {@link CheckpointMismatchListener}. After the last recorded loop it hands over nothing.
 * <p>
 * The controller is the first controller of its session, so the checkpoints are compared where the recorder took them, at the command point
 * before any command of the loop. One controller plays one game; {@link EngineReplay#createController} creates one per playback, from
 * the first game loop or, for a seek, from the loop of a restored state snapshot.
 * <p>
 * As {@link LoopCommands} the controller hands over the commands of any game loop of the replay, for a replay seek through a
 * {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackTimeline}: it runs every loop the first time with the timeline and the loops it runs
 * again after a rewind. A checkpoint is compared once, at the first run of its loop.
 * <p>
 * Determinism contract: what the controller hands over at a game loop depends only on the replay.
 */
public final class ReplayController implements PlayerController, LoopCommands {
    private static <C> void submit(@NotNull CommandType<C> type, @NotNull CommandInput input, @NotNull Player player,
                                   @NotNull CommandSink sink) throws IOException {
        sink.submit(player, type, type.read(input));
    }


    private final @NotNull List<@NotNull RecordedCommand> commands;
    private final @NotNull List<@NotNull StateCheckpoint> checkpoints;
    private final long loopCount;
    private final @Nullable CheckpointMismatchListener listener;

    private final @NotNull CommandInput input;
    private long loop;
    private long comparedLoops;
    private int nextCommand;
    private int nextCheckpoint;
    private int mismatchCount;

    /**
     * Creates a {@link ReplayController} instance at a game loop of the replay: the first command and checkpoint it hands over or compares are
     * the first ones of that loop or later.
     *
     * @param replay    the replay
     * @param listener  the receiver of the checkpoint mismatches, or {@code null} to only count them
     * @param startLoop the game loop to start at, {@code 0} up to the replay's loop count
     */
    ReplayController(@NotNull EngineReplay replay, @Nullable CheckpointMismatchListener listener, long startLoop) {
        this.commands    = replay.getCommands();
        this.checkpoints = replay.getCheckpoints();
        this.loopCount   = replay.getLoopCount();
        this.listener    = listener;

        this.input          = new CommandInput();
        this.loop           = 0L;
        this.comparedLoops  = startLoop;
        this.nextCommand    = 0;
        this.nextCheckpoint = 0;
        this.mismatchCount  = 0;

        this.moveTo(startLoop);
    }

    /**
     * @return where the commands of this controller come from: {@link ControllerSource#REPLAY}, the recorded game
     */
    @Override
    public @NotNull ControllerSource getSource() {
        return ControllerSource.REPLAY;
    }

    /**
     * @return the game loops played back so far, the start loop of a seek included
     */
    public long getLoop() {
        return this.loop;
    }

    /**
     * @return {@code true} if every recorded game loop was played back, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.loop >= this.loopCount;
    }

    /**
     * @return the checkpoints the replayed game did not reach so far
     */
    public int getMismatchCount() {
        return this.mismatchCount;
    }


    /**
     * Hands over the commands due at the frame about to run, in their order: the recorded commands of the current game loop, after the loop's
     * checkpoint, if any, was compared with the game's state hash.
     *
     * @param game the game
     * @param sink the sink of the commands
     * @throws IndexOutOfBoundsException if a recorded player is not a player of the game
     */
    @Override
    public void collectCommands(@NotNull Game game, @NotNull CommandSink sink) {
        this.collectLoop(game, this.loop, sink);
    }

    /**
     * Hands over the commands of a game loop of the replay at its command point, in their recorded order, after the loop's checkpoint, if any,
     * was compared with the game's state hash at the first run of the loop. The playback continues at the next loop.
     *
     * @param game the game in its state before the loop's commands
     * @param loop the game loop, {@code 0} or later; a loop after the replay's last one has no command
     * @param sink the sink of the commands
     * @throws IndexOutOfBoundsException if a recorded player is not a player of the game
     */
    @Override
    public void submitCommands(@NotNull Game game, int loop, @NotNull CommandSink sink) {
        this.collectLoop(game, loop, sink);
    }

    private void collectLoop(@NotNull Game game, long loop, @NotNull CommandSink sink) {
        if (loop != this.loop) {
            this.moveTo(loop);
        }

        while (this.nextCheckpoint < this.checkpoints.size() && this.checkpoints.get(this.nextCheckpoint).getLoop() == loop) {
            StateCheckpoint checkpoint = this.checkpoints.get(this.nextCheckpoint++);

            if (loop >= this.comparedLoops) {
                this.checkCheckpoint(game, checkpoint);
            }
        }

        this.comparedLoops = Math.max(this.comparedLoops, loop + 1);

        while (this.nextCommand < this.commands.size() && this.commands.get(this.nextCommand).getLoop() == loop) {
            RecordedCommand command = this.commands.get(this.nextCommand++);
            byte[] payload = command.getPayload();

            try {
                submit(command.getType(), this.input.reset(payload, 0, payload.length), game.getPlayer(command.getPlayerIndex()), sink);
            } catch (IOException exception) {
                // The format read every payload with its type when it read the replay.
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        this.loop = loop + 1;
    }

    /**
     * Moves the playback to a game loop: the next command and checkpoint are the first ones of that loop or later.
     */
    private void moveTo(long loop) {
        if (loop < this.loop) {
            this.nextCommand    = 0;
            this.nextCheckpoint = 0;
        }

        while (this.nextCommand < this.commands.size() && this.commands.get(this.nextCommand).getLoop() < loop) {
            this.nextCommand++;
        }

        while (this.nextCheckpoint < this.checkpoints.size() && this.checkpoints.get(this.nextCheckpoint).getLoop() < loop) {
            this.nextCheckpoint++;
        }

        this.loop = loop;
    }

    private void checkCheckpoint(@NotNull Game game, @NotNull StateCheckpoint checkpoint) {
        long localHash = game.computeStateHash();

        if (localHash == checkpoint.getStateHash()) {
            return;
        }

        this.mismatchCount++;

        CheckpointMismatchListener mismatchListener = this.listener;

        if (mismatchListener != null) {
            mismatchListener.onCheckpointMismatch(checkpoint.getLoop(), checkpoint.getStateHash(), localHash, this.mismatchCount);
        }
    }
}
