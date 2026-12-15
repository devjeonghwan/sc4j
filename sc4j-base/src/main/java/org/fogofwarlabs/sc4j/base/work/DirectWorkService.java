package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Runs the work of a {@link WorkService} for tests on the test's thread: blocking and background tasks run on the submitting thread and their
 * futures are completed when the call returns, limited and serial views also run inline, and the compute lane has parallelism {@code 1} and
 * runs the indexes in order.
 * <p>
 * Scheduled tasks and loops do not run by themselves: {@link #advance} moves the service's clock and runs the scheduled tasks that become due,
 * and {@link #stepLoops()} runs one step of each loop. Dedicated threads ({@link WorkScope#startThread}) and executors
 * ({@link WorkScope#startExecutor}) are still real threads.
 */
public final class DirectWorkService extends WorkService {
    /**
     * A scheduled task and the clock time it becomes due.
     */
    private static final class DueWork {
        private final @NotNull ScheduledWork work;
        private final long dueNanos;
        private final long sequence;

        private DueWork(@NotNull ScheduledWork work, long dueNanos, long sequence) {
            this.work     = work;
            this.dueNanos = dueNanos;
            this.sequence = sequence;
        }
    }


    private final @NotNull Object lock;
    private final @NotNull List<@NotNull DueWork> due;
    private final @NotNull List<@NotNull ServiceThread> loops;

    private long clockNanos;
    private long sequence;

    /**
     * Creates a {@link DirectWorkService} instance with the default stop timeout.
     */
    DirectWorkService() {
        super(WorkSettings.builder().setBackgroundThreads(1).setComputeThreads(1).build());

        this.lock  = new Object();
        this.due   = new ArrayList<>();
        this.loops = new ArrayList<>();

        this.clockNanos = 0L;
        this.sequence   = 0L;
    }

    /**
     * @return the time the service's clock has advanced since its creation
     */
    public @NotNull Duration getElapsed() {
        synchronized (this.lock) {
            return Duration.ofNanos(this.clockNanos);
        }
    }


    /**
     * Moves the service's clock forward and runs, on the calling thread and in the order they become due, the scheduled tasks that become due
     * meanwhile, the repeated runs of repeating tasks included.
     *
     * @param duration the time to move the clock by, not negative
     * @throws IllegalArgumentException if the duration is negative
     */
    public void advance(@NotNull Duration duration) {
        if (duration.isNegative()) {
            throw Exceptions.newIllegalArgumentException("Invalid duration: {0}", duration);
        }

        long target;

        synchronized (this.lock) {
            target = this.clockNanos + duration.toNanos();
        }

        while (true) {
            DueWork next;

            synchronized (this.lock) {
                next = this.due.stream()
                               .filter(candidate -> candidate.dueNanos <= target)
                               .min(Comparator.comparingLong((DueWork candidate) -> candidate.dueNanos)
                                              .thenComparingLong(candidate -> candidate.sequence))
                               .orElse(null);

                if (next == null) {
                    this.clockNanos = target;

                    return;
                }

                this.due.remove(next);
                this.clockNanos = Math.max(this.clockNanos, next.dueNanos);
            }

            next.work.fire();
        }
    }

    /**
     * Runs one step of each loop that has not stopped, on the calling thread, in the order the loops were started. A loop whose step is
     * interrupted, or whose stop was requested, ends.
     */
    public void stepLoops() {
        List<ServiceThread> stepped;

        synchronized (this.lock) {
            this.loops.removeIf(loop -> !loop.isAlive());

            stepped = List.copyOf(this.loops);
        }

        for (ServiceThread loop : stepped) {
            loop.stepDirect();
        }
    }


    /**
     * Runs a task on a pool. The direct service runs it on the calling thread.
     *
     * @param kind  the pool
     * @param label the label of the task, the name of its thread on the blocking pool
     * @param task  the task
     */
    @Override
    void dispatch(@NotNull LaneKind kind, @NotNull String label, @NotNull Runnable task) {
        task.run();
    }

    /**
     * Hands a scheduled task to the timer. The direct service keeps it until {@link #advance} moves the clock past its due time.
     *
     * @param work  the scheduled task
     * @param delay the time until the task runs
     */
    @Override
    void schedule(@NotNull ScheduledWork work, @NotNull Duration delay) {
        synchronized (this.lock) {
            this.due.add(new DueWork(work, this.clockNanos + delay.toNanos(), this.sequence++));
        }
    }

    /**
     * @return the number of threads that run the slices of a compute call, the caller included
     */
    @Override
    int getComputeParallelism() {
        return 1;
    }

    /**
     * Runs a helper of a compute call on the compute pool. The direct service runs it on the calling thread.
     *
     * @param helper the helper
     */
    @Override
    void executeCompute(@NotNull Runnable helper) {
        helper.run();
    }

    /**
     * @return {@code true} if the calling thread is a thread of the compute pool, {@code false} otherwise
     */
    @Override
    boolean isComputeThread() {
        return false;
    }

    /**
     * Starts a loop: on its own thread, or for the direct service on the test's steps.
     *
     * @param loop the loop
     */
    @Override
    void startLoop(@NotNull ServiceThread loop) {
        synchronized (this.lock) {
            this.loops.add(loop);
        }
    }

    /**
     * @return {@code true} if loops run on threads of their own, {@code false} if they run only on the test's steps
     */
    @Override
    boolean hasLoopThreads() {
        return false;
    }

    /**
     * Shuts the pools down after the root scope closed. The direct service drops its scheduled tasks and loops.
     */
    @Override
    void closePools() {
        synchronized (this.lock) {
            this.due.clear();
            this.loops.clear();
        }
    }
}
