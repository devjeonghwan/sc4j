package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs one tick of an advance at a time: adds the length of the tick to the client time, in one or several frames, grants the tick to the held
 * pacer in the frame of the last part and checks whether it ran.
 * <p>
 * A granted tick that did not run and was not canceled is granted again in the next frame without more client time.
 */
final class TickStep {
    /**
     * The client time that remains to be added before the next tick is granted, {@code 0} between ticks.
     */
    private long owedMicroseconds;
    /**
     * Whether the full client time of the next tick was added and the tick did not run yet.
     */
    private boolean due;

    private boolean granted;
    private boolean ran;
    private int tickBefore;

    /**
     * Creates a {@link TickStep} instance between two ticks.
     */
    TickStep() {
        this.owedMicroseconds = 0L;
        this.due              = false;

        this.granted    = false;
        this.ran        = false;
        this.tickBefore = 0;
    }

    /**
     * @return {@code true} if a part of the client time of the next tick was added and another part remains, {@code false} otherwise
     */
    boolean isTimeOwed() {
        return this.owedMicroseconds > 0L;
    }

    /**
     * @return {@code true} if a tick ran in this frame ({@link #countRun}), {@code false} otherwise
     */
    boolean isRun() {
        return this.ran;
    }

    /**
     * Checks after an update of the scene whether the tick granted in this frame did not run and the game did not advance otherwise.
     *
     * @param game the shown game
     * @return {@code true} if the tick did not run, {@code false} otherwise
     */
    boolean isBlocked(@NotNull ShownGame game) {
        return this.granted && game.getSimulation().getTick() == this.tickBefore && !game.isSeeking();
    }


    /**
     * Begins a frame, in which no tick is granted and none ran yet.
     */
    void beginFrame() {
        this.granted = false;
        this.ran     = false;
    }

    /**
     * Adds the next part of the client time of the next tick and grants the tick if its full time was added.
     *
     * @param game                the shown game, whose pacer is held
     * @param clock               the held client time
     * @param maximumMicroseconds the maximum client time to add, in microseconds
     */
    void advance(@NotNull ShownGame game, @NotNull ClientClock clock, long maximumMicroseconds) {
        SimulationPacer pacer = game.getPacer();

        if (!this.due) {
            if (this.owedMicroseconds == 0L) {
                UntimedTicks untimed = pacer.findUntimedTicks();

                this.owedMicroseconds = untimed != null && untimed.isNextTickUntimed()
                                        ? untimed.getClientMicroseconds()
                                        : pacer.getNextTickMicroseconds();
            }

            long part = Math.min(this.owedMicroseconds, maximumMicroseconds);

            clock.advance(part);

            this.owedMicroseconds -= part;
            this.due = this.owedMicroseconds == 0L;
        }

        if (this.due) {
            this.tickBefore = game.getSimulation().getTick();
            this.granted    = true;

            pacer.grantTick();
        }
    }

    /**
     * Checks whether the granted tick ran: the pacer was updated and {@link Simulation#getTick()} increased. A tick counts once.
     *
     * @param game the shown game
     * @return {@code true} if the tick ran and was not counted before, {@code false} otherwise
     */
    boolean countRun(@NotNull ShownGame game) {
        if (!this.granted || game.getPacer().isTickGranted() || game.getSimulation().getTick() <= this.tickBefore) {
            return false;
        }

        this.due     = false;
        this.granted = false;
        this.ran     = true;

        return true;
    }

    /**
     * Drops the grant of this frame, so that the tick is granted again in the next frame.
     */
    void dropGrant() {
        this.granted = false;
    }

    /**
     * Discards the remaining client time of the next tick and revokes a granted tick for which no update was called. A tick that is running
     * during the call can still be counted.
     *
     * @param game the shown game, or {@code null} for none
     */
    void cancel(@Nullable ShownGame game) {
        this.owedMicroseconds = 0L;
        this.due              = false;

        if (game != null && game.getPacer().isTickGranted()) {
            this.granted = false;

            game.getPacer().revokeTick();
        }
    }
}
