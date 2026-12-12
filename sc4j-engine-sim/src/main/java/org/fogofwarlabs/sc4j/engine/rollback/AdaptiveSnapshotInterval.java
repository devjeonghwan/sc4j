package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.TimeUnit;

/**
 * Chooses the snapshot interval of a rollback session's timeline from what the timeline measured: the interval with the least expected time
 * per tick for the snapshot captures and for the ticks a rollback runs again before its dirty tick.
 * <p>
 * Every {@value #EVALUATION_MILLIS} ms of game time it adds the new ticks, the snapshot captures ({@link Timeline#getSnapshotCaptureCount()}),
 * the restores and the re-simulated ticks of the timeline since the previous evaluation to the counts since the interval last changed; the
 * counts are halved every {@value #WINDOW_EVALUATIONS} evaluations, so the recent ones weigh more. A capture takes the average capture time and
 * a tick the average simulation time ({@link TimelineCosts}). Captures happen about once per interval, and a rollback restores the nearest
 * snapshot at or before its dirty tick, so a longer interval runs about half an interval more ticks again per rollback. For an interval
 * {@code k} and the current interval {@code c}, the expected time of the counted ticks is
 * <pre>
 * captures * c / k * capture time + (re-simulated ticks + restores * (k - c) / 2) * simulation time
 * </pre>
 * The choice is the interval with the least expected time from {@code 1} up to the maximum interval ({@link #setMaximumInterval}) whose
 * rollback frame fits in the frame share ({@link #setFramePercent}) of a tick's time. The rollback frame is that of the
 * {@link AdaptiveDelayPolicy}: a tick's run and the longest rollback, a restore and the re-simulation of the predicted ticks plus the interval
 * less one, each tick with its share of a capture. The predicted ticks are the re-simulated ticks per restore less half the current interval
 * less one, at least the ticks the timeline runs ahead of the confirmed ones. If no interval fits, the choice is the interval of the shortest
 * rollback frame. The choice replaces the current interval if its expected time is at least {@value #CHANGE_PERCENT} % less, or if the
 * current interval does not fit. Without counted ticks, or without captures and restores, the interval stays. Captures that take little time
 * against the re-simulated ticks keep the interval at {@code 1}.
 * <p>
 * An instance keeps the state of one session.
 */
public final class AdaptiveSnapshotInterval {
    /**
     * The game time between two evaluations, in milliseconds.
     */
    public static final long EVALUATION_MILLIS = 2000L;
    /**
     * The maximum interval of a chooser that sets none.
     */
    public static final int DEFAULT_MAXIMUM_INTERVAL = 8;
    /**
     * The frame share of a chooser that sets none: the share of a tick's time that a tick with a rollback may take, in percent, the frame limit
     * of the {@link AdaptiveDelayPolicy} that sets none.
     */
    public static final int DEFAULT_FRAME_PERCENT = AdaptiveDelayPolicy.DEFAULT_FRAME_PERCENT;
    /**
     * The evaluations after which the counts are halved.
     */
    public static final int WINDOW_EVALUATIONS = 8;
    /**
     * The share by which the expected time of a new interval must be less than that of the current one, in percent.
     */
    public static final int CHANGE_PERCENT = 10;

    private static final double PERCENT = 100.0;
    private static final int NOT_STARTED = -1;

    /**
     * Returns the rollback frame with an interval: a tick's run and a restore with the re-simulation of the predicted ticks plus the interval
     * less one, each tick with its share of a capture.
     */
    private static double computeFrame(int interval, long captureNanos, long simulationNanos, long restoreNanos, double predictedTicks) {
        double tickWork = simulationNanos + (double) captureNanos / interval;

        return tickWork + restoreNanos + (predictedTicks + interval - 1) * tickWork;
    }


    private int maximumInterval;
    private int framePercent;

    private int spanPresent;
    private long spanCaptures;
    private long spanRestores;
    private long spanResimulated;

    private double ticks;
    private double captures;
    private double restores;
    private double resimulated;
    private int evaluations;

    /**
     * Creates an {@link AdaptiveSnapshotInterval} instance with the default maximum interval and frame share and no counts.
     */
    public AdaptiveSnapshotInterval() {
        this.maximumInterval = DEFAULT_MAXIMUM_INTERVAL;
        this.framePercent    = DEFAULT_FRAME_PERCENT;

        this.spanPresent     = NOT_STARTED;
        this.spanCaptures    = 0L;
        this.spanRestores    = 0L;
        this.spanResimulated = 0L;

        this.resetCounts();
    }

    /**
     * @return the longest interval the chooser takes
     */
    public int getMaximumInterval() {
        return this.maximumInterval;
    }

    /**
     * Sets the longest interval the chooser takes.
     *
     * @param maximumInterval the interval, at least {@code 1}
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public void setMaximumInterval(int maximumInterval) {
        if (maximumInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid maximum snapshot interval: {0}", maximumInterval);
        }

        this.maximumInterval = maximumInterval;
    }

    /**
     * @return the share of a tick's time that a tick with a rollback may take, in percent
     */
    public int getFramePercent() {
        return this.framePercent;
    }

    /**
     * Sets the share of a tick's time that a tick with a rollback may take, such as the frame limit of the session's
     * {@link AdaptiveDelayPolicy#setFramePercent delay policy}.
     *
     * @param framePercent the share in percent, at least {@code 1}
     * @throws IllegalArgumentException if the share is below {@code 1}
     */
    public void setFramePercent(int framePercent) {
        if (framePercent < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid frame share: {0}", framePercent);
        }

        this.framePercent = framePercent;
    }


