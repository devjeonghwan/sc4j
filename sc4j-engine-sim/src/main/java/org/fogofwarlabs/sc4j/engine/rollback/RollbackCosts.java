package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.FrameInputTransport;

/**
 * Holds what a rollback session and its {@link RollbackTimeline} measured during the game, for the session's {@link DelayPolicy}: the time of
 * a game loop at the client's game speed, the worst round trip time to the other participants, and the running averages of a snapshot
 * capture, a snapshot restore and the simulation of one game loop on this machine. A value not measured yet is {@link #UNKNOWN}.
 * <p>
 * The session and the timeline update the costs on the game's thread; the averages weigh each new measurement by {@code 1/}{@value #AVERAGE_WEIGHT}.
 */
public final class RollbackCosts {
    /**
     * The value of a cost not measured yet.
     */
    public static final long UNKNOWN = FrameInputTransport.UNKNOWN;
    /**
     * The game loop time at the fastest common game speed, in milliseconds, until the client sets its own.
     */
    public static final long DEFAULT_FRAME_MILLIS = 42L;
    /**
     * The weight of the running averages: a new measurement moves an average by its difference divided by this.
     */
    public static final int AVERAGE_WEIGHT = 8;

    private static long average(long average, long measurement) {
        return average == UNKNOWN ? measurement : average + (measurement - average) / AVERAGE_WEIGHT;
    }


    private long frameMillis;
    private long roundTripMillis;
    private long captureNanos;
    private long restoreNanos;
    private long simulationNanos;

    /**
     * Creates a {@link RollbackCosts} instance with the default game loop time and nothing measured.
     */
    public RollbackCosts() {
        this.frameMillis     = DEFAULT_FRAME_MILLIS;
        this.roundTripMillis = UNKNOWN;
        this.captureNanos    = UNKNOWN;
        this.restoreNanos    = UNKNOWN;
        this.simulationNanos = UNKNOWN;
    }

    /**
     * @return the time of a game loop at the client's game speed, in milliseconds
     */
    public long getFrameMillis() {
        return this.frameMillis;
    }

    /**
     * Sets the time of a game loop at the client's game speed.
     *
     * @param frameMillis the time in milliseconds, at least {@code 1}
     * @throws IllegalArgumentException if the time is below {@code 1}
     */
    public void setFrameMillis(long frameMillis) {
        if (frameMillis < 1L) {
            throw Exceptions.newIllegalArgumentException("Invalid game loop time: {0} ms", frameMillis);
        }

        this.frameMillis = frameMillis;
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
     * @return the average simulation time of one game loop in nanoseconds, or {@link #UNKNOWN}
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
     * Adds the measured simulation time of one game loop to its average.
     *
     * @param nanos the time in nanoseconds
     */
    void addSimulation(long nanos) {
        this.simulationNanos = average(this.simulationNanos, nanos);
    }
}
