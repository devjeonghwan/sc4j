package org.fogofwarlabs.sc4j.engine.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds a state hash with the hash of each of its parts, taken at the same state.
 * <p>
 * Each part hash is the hash of one contributor's values alone, from {@link StateHash#OFFSET_BASIS}. The part hashes name the parts that differ
 * between two machines at the same tick; the state hash is not computed from them. The breakdown is immutable.
 */
public final class StateHashBreakdown {
    private final long stateHash;

    private final @NotNull List<@NotNull String> names;
    private final long @NotNull [] values;

    /**
     * Creates a {@link StateHashBreakdown} instance.
     *
     * @param stateHash the state hash of all parts
     * @param names     the names of the parts in contribution order
     * @param values    the hashes of the parts, in the order of the names
     * @throws IllegalArgumentException if the names and the values differ in count
     */
    public StateHashBreakdown(long stateHash, @NotNull List<@NotNull String> names, long @NotNull [] values) {
        if (names.size() != values.length) {
            throw Exceptions.newIllegalArgumentException("The {0} part names do not match the {1} part hashes.", names.size(), values.length);
        }

        this.stateHash = stateHash;

        this.names  = List.copyOf(names);
        this.values = values.clone();
    }

    /**
     * @return the state hash of all parts
     */
    public long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return the names of the parts in contribution order
     */
    public @NotNull List<@NotNull String> getNames() {
        return this.names;
    }

    /**
     * @return the number of parts
     */
    public int getCount() {
        return this.values.length;
    }

    /**
     * Returns the name of a part.
     *
     * @param index the index of the part in contribution order
     * @return the name of the part
     * @throws IndexOutOfBoundsException if the index is outside the parts
     */
    public @NotNull String getName(int index) {
        return this.names.get(index);
    }

    /**
     * Returns the hash of a part.
     *
     * @param index the index of the part in contribution order
     * @return the hash of the part
     * @throws IndexOutOfBoundsException if the index is outside the parts
     */
    public long getValue(int index) {
        return this.values[index];
    }
}
