package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.engine.timeline.SnapshotPartCost;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Feeds the costs of a timeline ({@link TimelineCosts}) into a {@link Profile}: at the end of each frame it adds the time of the snapshot
 * captures, of the snapshot restores and of the simulation of ticks run again since the last frame to the {@value #CAPTURE_SECTION},
 * {@value #RESTORE_SECTION} and {@value #AGAIN_SECTION} sections within the ticks section, and the restores and the ticks run again to the
 * {@value #ROLLBACKS_COUNTER} and {@value #AGAIN_COUNTER} counters. The report of a session describes the average costs and the
 * {@value #DESCRIBED_PARTS} parts of the game's state whose captures take longest; a cost never measured is left out.
 */
public final class TimelineProfileSource implements ProfileSource {
    /**
     * The name of the source in the reports.
     */
    public static final @NotNull String NAME = "timeline";
    /**
     * The name of the section of the snapshot captures.
     */
    public static final @NotNull String CAPTURE_SECTION = "capture";
    /**
     * The name of the section of the snapshot restores.
     */
    public static final @NotNull String RESTORE_SECTION = "restore";
    /**
     * The name of the section of the simulation of ticks run again.
     */
    public static final @NotNull String AGAIN_SECTION = "again";
    /**
     * The name of the counter of the snapshot restores.
     */
    public static final @NotNull String ROLLBACKS_COUNTER = "rollbacks";
    /**
     * The name of the counter of the ticks run again.
     */
    public static final @NotNull String AGAIN_COUNTER = "ticks again";
    /**
     * The parts of the game's state the report of a session describes.
     */
    public static final int DESCRIBED_PARTS = 8;

    private static final long NANOSECONDS_PER_MICROSECOND = 1000L;

    private static void appendCost(@NotNull StringBuilder text, @NotNull String name, long averageNanoseconds, long count) {
        if (averageNanoseconds != TimelineCosts.UNKNOWN && count > 0) {
            text.append(", ").append(name).append(' ').append(averageNanoseconds / NANOSECONDS_PER_MICROSECOND).append(" us x ").append(count);
        }
    }


    private final @NotNull TimelineCosts costs;

    private final @NotNull ProfileSection capture;
    private final @NotNull ProfileSection restore;
    private final @NotNull ProfileSection again;
    private final @NotNull ProfileCounter rollbacks;
    private final @NotNull ProfileCounter ticksAgain;

    private long captureNanoseconds;
    private long restoreNanoseconds;
    private long againNanoseconds;
    private long restoreCount;
    private long againCount;

    /**
     * Creates a {@link TimelineProfileSource} instance that adds its sections within a ticks section and its counters to the section's profile;
     * the changes count from now on.
     *
     * @param costs the costs of the timeline
     * @param ticks the section of the ticks that run the timeline, such as {@link PacerProfile#getTicks()}
     * @throws IllegalArgumentException if the profile has a section of the same name within another parent
     * @throws IllegalStateException    if the profile cannot hold more sections or counters
     */
    public TimelineProfileSource(@NotNull TimelineCosts costs, @NotNull ProfileSection ticks) {
        Profile profile = ticks.getProfile();

        this.costs = costs;

        this.capture    = profile.addSection(CAPTURE_SECTION, ticks);
        this.restore    = profile.addSection(RESTORE_SECTION, ticks);
        this.again      = profile.addSection(AGAIN_SECTION, ticks);
        this.rollbacks  = profile.addCounter(ROLLBACKS_COUNTER);
        this.ticksAgain = profile.addCounter(AGAIN_COUNTER);

        this.captureNanoseconds = costs.getCaptureTotalNanos();
        this.restoreNanoseconds = costs.getRestoreTotalNanos();
        this.againNanoseconds   = costs.getAgainTotalNanos();
        this.restoreCount       = costs.getRestoreCount();
        this.againCount         = costs.getAgainCount();
    }

    /**
     * @return the name of the source in the reports, {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Adds the capture, restore and run-again times and counts since the last frame to the sections and counters.
     *
     * @param profile the profile whose frame ends
     */
    @Override
    public void sample(@NotNull Profile profile) {
        long capturedNanoseconds = this.costs.getCaptureTotalNanos();
        long restoredNanoseconds = this.costs.getRestoreTotalNanos();
        long ranAgainNanoseconds = this.costs.getAgainTotalNanos();
        long restoredCount = this.costs.getRestoreCount();
        long ranAgainCount = this.costs.getAgainCount();

        this.capture.add(capturedNanoseconds - this.captureNanoseconds);
        this.restore.add(restoredNanoseconds - this.restoreNanoseconds);
        this.again.add(ranAgainNanoseconds - this.againNanoseconds);
        this.rollbacks.add(restoredCount - this.restoreCount);
        this.ticksAgain.add(ranAgainCount - this.againCount);

        this.captureNanoseconds = capturedNanoseconds;
        this.restoreNanoseconds = restoredNanoseconds;
        this.againNanoseconds   = ranAgainNanoseconds;
        this.restoreCount       = restoredCount;
        this.againCount         = ranAgainCount;
    }

    /**
     * Describes the source's state for the report of a whole session: the timeline's snapshot interval, the average capture, restore and
     * simulation times with their counts and the parts whose captures take longest; costs never measured are left out.
     *
     * @return the description
     */
    @Override
    public @NotNull String describeSession() {
        StringBuilder text = new StringBuilder("snapshot every " + this.costs.getSnapshotInterval() + " ticks");

        appendCost(text, "capture", this.costs.getCaptureNanos(), this.costs.getCaptureCount());
        appendCost(text, "restore", this.costs.getRestoreNanos(), this.costs.getRestoreCount());
        appendCost(text, "simulation", this.costs.getSimulationNanos(), this.costs.getSimulationCount());

        List<SnapshotPartCost> sorted = new ArrayList<>(this.costs.getPartCosts());
        List<String> parts = new ArrayList<>();

        sorted.sort(Comparator.comparingLong(SnapshotPartCost::getCaptureNanos).reversed());

        for (int index = 0; index < Math.min(sorted.size(), DESCRIBED_PARTS); index++) {
            SnapshotPartCost part = sorted.get(index);

            if (part.getCaptureNanos() != TimelineCosts.UNKNOWN) {
                parts.add(part.getName() + " " + part.getCaptureNanos() / NANOSECONDS_PER_MICROSECOND + " us");
            }
        }

        if (!parts.isEmpty()) {
            text.append(", parts ").append(String.join(", ", parts));
        }

        return text.toString();
    }
}
