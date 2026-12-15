package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * Runs a dedicated platform daemon thread of a scope: a body that runs once ({@link WorkScope#startThread}) or a loop that runs a step, then
 * sleeps its period, until it is stopped ({@link WorkScope#startLoop}). The state bound by the thread's spec is attached before the body and
 * detached after it. The scope's close requests the stop, interrupts the thread and waits for it.
 * <p>
 * A loop of the direct service has no thread: it runs one step each time the test steps the loops ({@link DirectWorkService#stepLoops()}).
 */
public final class ServiceThread {
    private static final @NotNull Logger LOGGER = Logger.of(ServiceThread.class);

    private final @NotNull WorkScope scope;
    private final @Nullable ThreadBinding binding;

    private final @Nullable Runnable body;
    private final @Nullable ServiceLoop loop;
    private final @NotNull Duration period;

    private final @Nullable Thread thread;
    private final @NotNull String name;
    private volatile boolean stopRequested;
    private volatile boolean ended;

    /**
     * Creates a {@link ServiceThread} instance of a body that runs once on a thread of its own.
     *
     * @param scope the scope of the thread
     * @param spec  the spec of the thread
     * @param body  the body
     */
    ServiceThread(@NotNull WorkScope scope, @NotNull ThreadSpec spec, @NotNull Runnable body) {
        this(scope, spec, body, null, Duration.ZERO, true);
    }

    /**
     * Creates a {@link ServiceThread} instance of a loop.
     *
     * @param scope    the scope of the loop
     * @param spec     the spec of the loop's thread
     * @param loop     the step of the loop
     * @param period   the sleep after each step
     * @param threaded whether the loop runs on a thread of its own, else on the test's steps
     */
    ServiceThread(@NotNull WorkScope scope, @NotNull ThreadSpec spec, @NotNull ServiceLoop loop, @NotNull Duration period, boolean threaded) {
        this(scope, spec, null, loop, period, threaded);
    }

    private ServiceThread(@NotNull WorkScope scope, @NotNull ThreadSpec spec, @Nullable Runnable body, @Nullable ServiceLoop loop,
                          @NotNull Duration period, boolean threaded) {
        this.scope   = scope;
        this.binding = spec.getBinding();

        this.body   = body;
        this.loop   = loop;
        this.period = period;

        this.thread        = threaded ? scope.getService().createThread(spec, this::run) : null;
        this.name          = this.thread != null ? this.thread.getName() : spec.getName();
        this.stopRequested = false;
        this.ended         = false;
    }

    /**
     * @return the thread's name, with its number for a numbered spec
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if the thread runs or, for a loop of the direct service, the loop has not stopped, {@code false} otherwise
     */
    public boolean isAlive() {
        return this.thread != null ? this.thread.isAlive() : !this.ended;
    }

    /**
     * @return {@code true} if the calling thread is this thread, {@code false} otherwise
     */
    public boolean isCurrent() {
        return this.thread != null && Thread.currentThread() == this.thread;
    }

    /**
     * @return {@code true} if the stop was requested, {@code false} otherwise
     */
    public boolean isStopRequested() {
        return this.stopRequested;
    }


    /**
     * Requests the stop: a loop ends before its next step; a body reads it with {@link #isStopRequested()}.
     */
    public void requestStop() {
        this.stopRequested = true;
    }

    /**
     * Waits until the thread ended.
     *
     * @throws InterruptedException if the wait is interrupted
     */
    public void join() throws InterruptedException {
        if (this.thread != null) {
            this.thread.join();
        }
    }

    /**
     * Waits until the thread ended, at most a time.
     *
     * @param timeout the longest wait
     * @return {@code true} if the thread ended, {@code false} if the wait ran out
     * @throws InterruptedException if the wait is interrupted
     */
    public boolean join(@NotNull Duration timeout) throws InterruptedException {
        return this.thread == null || this.thread.join(timeout);
    }

    /**
     * Stops the thread: requests the stop, interrupts the thread and waits for it up to the scope's stop timeout, keeping the caller's interrupt
     * flag. A thread still running after the wait is logged. Called on the thread itself, it only requests the stop.
     */
    public void stop() {
        this.requestStop();

        if (this.thread == null) {
            this.end();

            return;
        }

        if (this.isCurrent()) {
            return;
        }

        this.thread.interrupt();

        Duration timeout = this.scope.getService().getSettings().getStopTimeout();
        boolean interrupted = false;
        boolean joined = false;

        try {
            joined = this.thread.join(timeout);
        } catch (InterruptedException exception) {
            interrupted = true;
        }

        if (!joined) {
            LOGGER.warning("WORK: thread {0} still running after {1} ms", this.name, timeout.toMillis());
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }


    /**
     * Starts the thread.
     */
    void start() {
        if (this.thread != null) {
            this.thread.start();
        }
    }

    /**
     * Interrupts the thread.
     */
    void interrupt() {
        if (this.thread != null) {
            this.thread.interrupt();
        }
    }

    /**
     * Runs one step of a loop of the direct service on the calling thread, unless the loop stopped.
     */
    void stepDirect() {
        if (this.ended || this.loop == null) {
            return;
        }

        if (this.stopRequested || !this.runStep(this.loop)) {
            this.end();
        }
    }

    private void run() {
        try {
            if (this.binding != null) {
                this.binding.attach();
            }

            try {
                if (this.loop != null) {
                    this.runLoop(this.loop);
                } else if (this.body != null) {
                    this.body.run();
                }
            } finally {
                if (this.binding != null) {
                    this.binding.detach();
                }
            }
        } finally {
            this.end();
        }
    }

    private void runLoop(@NotNull ServiceLoop current) {
        while (!this.stopRequested && this.runStep(current) && !this.stopRequested) {
            try {
                Thread.sleep(this.period);
            } catch (InterruptedException exception) {
                return;
            }
        }
    }

    /**
     * Runs one step of a loop.
     *
     * @param current the loop
     * @return {@code false} if the step was interrupted, which ends the loop, {@code true} otherwise
     */
    private boolean runStep(@NotNull ServiceLoop current) {
        try {
            current.step();
        } catch (InterruptedException exception) {
            return false;
        } catch (Exception exception) {
            LOGGER.warning("WORK: {0} step failed: {1}", this.name, exception);

            if (LOGGER.isEnabled(LogLevel.DEBUG)) {
                LOGGER.exception(LogLevel.DEBUG, exception, "WORK: {0} step failed", this.name);
            }
        }

        return true;
    }

    private void end() {
        this.ended = true;
        this.scope.removeThread(this);
    }
}
