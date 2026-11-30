package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.TickInputTransport;

/**
 * Holds what a rollback session and its {@link RollbackTimeline} measured during the game, for the session's {@link DelayPolicy}: the time of
 * a tick at the client's game speed (the game's nominal tick duration from the session's creation on, until the client sets its own), the worst
 * round trip time to the other participants, and the running averages of a snapshot capture, a snapshot restore and the simulation of one tick
 * on this machine. A value not measured or set yet is {@link #UNKNOWN}.
 * <p>
 * The session and the timeline update the costs on the game's thread; the averages weigh each new measurement by {@code 1/}{@value #AVERAGE_WEIGHT}.
 */
public final class RollbackCosts {
    /**
     * The value of a cost not measured yet.
     */
    public static final long UNKNOWN = TickInputTransport.UNKNOWN;
    /**
     * The weight of the running averages: a new measurement moves an average by its difference divided by this.
     */
    public static final int AVERAGE_WEIGHT = 8;

    private static long average(long average, long measurement) {
        return average == UNKNOWN ? measurement : average + (measurement - average) / AVERAGE_WEIGHT;
    }


    private long tickMillis;
    private long roundTripMillis;
    private long captureNanos;
    private long restoreNanos;
    private long simulationNanos;

    /**
     * Creates a {@link RollbackCosts} instance with nothing measured or set.
     */
    public RollbackCosts() {
        this.tickMillis      = UNKNOWN;
        this.roundTripMillis = UNKNOWN;
        this.captureNanos    = UNKNOWN;
        this.restoreNanos    = UNKNOWN;
        this.simulationNanos = UNKNOWN;
    }

    /**
     * @return the time of a tick at the client's game speed in milliseconds, or {@link #UNKNOWN}
     */
    public long getTickMillis() {
        return this.tickMillis;
    }

    /**
     * Sets the time of a tick at the client's game speed.
     *
     * @param tickMillis the time in milliseconds, at least {@code 1}
     * @throws IllegalArgumentException if the time is below {@code 1}
     */
    public void setTickMillis(long tickMillis) {
        if (tickMillis < 1L) {
            throw Exceptions.newIllegalArgumentException("Invalid tick time: {0} ms", tickMillis);
        }

        this.tickMillis = tickMillis;
    }

    /**
     * @return the worst round trip time to the other participants in milliseconds, or {@link #UNKNOWN}
     */
    public long getRoundTripMillis() {
        return this.roundTripMillis;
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
     * Sets the worst round trip time to the other participants.
     *
     * @param roundTripMillis the time in milliseconds, or {@link #UNKNOWN}
     */
    void setRoundTripMillis(long roundTripMillis) {
        this.roundTripMillis = roundTripMillis;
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
