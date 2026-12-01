package org.fogofwarlabs.sc4j.engine.mod;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes what a mod's run is asked to start: the mod's client on a window or a headless task ({@link HeadlessTask}), a replay to play and a
 * game to join. What the run is given is the separate {@link ModRun}.
 */
public final class LaunchRequest {
    /**
     * The request of a run with a window that starts at the mod's first scene.
     */
    public static final @NotNull LaunchRequest CLIENT = new Builder().build();

    /**
     * Builds {@link LaunchRequest} instances.
     */
    public static final class Builder {
        private @Nullable String task;
        private @Nullable ReplayRequest replay;
        private @Nullable JoinTarget join;

        /**
         * Creates a {@link Builder} instance of a run with a window, without replay and game to join.
         */
        public Builder() {
            this.task   = null;
            this.replay = null;
            this.join   = null;
        }

        /**
         * Sets the headless task to run instead of the client.
         *
         * @param task the name of the task ({@link HeadlessTask#getName()}), or {@code null} to run the client
         * @return this instance for chaining
         */
        public @NotNull Builder setTask(@Nullable String task) {
            this.task = task;

            return this;
        }

        /**
         * Sets the replay to play.
         *
         * @param replay the replay, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setReplay(@Nullable ReplayRequest replay) {
            this.replay = replay;

            return this;
        }

        /**
         * Sets the game to join.
         *
         * @param join the game, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setJoin(@Nullable JoinTarget join) {
            this.join = join;

            return this;
        }

        /**
         * Builds a {@link LaunchRequest} instance with the parts set.
         *
         * @return the created {@link LaunchRequest} instance
         */
        public @NotNull LaunchRequest build() {
            return new LaunchRequest(this.task, this.replay, this.join);
        }
    }


    private final @Nullable String task;
    private final @Nullable ReplayRequest replay;
    private final @Nullable JoinTarget join;

    /**
     * Creates a {@link LaunchRequest} instance.
     *
     * @param task   the name of the headless task to run, or {@code null} for the client
     * @param replay the replay to play, or {@code null}
     * @param join   the game to join, or {@code null}
     */
    private LaunchRequest(@Nullable String task, @Nullable ReplayRequest replay, @Nullable JoinTarget join) {
        this.task   = task;
        this.replay = replay;
        this.join   = join;
    }

    /**
     * @return the name of the headless task to run, or {@code null} to run the client
     */
    public @Nullable String getTask() {
        return this.task;
    }

    /**
     * @return {@code true} if the run is a headless task without window, audio and input, {@code false} if it runs the client
     */
    public boolean isHeadless() {
        return this.task != null;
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
