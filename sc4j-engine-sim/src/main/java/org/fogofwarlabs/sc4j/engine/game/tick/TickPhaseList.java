package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.system.SystemRegistry;
import org.fogofwarlabs.sc4j.engine.game.system.SystemSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the ordered phases of one game's ticks. The order and the number of phases are fixed when the game is created;
 * the phases of each tick kind (advancing, paused, setup) are resolved into their own arrays then, so a tick runs a
 * plain array.
 */
public final class TickPhaseList {
    /**
     * Builds {@link TickPhaseList} instances: the phase order a mod registers, with phases that are objects and phases
     * that are game systems.
     */
    public static final class Builder {
        /**
         * Names a phase of a game system: the system's key and the selector of its phase.
         *
         * @param <S> the system type
         */
        private static final class SystemPhase<S extends GameSystem> {
            private final @NotNull SystemKey<S> key;
            private final @NotNull TickPhaseSelector<? super S> selector;

            private SystemPhase(@NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
                this.key      = key;
                this.selector = selector;
            }

            private @NotNull TickPhase resolve(@NotNull SystemSet systems) {
                return this.selector.selectPhase(systems.get(this.key));
            }
        }

        private final @NotNull List<@Nullable TickPhase> phases;
        private final @NotNull List<@Nullable SystemPhase<?>> systemPhases;

        /**
         * Creates a {@link Builder} instance without phases.
         */
        public Builder() {
            this.phases       = new ArrayList<>();
            this.systemPhases = new ArrayList<>();
        }

        /**
         * Creates a {@link Builder} instance with the phases of another builder.
         *
         * @param other the builder to copy
         */
        public Builder(@NotNull Builder other) {
            this.phases       = new ArrayList<>(other.phases);
            this.systemPhases = new ArrayList<>(other.systemPhases);
        }

        /**
         * @return the number of listed phases
         */
        public int getCount() {
            return this.phases.size();
        }


        /**
         * Appends a phase object, shared by every game of the definition.
         *
         * @param phase the phase
         * @return this instance for chaining
         */
        public @NotNull Builder add(@NotNull TickPhase phase) {
            this.phases.add(phase);
            this.systemPhases.add(null);

            return this;
        }

        /**
         * Appends a game system that is also a phase; each game runs its own instance of the system.
         *
         * @param <S> the system type
         * @param key the key of the system
         * @return this instance for chaining
         */
        public <S extends GameSystem & TickPhase> @NotNull Builder add(@NotNull SystemKey<S> key) {
            return this.add(key, system -> system);
        }

        /**
         * Appends a phase of a game system; each game runs the phase its own instance of the system selects.
         *
         * @param <S>      the system type
         * @param key      the key of the system
         * @param selector selects the phase of the system
         * @return this instance for chaining
         */
        public <S extends GameSystem> @NotNull Builder add(@NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
            this.phases.add(null);
            this.systemPhases.add(new SystemPhase<>(key, selector));

            return this;
        }

        /**
         * Removes every listed phase.
         *
         * @return this instance for chaining
         */
        public @NotNull Builder clear() {
            this.phases.clear();
            this.systemPhases.clear();

            return this;
        }

        /**
         * Checks that every system phase is registered.
         *
         * @param systems the system registrations
         * @throws IllegalStateException if a system phase is not registered
         */
        public void checkSystems(@NotNull SystemRegistry systems) {
            for (SystemPhase<?> systemPhase : this.systemPhases) {
                if (systemPhase != null && !systems.contains(systemPhase.key)) {
                    throw Exceptions.newIllegalStateException("The tick phase system {0} is not registered.", systemPhase.key);
                }
            }
        }

        /**
         * Builds a {@link TickPhaseList} instance for one game: system phases resolve to the game's systems.
         *
         * @param systems the systems of the game
         * @return the built {@link TickPhaseList} instance
         * @throws IllegalArgumentException if a system phase is not registered
         * @throws IllegalStateException    if a listed phase is missing
         */
        public @NotNull TickPhaseList build(@NotNull SystemSet systems) {
            TickPhase[] resolved = new TickPhase[this.phases.size()];

            for (int index = 0; index < resolved.length; index++) {
                TickPhase phase = this.phases.get(index);
                SystemPhase<?> systemPhase = this.systemPhases.get(index);

                if (phase == null && systemPhase != null) {
                    phase = systemPhase.resolve(systems);
                }

                if (phase == null) {
                    throw Exceptions.newIllegalStateException("The tick phase at position {0} is missing.", index);
                }

                resolved[index] = phase;
            }

            return new TickPhaseList(resolved);
        }
    }

    private static void runPhases(@NotNull TickPhase @NotNull [] phases, @NotNull Game game) {
        for (int index = 0; index < phases.length; index++) {
            phases[index].run(game);
        }
    }

    private final @NotNull TickPhase @NotNull [] phases;
    private final @NotNull TickPhase @NotNull [] pausedPhases;
    private final @NotNull TickPhase @NotNull [] setupPhases;

    private TickPhaseList(@NotNull TickPhase @NotNull [] phases) {
        List<TickPhase> paused = new ArrayList<>();
        List<TickPhase> setup = new ArrayList<>();

        for (TickPhase phase : phases) {
            PhaseSchedule schedule = phase.getSchedule();

            if (schedule.isRunWhilePaused()) {
                paused.add(phase);
            }

            if (schedule.isRunInSetup()) {
                setup.add(phase);
            }
        }

        this.phases       = phases;
        this.pausedPhases = paused.toArray(new TickPhase[0]);
        this.setupPhases  = setup.toArray(new TickPhase[0]);
    }

    /**
     * @return the number of phases
     */
    public int getCount() {
        return this.phases.length;
    }

    /**
     * Returns one phase.
     *
     * @param index the position in run order
     * @return the phase
     */
    public @NotNull TickPhase get(int index) {
        return this.phases[index];
    }


    /**
     * Runs every phase of a tick that advances the game, in list order.
     *
     * @param game the game
     */
    void runRunning(@NotNull Game game) {
        runPhases(this.phases, game);
    }

    /**
     * Runs the phases of a paused tick, in list order.
     *
     * @param game the game
     */
    void runPaused(@NotNull Game game) {
        runPhases(this.pausedPhases, game);
    }

    /**
     * Runs the phases of a setup tick, in list order.
     *
     * @param game the game
     */
    void runSetup(@NotNull Game game) {
        runPhases(this.setupPhases, game);
    }
}
