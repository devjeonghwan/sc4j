package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the inputs a game is created from: the map, the player slots, the seed of the random generator, the options and
 * the pool sizes when they differ from the definition. Two machines that create a game from the same definition and
 * the same setup get the same game. A setup is an immutable value; what a game draws or builds before its first tick
 * belongs to the definition's initializers ({@link GameInitializer}), and a resumed game restores a state snapshot.
 */
public final class GameSetup {
    /**
     * Builds {@link GameSetup} instances.
     */
    public static final class Builder {
        private final @NotNull MapReference map;
        private final @NotNull List<@NotNull PlayerSlot> players;

        private long seed;

        private @NotNull GameOptions options;
        private @Nullable EngineLimits limits;

        /**
         * Creates a {@link Builder} instance without players, with seed {@code 0}, the default options and the limits of
         * the definition.
         *
         * @param map the map
         */
        public Builder(@NotNull MapReference map) {
            this.map     = map;
            this.players = new ArrayList<>();

            this.seed = 0L;

            this.options = GameOptions.DEFAULTS;
            this.limits  = null;
        }

        /**
         * Adds a player slot; slots are added in ascending slot index order.
         *
         * @param player the slot
         * @return this instance for chaining
         * @throws IllegalArgumentException if the slot index is not higher than the index of the previous slot
         */
        public @NotNull Builder addPlayer(@NotNull PlayerSlot player) {
            if (!this.players.isEmpty() && player.getSlotIndex() <= this.players.getLast().getSlotIndex()) {
                throw Exceptions.newIllegalArgumentException("Player slots are added in ascending order: {0} after {1}", player.getSlotIndex(),
                                                             this.players.getLast().getSlotIndex());
            }

            this.players.add(player);

            return this;
        }

        /**
         * Sets the seed the random generator is created with.
         *
         * @param seed the seed
         * @return this instance for chaining
         */
        public @NotNull Builder setSeed(long seed) {
            this.seed = seed;

            return this;
        }

        /**
         * Sets the options.
         *
         * @param options the options
         * @return this instance for chaining
         */
        public @NotNull Builder setOptions(@NotNull GameOptions options) {
            this.options = options;

            return this;
        }

        /**
         * Sets pool sizes that replace the limits of the definition, for example a map that needs larger pools.
         *
         * @param limits the limits, or {@code null} for the limits of the definition
         * @return this instance for chaining
         */
        public @NotNull Builder setLimits(@Nullable EngineLimits limits) {
            this.limits = limits;

            return this;
        }


        /**
         * Builds a {@link GameSetup} instance.
         *
         * @return the built {@link GameSetup} instance
         */
        public @NotNull GameSetup build() {
            return new GameSetup(this.map, List.copyOf(this.players), this.seed, this.options, this.limits);
        }
    }

    private final @NotNull MapReference map;
    private final @NotNull List<@NotNull PlayerSlot> players;

    private final long seed;

    private final @NotNull GameOptions options;
    private final @Nullable EngineLimits limits;

    private GameSetup(@NotNull MapReference map, @NotNull List<@NotNull PlayerSlot> players, long seed, @NotNull GameOptions options,
                      @Nullable EngineLimits limits) {
        this.map     = map;
        this.players = players;

        this.seed = seed;

        this.options = options;
        this.limits  = limits;
    }

    /**
     * @return the map
     */
    public @NotNull MapReference getMap() {
        return this.map;
    }

    /**
     * @return the player slots in ascending slot index order
     */
    public @NotNull List<@NotNull PlayerSlot> getPlayers() {
        return this.players;
    }

    /**
     * @return the seed the random generator is created with
     */
    public long getSeed() {
        return this.seed;
    }

    /**
     * @return the options
     */
    public @NotNull GameOptions getOptions() {
        return this.options;
    }

    /**
     * @return the pool sizes that replace the limits of the definition, or {@code null} for the limits of the definition
     */
    public @Nullable EngineLimits getLimits() {
        return this.limits;
    }
}
