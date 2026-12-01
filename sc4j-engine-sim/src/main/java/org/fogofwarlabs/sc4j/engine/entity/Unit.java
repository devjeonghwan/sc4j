package org.fogofwarlabs.sc4j.engine.entity;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the engine fields of a unit: its identity (the pool slot, {@link #getIndex()}, whose generation the pool keeps), its owner, its type with
 * the type's index in the content of its game, and its position ({@link PositionedEntity}). Whether the unit is alive is the allocation state of
 * its slot.
 * <p>
 * The owner and the type change only through the unit lifecycle of the game ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle}), so
 * the systems that count units by owner and type stay consistent; the setters are internal. Everything a system keeps per unit (motion, orders,
 * hit points, spatial index nodes, production, harvest) is in the columns the system declares for {@link #KIND}. A mod whose units need fields
 * of their own extends this class and sets its factory for {@link #KIND} in the game definition.
 */
public class Unit extends PositionedEntity {
    /**
     * The engine kind of the units: everything a player owns or that acts on the map, buildings and resources included.
     */
    public static final @NotNull EntityKind<Unit> KIND = new EntityKind<>("units", Unit::new);

    private @Nullable Player owner;
    private @Nullable UnitType type;
    private int typeIndex;

    /**
     * Creates a {@link Unit} instance for one pool slot, without owner and type at {@code (0, 0)}.
     *
     * @param index the slot index, {@code 1} up to the pool capacity
     */
    public Unit(int index) {
        super(index);

        this.owner     = null;
        this.type      = null;
        this.typeIndex = TypeRegistry.NO_INDEX;
    }

    /**
     * @return the owner, or {@code null} if no player owns the unit
     */
    public final @Nullable Player getOwner() {
        return this.owner;
    }

    /**
     * Sets the owner. Only the unit lifecycle calls this.
     *
     * @param owner the owner, or {@code null} if no player owns the unit
     */
    @ApiStatus.Internal
    public final void setOwner(@Nullable Player owner) {
        this.owner = owner;
    }

    /**
     * @return the unit type, or {@code null} before one is set
     */
    public final @Nullable UnitType getType() {
        return this.type;
    }

    /**
     * @return the index of the unit type in the unit type registry of the game's content, the row of the type in the unit type tables;
     *         {@link TypeRegistry#NO_INDEX} without a type
     */
    public final int getTypeIndex() {
        return this.typeIndex;
    }

    /**
     * Sets the unit type and its index. Only the unit lifecycle calls this.
     *
     * @param type      the unit type, registered in the game content, or {@code null} for none
     * @param typeIndex the index of the type in the unit type registry of the game's content, {@link TypeRegistry#NO_INDEX} for none
     */
    @ApiStatus.Internal
    public final void setType(@Nullable UnitType type, int typeIndex) {
        this.type      = type;
        this.typeIndex = typeIndex;
    }


    /**
     * Mixes this part of the simulation state into the hash: the position, the owner and the type ({@link ContentType#hashOf}).
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        super.contributeStateHash(hash);

        hash.mix(this.owner != null ? this.owner.getIndex() : -1);
        hash.mix(ContentType.hashOf(this.type));
    }

    /**
     * Writes this part of the simulation state: the position, the owner and the type index.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        super.writeSnapshot(writer);

        writer.writePlayer(this.owner);
        writer.writeType(this.type);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or names no player or type of the game
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        super.readSnapshot(reader);

        this.owner     = reader.readPlayer();
        this.type      = reader.readType(UnitType.KIND);
        this.typeIndex = reader.getTypes().requireIndex(this.type);
    }
}
