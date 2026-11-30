package org.fogofwarlabs.sc4j.engine.game.tick;

/**
 * Says in which ticks a phase runs. Every phase runs in the ticks that advance the game; the schedule adds paused
 * ticks and setup ticks.
 */
public enum PhaseSchedule {
    /**
     * Only the ticks that advance the game.
     */
    RUNNING(false, false),
    /**
     * The ticks that advance the game and the paused ticks, for example scripts that can end a pause.
     */
    RUNNING_AND_PAUSED(true, false),
    /**
     * The ticks that advance the game and the setup ticks before the first tick.
     */
    RUNNING_AND_SETUP(false, true),
    /**
     * Every tick: advancing, paused and setup ticks.
     */
    EVERY_TICK(true, true);

    private final boolean runWhilePaused;
    private final boolean runInSetup;

    PhaseSchedule(boolean runWhilePaused, boolean runInSetup) {
        this.runWhilePaused = runWhilePaused;
        this.runInSetup     = runInSetup;
    }

    /**
     * @return {@code true} if the phase runs in paused ticks, {@code false} otherwise
     */
    public boolean isRunWhilePaused() {
        return this.runWhilePaused;
    }

    /**
     * @return {@code true} if the phase runs in setup ticks, {@code false} otherwise
     */
    public boolean isRunInSetup() {
        return this.runInSetup;
    }
}
