package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Holds what a {@link Profile} measured over one report interval or one whole session: the frames and those over the budget, the statistics of
 * the whole frame, of each section that took time and of each counter, the worst frame with the sections that took most of it, the garbage
 * collections and the descriptions of the profile's sources. It is immutable.
 * <p>
 * Its text ({@link #format()}, {@link #formatLines()}) gives each time as the average, the {@value #REPORTED_PERCENTILE}th percentile and the
 * largest time per frame in milliseconds, for example {@code update 2.0/3.1/8.0}.
 */
public final class ProfileReport {
    /**
     * The percentile the text gives for each time.
     */
    public static final int REPORTED_PERCENTILE = 95;

    private static final int WORST_FRAME_SECTIONS = 3;
    private static final double NANOSECONDS_PER_MILLISECOND = 1_000_000.0;
    private static final double NANOSECONDS_PER_SECOND = 1_000_000_000.0;
    private static final @NotNull String INDENT = "  ";

    /**
     * Formats a time in milliseconds with one decimal.
     *
     * @param nanoseconds the time in nanoseconds
     * @return the formatted milliseconds without unit
     */
    static @NotNull String formatMilliseconds(long nanoseconds) {
        return String.format(Locale.ROOT, "%.1f", nanoseconds / NANOSECONDS_PER_MILLISECOND);
    }

    /**
     * Formats the average, the {@value #REPORTED_PERCENTILE}th percentile and the largest time of a section in milliseconds.
     *
     * @param statistics the statistics of the section
     * @return the times separated by {@code /}, without unit
     */
    static @NotNull String formatTimes(@NotNull SectionStatistics statistics) {
        return formatMilliseconds(statistics.getAverageNanoseconds()) + "/" +
               formatMilliseconds(statistics.getPercentileNanoseconds(REPORTED_PERCENTILE)) + "/" +
               formatMilliseconds(statistics.getMaximumNanoseconds());
    }

    private static int findDepth(@Nullable ProfileSection section) {
        int depth = 0;

        for (ProfileSection parent = section == null ? null : section.getParent(); parent != null; parent = parent.getParent()) {
            depth++;
        }

        return depth;
    }


    private final @NotNull String loopName;
    private final boolean session;

    private final long nanoseconds;
    private final int frames;
    private final int framesOverBudget;
    private final long budgetNanoseconds;

    private final @NotNull SectionStatistics total;
    private final @NotNull List<@NotNull SectionStatistics> sections;
    private final @NotNull List<@NotNull CounterStatistics> counters;

    private final long worstFrameNanoseconds;
    private final @NotNull Map<@NotNull ProfileSection, @NotNull Long> worstFrameSections;

    private final long garbageCollections;
    private final long garbageCollectionMilliseconds;

    private final @NotNull List<@NotNull String> notes;

    /**
     * Creates a {@link ProfileReport} instance.
     *
     * @param loopName                      the name of the profiled loop
     * @param session                       {@code true} for the report of a whole session, {@code false} for one report interval
     * @param nanoseconds                   the time the report covers in nanoseconds
     * @param frames                        the frames the report covers
     * @param framesOverBudget              the frames whose work took longer than the budget
     * @param budgetNanoseconds             the budget of a frame's work in nanoseconds at the end, {@code 0} without budget
     * @param total                         the statistics of the whole frame
     * @param sections                      the statistics of the sections that took time, in the profile's order, copied
     * @param counters                      the statistics of the counters, copied
     * @param worstFrameNanoseconds         the time of the longest frame in nanoseconds
     * @param worstFrameSections            the self times of the sections in the longest frame, longest first, copied
     * @param garbageCollections            the garbage collections in the covered time
     * @param garbageCollectionMilliseconds the time of the garbage collections in milliseconds
     * @param notes                         the descriptions of the profile's sources, copied
     */
    ProfileReport(@NotNull String loopName, boolean session,
                  long nanoseconds, int frames, int framesOverBudget, long budgetNanoseconds,
                  @NotNull SectionStatistics total, @NotNull List<@NotNull SectionStatistics> sections,
                  @NotNull List<@NotNull CounterStatistics> counters,
                  long worstFrameNanoseconds, @NotNull Map<@NotNull ProfileSection, @NotNull Long> worstFrameSections,
                  long garbageCollections, long garbageCollectionMilliseconds,
                  @NotNull List<@NotNull String> notes) {
        this.loopName = loopName;
        this.session  = session;

        this.nanoseconds       = nanoseconds;
        this.frames            = frames;
        this.framesOverBudget  = framesOverBudget;
        this.budgetNanoseconds = budgetNanoseconds;

        this.total    = total;
        this.sections = List.copyOf(sections);
        this.counters = List.copyOf(counters);

        this.worstFrameNanoseconds = worstFrameNanoseconds;
        this.worstFrameSections    = Map.copyOf(worstFrameSections);

        this.garbageCollections            = garbageCollections;
        this.garbageCollectionMilliseconds = garbageCollectionMilliseconds;

        this.notes = List.copyOf(notes);
    }

    /**
     * @return the name of the profiled loop, such as {@code "client"}
     */
    public @NotNull String getLoopName() {
        return this.loopName;
    }

    /**
     * @return {@code true} for the report of a whole session, {@code false} for one report interval
     */
    public boolean isSession() {
        return this.session;
    }

    /**
     * @return the time the report covers in seconds
     */
    public double getSeconds() {
        return this.nanoseconds / NANOSECONDS_PER_SECOND;
    }

    /**
     * @return the frames the report covers
     */
    public int getFrames() {
        return this.frames;
    }

    /**
     * @return the frames whose work, their time less the idle section's ({@link Profile#setIdleSection}), took longer than the budget
     */
    public int getFramesOverBudget() {
        return this.framesOverBudget;
    }

    /**
     * @return the budget of a frame's work in nanoseconds at the end of the report, {@code 0} without budget
     */
    public long getBudgetNanoseconds() {
        return this.budgetNanoseconds;
    }

    /**
     * @return the statistics of the whole frame
     */
    public @NotNull SectionStatistics getTotal() {
        return this.total;
    }

    /**
     * @return the statistics of the sections that took time, parents before their children
     */
    public @NotNull List<@NotNull SectionStatistics> getSections() {
        return this.sections;
    }

    /**
     * Finds the statistics of a section.
     *
     * @param name the name of the section
     * @return the statistics, or {@code null} if no section of the name took time
     */
    public @Nullable SectionStatistics findSection(@NotNull String name) {
        for (SectionStatistics statistics : this.sections) {
            if (statistics.getName().equals(name)) {
                return statistics;
            }
        }

        return null;
    }

    /**
     * @return the statistics of the counters in the profile's order
     */
    public @NotNull List<@NotNull CounterStatistics> getCounters() {
        return this.counters;
    }

    /**
     * Finds the statistics of a counter.
     *
     * @param name the name of the counter
     * @return the statistics, or {@code null} if the profile has no counter of the name
     */
    public @Nullable CounterStatistics findCounter(@NotNull String name) {
        for (CounterStatistics statistics : this.counters) {
            if (statistics.getCounter().getName().equals(name)) {
                return statistics;
            }
        }

        return null;
    }

    /**
     * @return the time of the longest frame in nanoseconds, {@code 0} without frames
     */
    public long getWorstFrameNanoseconds() {
        return this.worstFrameNanoseconds;
    }

    /**
     * @return the self times in nanoseconds of the sections that took time in the longest frame
     */
    public @NotNull Map<@NotNull ProfileSection, @NotNull Long> getWorstFrameSections() {
        return this.worstFrameSections;
    }

    /**
     * @return the garbage collections in the covered time
     */
    public long getGarbageCollections() {
        return this.garbageCollections;
    }

    /**
     * @return the time of the garbage collections in the covered time in milliseconds
     */
    public long getGarbageCollectionMilliseconds() {
        return this.garbageCollectionMilliseconds;
    }

    /**
     * @return the descriptions of the profile's sources ({@link ProfileSource#describe()})
     */
    public @NotNull List<@NotNull String> getNotes() {
        return this.notes;
    }


    /**
     * Formats the report as lines for a console: the covered time and frames with the budget, the whole frame, one line per section indented
     * under its parent, the counters, the garbage collections, the worst frame and the descriptions of the sources.
     *
     * @return the lines
     */
    public @NotNull List<@NotNull String> formatLines() {
        List<String> lines = new ArrayList<>();

        lines.add(this.formatHeader());
        lines.add("total " + formatTimes(this.total) + " ms");

        for (SectionStatistics statistics : this.sections) {
            lines.add(INDENT.repeat(findDepth(statistics.getSection())) + statistics);
        }

        if (!this.counters.isEmpty()) {
            lines.add(this.formatCounters());
        }

        lines.add(this.formatGarbageCollections());

        if (this.frames > 0) {
            lines.add(this.formatWorstFrame());
        }

        lines.addAll(this.notes);

        return lines;
    }

    /**
     * Formats the report as one line for the log, the parts of {@link #formatLines()} separated by {@code "; "} and the sections by
     * {@code ", "}.
     *
     * @return the line
     */
    public @NotNull String format() {
        List<String> parts = new ArrayList<>();
        List<String> shownSections = new ArrayList<>();

        for (SectionStatistics statistics : this.sections) {
            shownSections.add(String.valueOf(statistics));
        }

        parts.add(this.formatHeader());
        parts.add("total " + formatTimes(this.total));

        if (!shownSections.isEmpty()) {
            parts.add(String.join(", ", shownSections));
        }

        if (!this.counters.isEmpty()) {
            parts.add(this.formatCounters());
        }

        parts.add(this.formatGarbageCollections());

        if (this.frames > 0) {
            parts.add(this.formatWorstFrame());
        }

        parts.addAll(this.notes);

        return String.join("; ", parts);
    }

    private @NotNull String formatHeader() {
        String budget = this.budgetNanoseconds > 0
                        ? "budget " + formatMilliseconds(this.budgetNanoseconds) + " ms, " + this.framesOverBudget + " over"
                        : "no budget";

        return String.format(Locale.ROOT, "%s%s %.1f s, %d frames, %s", this.loopName, this.session ? " session" : "", this.getSeconds(),
                             this.frames, budget);
    }

    private @NotNull String formatCounters() {
        List<String> shown = new ArrayList<>();

        for (CounterStatistics statistics : this.counters) {
            shown.add(String.valueOf(statistics));
        }

        return String.join(", ", shown);
    }

    private @NotNull String formatGarbageCollections() {
        return "gc " + this.garbageCollections + " (" + this.garbageCollectionMilliseconds + " ms)";
    }

    private @NotNull String formatWorstFrame() {
        List<Map.Entry<ProfileSection, Long>> entries = new ArrayList<>(this.worstFrameSections.entrySet());
        StringBuilder line = new StringBuilder("worst " + formatMilliseconds(this.worstFrameNanoseconds) + " ms");

        entries.sort(Map.Entry.<ProfileSection, Long>comparingByValue().reversed());

        for (int index = 0; index < Math.min(entries.size(), WORST_FRAME_SECTIONS); index++) {
            Map.Entry<ProfileSection, Long> entry = entries.get(index);

            line.append(index == 0 ? ": " : ", ").append(entry.getKey().getName()).append(' ').append(formatMilliseconds(entry.getValue()));
        }

        return line.toString();
    }

    /**
     * @return the report as one line ({@link #format()})
     */
    @Override
    public @NotNull String toString() {
        return this.format();
    }
}
