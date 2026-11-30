package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the ticks of one game inside the engine tick skeleton (see the package description): sync hash point, random
 * range, command application point, game time, phases and tick number.
 * <p>
 * A tick whose command source or phase throws fails the game: the random generator becomes inactive, the exception
 * propagates and every later tick is refused, because the game state is then only partly updated.
 */
public final class TickRunner {
    private final @NotNull Game game;
    private final @NotNull TickPhaseList phases;

    private @Nullable CommandSource commandSource;
    private @Nullable SyncHashListener syncHashListener;
    private int syncHashInterval;
    private boolean failed;

    /**
     * Creates a {@link TickRunner} instance without command source and sync hash listener. The game creates its runner.
     *
     * @param game   the game
     * @param phases the phases of the game's ticks
     */
    public TickRunner(@NotNull Game game, @NotNull TickPhaseList phases) {
        this.game   = game;
        this.phases = phases;

        this.commandSource    = null;
        this.syncHashListener = null;
        this.syncHashInterval = 0;
        this.failed           = false;
    }

    /**
     * @return the phases of the game's ticks
     */
    public @NotNull TickPhaseList getPhases() {
        return this.phases;
    }

    /**
     * @return the source of the commands, or {@code null} if the game runs without commands
     */
    public @Nullable CommandSource getCommandSource() {
        return this.commandSource;
    }

    /**
     * Sets the source of the commands, for example the lockstep turn buffer or a replay.
     *
     * @param commandSource the source, or {@code null} to run without commands
     */
    public void setCommandSource(@Nullable CommandSource commandSource) {
        this.commandSource = commandSource;
    }

    /**
     * Sets the sync hash point: the listener receives the state hash of every tick after the first whose number is a multiple of the
     * interval, the hash between ticks before the tick's commands ({@link Game#computeStateHash()}).
     *
     * @param listener the listener, or {@code null} to compute no hash
     * @param interval the number of ticks between two hashes, at least {@code 1}
     * @throws IllegalArgumentException if the interval is lower than {@code 1}
     */
    public void setSyncHashListener(@Nullable SyncHashListener listener, int interval) {
        if (interval < 1) {
            throw Exceptions.newIllegalArgumentException("The sync hash interval must be at least 1: {0}", interval);
        }

        this.syncHashListener = listener;
        this.syncHashInterval = interval;
    }

    /**
     * @return {@code true} if a tick failed and the game can run no further tick, {@code false} otherwise
     */
    public boolean isFailed() {
        return this.failed;
    }


    /**
     * Runs one tick: reaches the sync hash point, activates the random generator, applies the due commands, advances the game time
     * and runs the running phases (or, while paused, only the phases that run while paused), advances the tick number and
     * deactivates the random generator.
     *
     * @throws IllegalStateException if an earlier tick failed
     */
    public void runTick() {
        this.requireUsable();

        DeterministicRandom random = this.game.getRandom();
        GameClock clock = this.game.getClock();
        SyncHashListener listener = this.syncHashListener;
        int tick = clock.getTick();
        boolean completed = false;

        if (listener != null && tick > 0 && tick % this.syncHashInterval == 0) {
            listener.onSyncHash(tick, this.game.computeStateHash());
        }

        random.setActive(true);

        try {
            CommandSource commands = this.commandSource;

            if (commands != null) {
                commands.applyCommands(this.game);
            }

            if (clock.isPaused()) {
                this.phases.runPaused(this.game);
            } else {
                clock.advanceGameTime();
                this.phases.runRunning(this.game);
            }

            clock.endTick();

            completed = true;
        } finally {
            random.setActive(false);

            if (!completed) {
                this.failed = true;
            }
        }
    }

    /**
     * Runs one setup tick: the setup phases inside an active random range, without commands, tick number, game time or
     * sync hash.
     *
     * @throws IllegalStateException if an earlier tick failed
     */
    public void runSetupTick() {
        this.requireUsable();

        DeterministicRandom random = this.game.getRandom();
        boolean completed = false;

        random.setActive(true);

        try {
            this.phases.runSetup(this.game);

            completed = true;
        } finally {
            random.setActive(false);

            if (!completed) {
                this.failed = true;
            }
        }
    }

    private void requireUsable() {
        if (this.failed) {
            throw Exceptions.newIllegalStateException("An earlier tick failed; the game cannot run further ticks.");
        }
    }
}
