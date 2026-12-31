package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.ServiceThread;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Watches the running tick of a game on a thread of its own and requests its end when it exceeds its {@link TickTimeLimit}
 * ({@link TickRunner#requestStop}). If the tick still runs after the limit elapsed a second time, the listener is called once.
 * <p>
 * The watch reads the running tick at intervals that are a fraction of the limit. The time of a tick counts from the first read that finds it, so
 * no tick ends before its limit.
 */
public final class TickWatch implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(TickWatch.class);
    private static final @NotNull String THREAD_NAME = "tick-watch";

    /**
     * The number of checks within one time limit.
     */
    private static final long CHECKS_PER_LIMIT = 8;
    private static final long MINIMUM_PERIOD_MILLISECONDS = 1;
    private static final long MAXIMUM_PERIOD_MILLISECONDS = 250;

    /**
     * Receives the ticks that did not end after the request.
     */
    @FunctionalInterface
    public interface Listener {
        /**
         * Called on the thread of the watch, once for a tick, while the tick still runs.
         *
         * @param tick         the tick
         * @param milliseconds the time that the tick has run in milliseconds
         */
        void onTickStalled(int tick, long milliseconds);
    }

    private final @NotNull Supplier<@Nullable TickTimeLimit> timeLimit;
    private final @NotNull LongSupplier nanoClock;
    private final @NotNull Listener listener;

    private @Nullable ServiceThread thread;

    /**
     * The runner of the watched tick, or {@code null} while no tick is watched.
     */
    private @Nullable TickRunner tickRunner;
    private int tick;
    private long startNanoseconds;
    private boolean stopRequested;
    private long requestMilliseconds;
    private boolean reported;

    /**
     * Creates a {@link TickWatch} instance that is not started.
     *
     * @param timeLimit returns the time limit of the ticks that run now, or {@code null} for none; called on the thread of the watch
     * @param listener  the listener
     */
    public TickWatch(@NotNull Supplier<@Nullable TickTimeLimit> timeLimit, @NotNull Listener listener) {
        this(timeLimit, System::nanoTime, listener);
    }

    /**
     * Creates a {@link TickWatch} instance with another clock that is not started.
     *
     * @param timeLimit returns the time limit of the ticks that run now, or {@code null} for none; called on the thread of the watch
     * @param nanoClock the clock in nanoseconds
     * @param listener  the listener
     */
    TickWatch(@NotNull Supplier<@Nullable TickTimeLimit> timeLimit, @NotNull LongSupplier nanoClock, @NotNull Listener listener) {
        this.timeLimit = timeLimit;
        this.nanoClock = nanoClock;
        this.listener  = listener;

        this.thread = null;

        this.tickRunner          = null;
        this.tick                = TickRunner.NO_RUNNING_TICK;
        this.startNanoseconds    = 0L;
        this.stopRequested       = false;
        this.requestMilliseconds = 0L;
        this.reported            = false;
    }


    /**
     * Starts the thread of the watch.
     *
     * @param work the scope of the thread
     * @throws IllegalStateException if the watch is started or the scope is closed
     */
    public void start(@NotNull WorkScope work) {
        if (this.thread != null) {
            throw Exceptions.newIllegalStateException("The tick watch is already started.");
        }

        this.thread = work.startLoop(ThreadSpec.named(THREAD_NAME), Duration.ZERO, () -> Thread.sleep(this.check()));
    }

    /**
     * Reads the running tick once and requests its end or calls the listener if its time elapsed.
     *
     * @return the time until the next check in milliseconds
     */
    long check() {
        TickTimeLimit limit = this.timeLimit.get();
        TickRunner runner = limit != null ? limit.getTickRunner() : null;
        int running = runner != null ? runner.getRunningTick() : TickRunner.NO_RUNNING_TICK;

        if (limit == null || running == TickRunner.NO_RUNNING_TICK) {
            this.tickRunner = null;
        } else if (runner != this.tickRunner || running != this.tick || this.stopRequested && !runner.isStopRequested()) {
            this.tickRunner       = runner;
            this.tick             = running;
            this.startNanoseconds = this.nanoClock.getAsLong();
            this.stopRequested    = false;
            this.reported         = false;
        } else {
            this.checkTick(runner, limit.getMilliseconds());
        }

        return limit == null ? MAXIMUM_PERIOD_MILLISECONDS
                             : Math.clamp(limit.getMilliseconds() / CHECKS_PER_LIMIT, MINIMUM_PERIOD_MILLISECONDS, MAXIMUM_PERIOD_MILLISECONDS);
    }

    /**
     * Stops the thread of the watch. Does nothing if it was not started.
     */
    @Override
    public void close() {
        ServiceThread started = this.thread;

        if (started != null) {
            started.stop();
        }

        this.thread = null;
    }

    private void checkTick(@NotNull TickRunner runner, long milliseconds) {
        long elapsed = TimeUnit.NANOSECONDS.toMillis(this.nanoClock.getAsLong() - this.startNanoseconds);

        if (elapsed < milliseconds) {
            return;
        }

        if (!this.stopRequested) {
            this.stopRequested       = runner.requestStop(this.tick, milliseconds);
            this.requestMilliseconds = elapsed;

            return;
        }

        if (!this.reported && elapsed - this.requestMilliseconds >= milliseconds) {
            this.reported = true;

            LOGGER.warning("TICK WATCH: tick {0} has run {1} ms and did not end after the request.", this.tick, elapsed);

            this.listener.onTickStalled(this.tick, elapsed);
        }
    }
}
