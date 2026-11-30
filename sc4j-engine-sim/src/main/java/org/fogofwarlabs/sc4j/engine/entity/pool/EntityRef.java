package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names one entity of a pool as it was when the reference was made: its slot and the slot's generation. A reference kept after the entity
 * was freed, or after its slot was reused, resolves to nothing ({@link EntityPool#resolve}). References compare by value; the entity type is
 * a compile-time tag.
 * <p>
 * Commands, events and other APIs that outlive a tick name entities by reference. The {@code int} form ({@link #encode()},
 * {@link #decode(int)}) is the wire and storage encoding of the codecs and reference columns: the low {@code 16} bits hold the slot index
 * and the high {@code 16} bits the generation; {@link #NONE} encodes no reference.
 *
 * @param <E> the entity type
 */
public final class EntityRef<E extends Entity> {
    /**
     * The encoded value of no reference; slot indices start at {@code 1}.
     */
    public static final int NONE = 0;

    /**
     * The number of low bits of an encoded reference that hold the slot index.
     */
    static final int INDEX_BITS = 16;
    /**
     * The mask of the slot index bits of an encoded reference.
     */
    static final int INDEX_MASK = 0xFFFF;
    /**
     * The mask of a generation, which an encoded reference holds in its high bits.
     */
    static final int GENERATION_MASK = 0xFFFF;

    /**
     * Decodes a reference from its {@code int} form.
     *
     * @param <E>     the entity type
     * @param encoded the encoded reference, {@link #NONE} for none
     * @return the reference, or {@code null} for {@link #NONE}
     */
    public static <E extends Entity> @Nullable EntityRef<E> decode(int encoded) {
        return encoded == NONE ? null : new EntityRef<>(encoded & INDEX_MASK, encoded >>> INDEX_BITS);
    }

    /**
     * Encodes an optional reference in its {@code int} form.
     *
     * @param reference the reference, or {@code null} for none
     * @return the encoded reference, {@link #NONE} for none
     */
    public static int encode(@Nullable EntityRef<?> reference) {
        return reference != null ? reference.encode() : NONE;
    }

    static int encode(int slotIndex, int generation) {
        return slotIndex | (generation << INDEX_BITS);
    }


    private final int slotIndex;
    private final int generation;

    /**
     * Creates an {@link EntityRef} instance.
     *
     * @param slotIndex  the slot index, {@code 1} up to {@link EntityPool#MAXIMUM_CAPACITY}
     * @param generation the generation of the slot, kept to {@code 16} bits
     */
    EntityRef(int slotIndex, int generation) {
        this.slotIndex  = slotIndex;
        this.generation = generation & GENERATION_MASK;
    }

    /**
     * @return the slot index of the entity
     */
    public int getSlotIndex() {
        return this.slotIndex;
    }

    /**
     * @return the generation of the slot when the reference was made
     */
    public int getGeneration() {
        return this.generation;
    }


    /**
     * @return the {@code int} form of the reference
     */
    public int encode() {
        return encode(this.slotIndex, this.generation);
    }

    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is a reference to the same slot and generation, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof EntityRef<?> reference && this.slotIndex == reference.slotIndex && this.generation == reference.generation;
    }

    /**
     * @return the {@code int} form of the reference
     */
    @Override
    public int hashCode() {
        return this.encode();
    }

    /**
     * @return the slot index and generation, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "#" + this.slotIndex + "/" + this.generation;
    }
}
