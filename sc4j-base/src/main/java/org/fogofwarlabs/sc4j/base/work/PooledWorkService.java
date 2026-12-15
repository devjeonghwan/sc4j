package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs the work of a {@link WorkService} on its pools: virtual threads for the blocking lane, a bounded platform pool for the background lane,
 * a private fork-join pool for the compute lane and one timer thread.
 */
final class PooledWorkService extends WorkService {
    private static final @NotNull String BACKGROUND_THREAD_PREFIX = "sc4j-background-";
    private static final @NotNull String COMPUTE_THREAD_PREFIX = "sc4j-compute-";
    private static final @NotNull String TIMER_THREAD_NAME = "sc4j-timer";
    /**
     * The time an idle background thread stays before it ends.
     */
    private static final long BACKGROUND_KEEP_ALIVE_SECONDS = 30L;

    /**
     * A thread of the compute pool.
     */
    private static final class ComputeThread extends ForkJoinWorkerThread {
        private ComputeThread(@NotNull ForkJoinPool pool, @NotNull String name) {
            super(null, pool, true);

            this.setName(name);
            this.setPriority(WorkPriority.NORMAL.getValue());
        }
    }


    private final @NotNull ThreadPoolExecutor background;
    private final @NotNull ForkJoinPool compute;
    private final @NotNull ScheduledThreadPoolExecutor timer;

    /**
     * Creates a {@link PooledWorkService} instance; the pools start their threads when work needs them.
     *
     * @param settings the sizes of the pools and the stop timeout of the scopes
     */
    PooledWorkService(@NotNull WorkSettings settings) {
        super(settings);

        AtomicInteger computeNumbers = new AtomicInteger();

        this.background = new ThreadPoolExecutor(settings.getBackgroundThreads(), settings.getBackgroundThreads(),
                                                 BACKGROUND_KEEP_ALIVE_SECONDS, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                                                 Thread.ofPlatform()
                                                       .name(BACKGROUND_THREAD_PREFIX, 1)
                                                       .daemon(true)
                                                       .priority(WorkPriority.BELOW_NORMAL.getValue())
                                                       .factory());
        this.compute    = new ForkJoinPool(settings.getComputeThreads(),
                                           pool -> new ComputeThread(pool, COMPUTE_THREAD_PREFIX + computeNumbers.incrementAndGet()), null, false);
        this.timer      = new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().name(TIMER_THREAD_NAME).daemon(true).factory());

        this.background.allowCoreThreadTimeOut(true);
        this.timer.setRemoveOnCancelPolicy(true);
    }

    @Override
    void dispatch(@NotNull LaneKind kind, @NotNull String label, @NotNull Runnable task) {
        switch (kind) {
            case BLOCKING -> Thread.ofVirtual().name(label).start(task);
            case BACKGROUND -> this.background.execute(task);
        }
    }

    @Override
    void schedule(@NotNull ScheduledWork work, @NotNull Duration delay) {
        work.setTimer(this.timer.schedule(work::fire, delay.toNanos(), TimeUnit.NANOSECONDS));
    }

    @Override
    int getComputeParallelism() {
        return this.compute.getParallelism() + 1;
    }

    @Override
    void executeCompute(@NotNull Runnable helper) {
        this.compute.execute(helper);
    }

    @Override
    boolean isComputeThread() {
        return Thread.currentThread() instanceof ComputeThread thread && thread.getPool() == this.compute;
    }

    @Override
    void startLoop(@NotNull ServiceThread loop) {
        loop.start();
    }

    @Override
    boolean hasLoopThreads() {
        return true;
    }

    @Override
    void closePools() {
        this.timer.shutdownNow();
        this.background.shutdown();
        this.compute.shutdown();
    }
}
