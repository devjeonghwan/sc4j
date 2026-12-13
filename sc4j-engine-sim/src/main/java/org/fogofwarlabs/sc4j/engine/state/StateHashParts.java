package org.fogofwarlabs.sc4j.engine.state;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Collects the named parts of a state hash breakdown under construction ({@link StateHashBreakdown}), each hashed alone from
 * {@link StateHash#OFFSET_BASIS}.
 * <p>
 * The parts a {@link StateHashPartContributor} adds ({@link #addParts}) are named after the part that holds them, a space and their own name.
 * The collection is not thread-safe.
 */
public final class StateHashParts {
    private final @NotNull StateHash hash;

    private final @NotNull List<@NotNull String> names;
    private long @NotNull [] values;

    private @NotNull String prefix;

    /**
     * Creates an empty {@link StateHashParts} instance.
     *
     * @param capacity the number of parts expected, at least {@code 0}
     */
    @ApiStatus.Internal
    public StateHashParts(int capacity) {
        this.hash = new StateHash();

        this.names  = new ArrayList<>(capacity);
        this.values = new long[capacity];

        this.prefix = "";
    }

    /**
     * @return the number of parts added
     */
    public int getCount() {
        return this.names.size();
    }


    /**
     * Hashes one part of the state alone, as the shared pass of the state hash holds it ({@link StateScope#SHARED}), and adds it under a name.
     *
     * @param name the name of the part, after the name of the part that holds it
     * @param part the contributor of the part's values
     */
    public void add(@NotNull String name, @NotNull StateHashContributor part) {
        StateHash hash = this.hash.reset();

        part.contributeStateHash(hash, StateScope.SHARED);

        this.add(name, hash.getValue());
    }

    /**
     * Adds one part of the state whose hash alone, from {@link StateHash#OFFSET_BASIS}, is known already, such as a kept digest.
     *
     * @param name the name of the part, after the name of the part that holds it
     * @param hash the hash of the part alone
     */
    public void add(@NotNull String name, long hash) {
        int count = this.names.size();

        if (count == this.values.length) {
            this.values = Arrays.copyOf(this.values, Math.max(1, count * 2));
        }

        this.values[count] = hash;
        this.names.add(this.prefix + name);
    }

    /**
     * Adds the named parts of a contributor ({@link StateHashPartContributor#contributeStateHashParts}), each named after {@code name}, a space
     * and the part's own name.
     *
     * @param name        the name of the part that holds the parts
     * @param contributor the contributor of the parts
     */
    public void addParts(@NotNull String name, @NotNull StateHashPartContributor contributor) {
        String outer = this.prefix;

        this.prefix = outer + name + " ";

        try {
            contributor.contributeStateHashParts(this);
        } finally {
            this.prefix = outer;
        }
    }

    /**
     * Creates the breakdown of the added parts.
     *
     * @param stateHash the state hash of all parts
     * @return the created {@link StateHashBreakdown} instance
     */
    @ApiStatus.Internal
    public @NotNull StateHashBreakdown createBreakdown(long stateHash) {
        return new StateHashBreakdown(stateHash, this.names, Arrays.copyOf(this.values, this.names.size()));
    }
}
