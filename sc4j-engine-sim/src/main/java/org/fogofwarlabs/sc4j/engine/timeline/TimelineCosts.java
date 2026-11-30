package org.fogofwarlabs.sc4j.engine.timeline;

/**
 * Holds what a {@link Timeline} measured on this machine: the running averages of a snapshot capture, a snapshot restore and the simulation of
 * one tick. A value not measured yet is {@link #UNKNOWN}.
 * <p>
 * The timeline updates the costs on the game's thread; the averages weigh each new measurement by {@code 1/}{@value #AVERAGE_WEIGHT}.
 */
public final class TimelineCosts {
    /**
     * The value of a cost not measured yet.
     */
    public static final long UNKNOWN = -1L;
    /**
     * The weight of the running averages: a new measurement moves an average by its difference divided by this.
     */
    public static final int AVERAGE_WEIGHT = 8;

    private static long average(long average, long measurement) {
        return average == UNKNOWN ? measurement : average + (measurement - average) / AVERAGE_WEIGHT;
    }


    private long captureNanos;
    private long restoreNanos;
    private long simulationNanos;

    /**
     * Creates a {@link TimelineCosts} instance with nothing measured.
     */
    TimelineCosts() {
        this.captureNanos    = UNKNOWN;
        this.restoreNanos    = UNKNOWN;
        this.simulationNanos = UNKNOWN;
    }

    /**
     * @return the average time of a snapshot capture in nanoseconds, or {@link #UNKNOWN}
     */
    public long getCaptureNanos() {
        return this.captureNanos;
    }

    /**
     * @return the average time of a snapshot restore in nanoseconds, or {@link #UNKNOWN}
     */
    public long getRestoreNanos() {
        return this.restoreNanos;
    }

    /**
     * @return the average simulation time of one tick in nanoseconds, or {@link #UNKNOWN}
     */
    public long getSimulationNanos() {
        return this.simulationNanos;
    }


    /**
     * Adds the measured time of a snapshot capture to its average.
     *
     * @param nanos the time in nanoseconds
     */
    void addCapture(long nanos) {
        this.captureNanos = average(this.captureNanos, nanos);
    }

    /**
     * Adds the measured time of a snapshot restore to its average.
     *
     * @param nanos the time in nanoseconds
     */
    void addRestore(long nanos) {
        this.restoreNanos = average(this.restoreNanos, nanos);
    }

    /**
     * Adds the measured simulation time of one tick to its average.
     *
     * @param nanos the time in nanoseconds
     */
    void addSimulation(long nanos) {
        this.simulationNanos = average(this.simulationNanos, nanos);
    }
}
