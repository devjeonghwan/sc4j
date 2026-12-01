package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Image;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Sprite;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Holds the complete simulation state of one game between two ticks: the values every {@link SnapshotContributor} of the game wrote, in the
 * order of {@link Game#writeSnapshot}, with the tick and the state hash of the tick when it was captured. {@link #restore} reads it into another
 * game created from the same definition and setup, which then runs every later tick as the captured game would have; a save game and a
 * replay seek are built on it.
 * <p>
 * Wire form ({@link #write}, big-endian): the tick (four bytes), the state hash (eight bytes), the length of the values (four bytes) and the
 * values ({@link StateSnapshotWriter}). A snapshot is immutable.
 */
public final class StateSnapshot {
    /**
     * Captures the state of a game between two ticks.
     *
     * @param game the game
     * @return the created {@link StateSnapshot} instance
     * @throws IllegalStateException if a system of the game contributes to the state hash but writes no snapshot
     */
    public static @NotNull StateSnapshot capture(@NotNull Game game) {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.reset(game.getContent().getDefinition());
        game.writeSnapshot(writer);

        return new StateSnapshot(game.getClock().getTick(), game.computeStateHash(), writer.toByteArray());
    }

    /**
     * Reads the wire form of a snapshot ({@link #write}).
     *
     * @param input the input
     * @return the created {@link StateSnapshot} instance
     * @throws IOException if the input ends early or the length is invalid
     */
    public static @NotNull StateSnapshot read(@NotNull DataInputStream input) throws IOException {
        int tick = input.readInt();
        long stateHash = input.readLong();
        int length = input.readInt();

        if (length < 0 || length > input.available()) {
            throw Exceptions.newIOException("Invalid state snapshot length {0}; {1} bytes follow.", length, input.available());
        }

        byte[] values = new byte[length];

        input.readFully(values);

        return new StateSnapshot(tick, stateHash, values);
    }

    /**
     * Reads the values of a snapshot into a game and checks the restored state hash.
     *
     * @param game      the game
     * @param values    the array that holds the values from index {@code 0}
     * @param length    the number of bytes of the values
     * @param stateHash the state hash of the captured game
     * @throws IOException if the values do not fit the game or the restored game does not reach the captured state hash
     */
    static void restore(@NotNull Game game, byte @NotNull [] values, int length, long stateHash) throws IOException {
        List<Player> players = new ArrayList<>(game.getPlayerCount());
        Map<Class<?>, EntityPool<?>> pools = Map.of(Unit.class, game.getUnits(), Sprite.class, game.getSprites(), Image.class, game.getImages(),
                                                     Projectile.class, game.getProjectiles());

        for (int index = 0; index < game.getPlayerCount(); index++) {
            players.add(game.getPlayer(index));
        }

        StateSnapshotReader reader = new StateSnapshotReader(game.getContent().getDefinition(), players, pools, values, length);

        game.readSnapshot(reader);

        if (!reader.isFinished()) {
            throw Exceptions.newIOException("The state snapshot holds values the game does not read.");
        }

        long restoredHash = game.computeStateHash();

        if (restoredHash != stateHash) {
            throw Exceptions.newIOException("The restored game has the state hash {0}, the snapshot {1}.",
                                            Long.toHexString(restoredHash), Long.toHexString(stateHash));
        }
    }


    private final int tick;
    private final long stateHash;
    private final byte @NotNull [] values;

    StateSnapshot(int tick, long stateHash, byte @NotNull [] values) {
        this.tick      = tick;
        this.stateHash = stateHash;
        this.values    = values;
    }

    /**
     * @return the tick of the captured game: the next tick it runs, paused ticks counted
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the state hash of the captured game, which a restored game reaches
     */
    public long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return the number of bytes of the values
     */
    public int getSize() {
        return this.values.length;
    }


    /**
     * Restores the snapshot into a game created from the definition and the setup of the captured game, replacing its state. Afterwards the
     * game's state hash is the captured one.
     * <p>
     * The values do not fit the game when a part has another size, a reference is unknown or values are left over. A failed restore leaves the
     * game in a partly restored state; the caller discards it.
     *
     * @param game the game
     * @throws IOException           if the values do not fit the game or the restored game does not reach the captured state hash
     * @throws IllegalStateException if a system of the game contributes to the state hash but reads no snapshot
     */
    public void restore(@NotNull Game game) throws IOException {
        restore(game, this.values, this.values.length, this.stateHash);
    }

    /**
     * Writes the wire form of the snapshot.
     *
     * @param output the output
     * @throws IOException if the output fails
     */
    public void write(@NotNull DataOutputStream output) throws IOException {
        output.writeInt(this.tick);
        output.writeLong(this.stateHash);
        output.writeInt(this.values.length);
        output.write(this.values);
    }
}
