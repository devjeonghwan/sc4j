package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Counts the ticks of a game and holds whether it is paused.
 * <p>
 * Two counters:
 * <ul>
 *     <li>{@link #getTick()} counts every tick, paused ticks included. Between ticks it is the number of the next tick,
 *     {@code 0} before the first; during a tick it is the number of the running tick. Sessions, timelines, replays and
 *     the state hash of a tick use it.</li>
 *     <li>{@link #getGameTime()} counts the ticks that advanced the game. Between ticks it is the number of advanced
 *     ticks; during an advancing tick it includes the running one, {@code 1} for the first. Game rules read it.</li>
 * </ul>
 * Both counters and the paused flag are part of the state hash and the state snapshot.
 */
public final class GameClock implements StateHashContributor, SnapshotContributor {
    private int tick;
    private int gameTime;
    private boolean paused;

    /**
     * Creates a {@link GameClock} instance before the first tick, not paused.
     */
    public GameClock() {
        this.tick     = 0;
        this.gameTime = 0;
        this.paused   = false;
    }

    /**
     * @return the tick number, paused ticks included: between ticks the number of the next tick, during a tick the number of the
     *         running tick
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the game time in ticks: the ticks that advanced the game, including the running one
     */
    public int getGameTime() {
        return this.gameTime;
    }

    /**
     * @return {@code true} if the next ticks do not advance the game, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Sets whether the next ticks advance the game. A command or a phase that runs while paused sets it; it takes effect
     * at the next tick.
     *
     * @param paused whether the next ticks do not advance the game
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }


    /**
     * Advances the game time at the start of a tick that advances the game.
     */
    void advanceGameTime() {
        this.gameTime++;
    }

    /**
     * Advances the tick number at the end of a tick.
     */
    void endTick() {
        this.tick++;
    }

    /**
     * Mixes this part of the simulation state into the hash: the tick number, the game time and the paused flag.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        hash.mix(this.tick);
        hash.mix(this.gameTime);
        hash.mixBoolean(this.paused);
    }

    /**
     * Writes this part of the simulation state: the tick number, the game time and the paused flag.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.tick);
        writer.writeInt(this.gameTime);
        writer.writeBoolean(this.paused);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.tick     = reader.readInt();
        this.gameTime = reader.readInt();
        this.paused   = reader.readBoolean();
    }
}
