package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.command.CommandRecorder;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.controller.ControllerCommandSource;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.lockstep.NetworkSession;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.FrameEffects;
import org.fogofwarlabs.sc4j.engine.rollback.FrameListener;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one game a client runs, as a {@link GameSessionFactory} creates it: the game, the read-only {@link GameView} the client draws from,
 * the local player and the {@link CommandSink} the client's commands go to (a local queue, the mod's own turn buffer or the network session's
 * outgoing turns), or no sink for a replay. The session's {@link ControllerCommandSource} is the one path of the commands into the game; its
 * {@link CommandPoint} says who applies it. With {@link CommandPoint#FRAME_RUNNER} the client advances the game with {@link #runFrame} at the
 * game speed it chooses, and a network game over an engine {@link NetworkSession} runs a frame only once the session lets it (the turns of a
 * {@link LockstepSession} arrived, or a {@link RollbackSession} confirmed or predicted the loop's inputs); with {@link CommandPoint#MOD_LOOP}
 * the mod's own game loop applies the source and runs the frames.
 * <p>
 * The effects the client derives from the simulation (sounds, messages, pings) go through the session's {@link FrameEffects} journal
 * ({@link #getFrameEffects()}), fed by a {@link FrameListener} ({@link #setFrameListener}) that hears every game loop the game runs: a rollback
 * session runs loops again, and the journal plays each effect once and cancels the ones a loop run again no longer has.
 */
public final class GameSession {
    /**
     * Says where a session's commands come from.
     */
    public enum Kind {
        /**
         * A game on this machine: the local player's commands and the computer players' decisions.
         */
        LOCAL,
        /**
         * A recorded game: every command comes from the replay; there is no local player.
         */
        REPLAY,
        /**
         * A network game: every player's commands, the local player's included, arrive with the turns of the network session.
         */
        NETWORK
    }

    private final @NotNull Kind kind;
    private final @NotNull Game game;
    private final @Nullable Player localPlayer;
    private final @NotNull GameView view;
    private final @NotNull CommandPoint commandPoint;
    private final @NotNull ControllerCommandSource commandSource;
    private final @Nullable CommandSink commandSink;
    private final @Nullable NetworkSession networkSession;
    private final @NotNull FrameEffects frameEffects;

    private @Nullable FrameListener frameListener;
    private int loop;

    /**
     * Creates a {@link GameSession} instance.
     *
     * @param kind            where the session's commands come from
     * @param game            the game, whose frame runner already has the session's command source if the frame runner applies it
     * @param localPlayer     the player of the person at this machine, or {@code null} for a session without local player
     * @param view            the read-only view of the game
     * @param commandPoint    who applies the session's commands
     * @param commandSource   the game's command source over the session's controllers
     * @param commandSink     the sink of the local player's commands, or {@code null} for a session without local player
     * @param networkSession  the engine network session the frames wait for, or {@code null} for a session without one
     */
    GameSession(@NotNull Kind kind,
                @NotNull Game game,
                @Nullable Player localPlayer,
                @NotNull GameView view,
                @NotNull CommandPoint commandPoint,
                @NotNull ControllerCommandSource commandSource,
                @Nullable CommandSink commandSink,
                @Nullable NetworkSession networkSession) {
        this.kind           = kind;
        this.game           = game;
        this.localPlayer    = localPlayer;
        this.view           = view;
        this.commandPoint   = commandPoint;
        this.commandSource  = commandSource;
        this.commandSink    = commandSink;
        this.networkSession = networkSession;
        this.frameEffects   = networkSession instanceof RollbackSession rollback ? rollback.getEffects() : new FrameEffects();

        this.frameListener = null;
        this.loop          = 0;
    }

    /**
     * @return where the session's commands come from
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the game; client code reads it only through {@link #getView} and changes it only through commands
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the read-only view of the game
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * @return the player this client plays, or {@code null} for a replay and an observer
     */
    public @Nullable Player getLocalPlayer() {
        return this.localPlayer;
    }

    /**
     * @return who applies the session's commands: the game's frame runner or the mod's own game loop
     */
    public @NotNull CommandPoint getCommandPoint() {
        return this.commandPoint;
    }

    /**
     * Returns the game's command source over the session's controllers, the one path of the commands into the game. A replay recorder of the
     * game is set on it ({@link ControllerCommandSource#setRecorder}) before the first frame.
     *
     * @return the command source
     */
    public @NotNull ControllerCommandSource getCommandSource() {
        return this.commandSource;
    }

    /**
     * @return the sink of the local player's commands, or {@code null} for a replay
     */
    public @Nullable CommandSink getCommandSink() {
        return this.commandSink;
    }

    /**
     * @return the engine network session of a network game (its waiting state and departures), or {@code null} for a session without one
     */
    public @Nullable NetworkSession getNetworkSession() {
        return this.networkSession;
    }

    /**
     * @return the journal of the effects the client derives from the simulation: the rollback session's, or one that confirms each loop after
     *         it ran
     */
    public @NotNull FrameEffects getFrameEffects() {
        return this.frameEffects;
    }

    /**
     * Sets the listener of the game loops the game runs, which derives the effects of each loop: the rollback session calls it for every run of
     * a loop and every restore, the session itself after every frame of {@link #runFrame}.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setFrameListener(@Nullable FrameListener listener) {
        if (this.networkSession instanceof RollbackSession rollback) {
            rollback.setFrameListener(listener);
        }

        this.frameListener = listener;
    }

    /**
     * Sets the recorder of the commands of every loop the game runs for good, for example a replay recorder, before the first loop: on the
     * command source ({@link ControllerCommandSource#setRecorder}), or on a rollback session, which records each loop once it is confirmed.
     *
     * @param recorder the recorder, or {@code null} to record nothing
     */
    public void setRecorder(@Nullable CommandRecorder recorder) {
        if (this.networkSession instanceof RollbackSession rollback) {
            rollback.setRecorder(recorder);
        } else {
            this.commandSource.setRecorder(recorder);
        }
    }


    /**
     * Runs one frame of the game if it may run: the frame runner applies the due commands and runs the frame's phases. A session with a
     * network session lets it run the frame ({@link NetworkSession#runFrame}), which runs nothing while it waits for a participant. Without a
     * rollback session, the frame listener hears the frame and the effect journal confirms it.
     *
     * @return {@code true} if a new frame ran, {@code false} otherwise (the network session waits)
     * @throws IllegalStateException if the mod's own game loop runs the session's frames ({@link CommandPoint#MOD_LOOP})
     */
    public boolean runFrame() {
        if (this.commandPoint != CommandPoint.FRAME_RUNNER) {
            throw Exceptions.newIllegalStateException("The own game loop of the mod runs the frames of this session ({0}).", this.commandPoint);
        }

        NetworkSession network = this.networkSession;

        if (network instanceof RollbackSession) {
            return network.runFrame(this.game);
        }

        if (network != null) {
            if (!network.runFrame(this.game)) {
                return false;
            }
        } else {
            this.game.getFrameRunner().runFrame();
        }

        FrameListener listener = this.frameListener;
        int ran = this.loop++;

        if (listener != null) {
            listener.onFrame(this.game, ran);
        }

        this.frameEffects.endFrame(ran);
        this.frameEffects.confirm(this.loop);

        return true;
    }
}
