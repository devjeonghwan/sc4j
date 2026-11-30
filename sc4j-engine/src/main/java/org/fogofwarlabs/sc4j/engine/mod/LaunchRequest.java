package org.fogofwarlabs.sc4j.engine.mod;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes what a mod's run is asked to start: headless or with a window, a replay to play and a game to join. What the run is given is the
 * separate {@link ModRun}.
 */
public final class LaunchRequest {
    /**
     * The request of a run with a window that starts at the mod's first scene.
     */
    public static final @NotNull LaunchRequest CLIENT = new Builder().build();

    /**
     * Collects the parts of a launch request.
     */
    public static final class Builder {
        private boolean headless;
        private @Nullable ReplayRequest replay;
        private @Nullable JoinTarget join;

        /**
         * Creates a {@link Builder} instance of a run with a window, without replay and game to join.
         */
        public Builder() {
            this.headless = false;
            this.replay   = null;
            this.join     = null;
        }

        /**
         * Sets whether the run has no window, audio and input.
         *
         * @param headless whether the run is headless
         * @return this builder
         */
        public @NotNull Builder setHeadless(boolean headless) {
            this.headless = headless;

            return this;
        }

        /**
         * Sets the replay to play.
         *
         * @param replay the replay, or {@code null} for none
         * @return this builder
         */
        public @NotNull Builder setReplay(@Nullable ReplayRequest replay) {
            this.replay = replay;

            return this;
        }

        /**
         * Sets the game to join.
         *
         * @param join the game, or {@code null} for none
         * @return this builder
         */
        public @NotNull Builder setJoin(@Nullable JoinTarget join) {
            this.join = join;

            return this;
        }

        /**
         * @return the created {@link LaunchRequest} instance
         */
        public @NotNull LaunchRequest build() {
            return new LaunchRequest(this.headless, this.replay, this.join);
        }
    }


    private final boolean headless;
    private final @Nullable ReplayRequest replay;
    private final @Nullable JoinTarget join;

    /**
     * Creates a {@link LaunchRequest} instance.
     *
     * @param headless whether the run has no window, audio and input
     * @param replay   the replay to play, or {@code null}
     * @param join     the game to join, or {@code null}
     */
    private LaunchRequest(boolean headless, @Nullable ReplayRequest replay, @Nullable JoinTarget join) {
        this.headless = headless;
        this.replay   = replay;
        this.join     = join;
    }

    /**
     * @return {@code true} if the run has no window, audio and input, {@code false} otherwise
     */
    public boolean isHeadless() {
        return this.headless;
    }

    /**
     * @return the replay to play with its format, or {@code null} when none was requested
     */
    public @Nullable ReplayRequest getReplay() {
        return this.replay;
    }

    /**
     * @return the game to join, or {@code null} when none was requested
     */
    public @Nullable JoinTarget getJoin() {
        return this.join;
    }
}