    /**
     * Takes what a timeline measured and returns the interval of its next captures. Evaluates once {@value #EVALUATION_MILLIS} ms of game time
     * passed since the previous evaluation, the first call only starts counting; every other call keeps the timeline's interval.
     *
     * @param timeline the session's timeline
     * @param tickRate the current tick rate
     * @return the interval, the timeline's current one to keep it
     */
    public int choose(@NotNull Timeline timeline, @NotNull TickRate tickRate) {
        int current = timeline.getSnapshotInterval();
        int present = timeline.getPresentTick();

        if (this.spanPresent == NOT_STARTED) {
            this.startSpan(timeline);

            return current;
        }

        long evaluationTicks = Math.max(1L, tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(EVALUATION_MILLIS)));

        if (present - this.spanPresent < evaluationTicks) {
            return current;
        }

        this.count(present - this.spanPresent, timeline.getSnapshotCaptureCount() - this.spanCaptures,
                   timeline.getRestoreCount() - this.spanRestores, timeline.getResimulatedTicks() - this.spanResimulated);
        this.startSpan(timeline);

        TimelineCosts costs = timeline.getCosts();

        if (costs.getCaptureNanos() == TimelineCosts.UNKNOWN || costs.getSimulationNanos() == TimelineCosts.UNKNOWN) {
            return current;
        }

        long restoreNanos = costs.getRestoreNanos() != TimelineCosts.UNKNOWN ? costs.getRestoreNanos() : Math.max(0L, costs.estimateRestoreNanos());
        int aheadTicks = Math.max(0, timeline.getPresentTick() - timeline.getConfirmedTick());
        int chosen = this.chooseInterval(current, costs.getCaptureNanos(), costs.getSimulationNanos(), restoreNanos, aheadTicks,
                                         tickRate.toNanoseconds(1L));

        if (chosen != current) {
            this.resetCounts();
        }

        return chosen;
    }

    /**
     * Adds the measurements of one span to the counts, halving the counts first every {@value #WINDOW_EVALUATIONS} evaluations.
     *
     * @param newTicks    the new ticks of the span
     * @param captures    the snapshot captures of the span
     * @param restores    the restores of the span
     * @param resimulated the re-simulated ticks of the span
     */
    void count(long newTicks, long captures, long restores, long resimulated) {
        if (this.evaluations == WINDOW_EVALUATIONS) {
            this.ticks       /= 2.0;
            this.captures    /= 2.0;
            this.restores    /= 2.0;
            this.resimulated /= 2.0;
            this.evaluations  = 0;
        }

        this.ticks       += newTicks;
        this.captures    += captures;
        this.restores    += restores;
        this.resimulated += resimulated;
        this.evaluations++;
    }

    /**
     * Chooses the interval from the counts.
     *
     * @param current         the current interval, at least {@code 1}
     * @param captureNanos    the average capture time
     * @param simulationNanos the average simulation time of a tick
     * @param restoreNanos    the time of a restore
     * @param aheadTicks      the ticks the timeline runs ahead of the confirmed ones
     * @param tickNanos       the time of one tick
     * @return the chosen interval, the current one to keep it
     */
    int chooseInterval(int current, long captureNanos, long simulationNanos, long restoreNanos, int aheadTicks, long tickNanos) {
        if (this.ticks <= 0.0 || this.captures <= 0.0 && this.restores <= 0.0) {
            return current;
        }

        double predictedTicks = aheadTicks;

        if (this.restores > 0.0) {
            predictedTicks = Math.max(predictedTicks, this.resimulated / this.restores - (current - 1) / 2.0);
        }

        double frameLimit = tickNanos * (this.framePercent / PERCENT);
        int best = 0;
        int shortest = 1;

        for (int interval = 1; interval <= this.maximumInterval; interval++) {
            double frame = computeFrame(interval, captureNanos, simulationNanos, restoreNanos, predictedTicks);

            if (frame < computeFrame(shortest, captureNanos, simulationNanos, restoreNanos, predictedTicks)) {
                shortest = interval;
            }

            if (frame <= frameLimit &&
                (best == 0 || this.computeTime(interval, current, captureNanos, simulationNanos) <
                              this.computeTime(best, current, captureNanos, simulationNanos))) {
                best = interval;
            }
        }

        if (best == 0) {
            return shortest;
        }

        boolean fits = current <= this.maximumInterval &&
                       computeFrame(current, captureNanos, simulationNanos, restoreNanos, predictedTicks) <= frameLimit;

        if (!fits) {
            return best;
        }

        double currentTime = this.computeTime(current, current, captureNanos, simulationNanos);
        double bestTime = this.computeTime(best, current, captureNanos, simulationNanos);

        return bestTime <= currentTime * (1.0 - CHANGE_PERCENT / PERCENT) ? best : current;
    }

    /**
     * Returns the expected time of the counted ticks with an interval, from the counts under the current interval.
     */
    private double computeTime(int interval, int current, long captureNanos, long simulationNanos) {
        double captureTime = this.captures * current / interval * captureNanos;
        double resimulatedTicks = Math.max(0.0, this.resimulated + this.restores * (interval - current) / 2.0);

        return captureTime + resimulatedTicks * simulationNanos;
    }

    /**
     * Starts a span at the timeline's present tick and counts.
     */
    private void startSpan(@NotNull Timeline timeline) {
        this.spanPresent     = timeline.getPresentTick();
        this.spanCaptures    = timeline.getSnapshotCaptureCount();
        this.spanRestores    = timeline.getRestoreCount();
        this.spanResimulated = timeline.getResimulatedTicks();
    }

    /**
     * Drops the counts, which hold the measurements under another interval.
     */
    private void resetCounts() {
        this.ticks       = 0.0;
        this.captures    = 0.0;
        this.restores    = 0.0;
        this.resimulated = 0.0;
        this.evaluations = 0;
    }
}
