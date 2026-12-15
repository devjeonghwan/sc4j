package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Owns every thread of a process: the shared pools and the dedicated threads of its scopes. The program's main creates one
 * ({@link #create}), hands scopes of its root ({@link #getRoot()}) to the objects it creates and closes it last; a test uses the direct
 * service ({@link #createDirect()}).
 * <p>
 * The pools are the blocking lane (one virtual thread per task), the background lane (platform threads below normal priority, named
 * {@code sc4j-background-N}), the compute lane (a private fork-join pool, named {@code sc4j-compute-N}) and the timer ({@code sc4j-timer}),
 * which only hands scheduled tasks to their lane. Every thread of the service is a daemon, so a missed close never keeps the process alive.
 */
public abstract sealed class WorkService implements AutoCloseable permits PooledWorkService, DirectWorkService {
    private static final @NotNull Logger LOGGER = Logger.of(WorkService.class);
    private static final @NotNull String ROOT_SCOPE_NAME = "process";
    private static final @NotNull String NUMBER_SEPARATOR = "-";

    /**
     * Creates a {@link WorkService} instance with pools of the given sizes. No thread starts before work needs it.
     *
     * @param settings the sizes of the pools and the stop timeout of the scopes
     * @return the created {@link WorkService} instance
     */
    public static @NotNull WorkService create(@NotNull WorkSettings settings) {
        return new PooledWorkService(settings);
    }

    /**
     * Creates a {@link DirectWorkService} instance for tests: blocking and background tasks run on the submitting thread, the compute lane has
     * parallelism {@code 1}, and scheduled tasks and loops run only when the test advances them.
     *
     * @return the created {@link DirectWorkService} instance
     */
    public static @NotNull DirectWorkService createDirect() {
        return new DirectWorkService();
    }

    /**
     * Logs the failure of a task as a warning, and its stack trace at debug level.
     *
     * @param label     the label of the task
     * @param scope     the scope of the task
     * @param throwable the failure
     */
    static void logFailure(@NotNull String label, @NotNull WorkScope scope, @NotNull Throwable throwable) {
        WorkService.logFailure(label + " failed in " + scope.getName(), throwable);
    }

    /**
     * Logs a failure as a warning, and its stack trace at debug level.
     *
     * @param what      what failed, such as {@code "thread sc4j-timer ended"}
     * @param throwable the failure
     */
    static void logFailure(@NotNull String what, @NotNull Throwable throwable) {
        LOGGER.warning("WORK: {0}: {1}", what, throwable);

        if (LOGGER.isEnabled(LogLevel.DEBUG)) {
            LOGGER.exception(LogLevel.DEBUG, throwable, "WORK: {0}", what);
        }
    }

    /**
     * Rethrows a {@link RuntimeException} or an {@link Error} as is and returns any other failure as the checked type, for the caller to throw.
     *
     * @param failure the failure of a task
     * @param <E>     the type of the checked failure
     * @return the failure as the checked type
     */
    @SuppressWarnings("unchecked")
    static <E extends Exception> @NotNull E rethrowUnchecked(@NotNull Throwable failure) {
        if (failure instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }

        if (failure instanceof Error error) {
            throw error;
        }

        return (E) failure;
    }


    private final @NotNull WorkSettings settings;
    private final @NotNull Map<@NotNull String, @NotNull AtomicInteger> threadNumbers;

    private final @NotNull WorkScope root;

    /**
     * Creates a {@link WorkService} instance with its root scope.
     *
     * @param settings the sizes of the pools and the stop timeout of the scopes
     */
    WorkService(@NotNull WorkSettings settings) {
        this.settings      = settings;
        this.threadNumbers = new ConcurrentHashMap<>();

        this.root = new WorkScope(this, null, ROOT_SCOPE_NAME);
    }

    /**
     * @return the sizes of the pools and the stop timeout of the scopes
     */
    public @NotNull WorkSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the process scope, the root of every other scope of the service
     */
    public @NotNull WorkScope getRoot() {
        return this.root;
    }


    /**
     * Runs a task on a pool.
     *
     * @param kind  the pool
     * @param label the label of the task, the name of its thread on the blocking pool
     * @param task  the task
     */
    abstract void dispatch(@NotNull LaneKind kind, @NotNull String label, @NotNull Runnable task);

    /**
     * Hands a scheduled task to the timer.
     *
     * @param work  the scheduled task
     * @param delay the time until the task runs
     */
    abstract void schedule(@NotNull ScheduledWork work, @NotNull Duration delay);

    /**
     * @return the number of threads that run the slices of a compute call, the caller included
     */
    abstract int getComputeParallelism();

    /**
     * Runs a helper of a compute call on the compute pool.
     *
     * @param helper the helper
     */
    abstract void executeCompute(@NotNull Runnable helper);

    /**
     * @return {@code true} if the calling thread is a thread of the compute pool, {@code false} otherwise
     */
    abstract boolean isComputeThread();

    /**
     * Starts a loop: on its own thread, or for the direct service on the test's steps.
     *
     * @param loop the loop
     */
    abstract void startLoop(@NotNull ServiceThread loop);

    /**
     * @return {@code true} if loops run on threads of their own, {@code false} if they run only on the test's steps
     */
    abstract boolean hasLoopThreads();

    /**
     * Shuts the pools down after the root scope closed.
     */
    abstract void closePools();

    /**
     * Creates the unstarted platform daemon thread of a dedicated thread, with the spec's name, priority and stack size and a handler that
     * logs what ends it.
     *
     * @param spec the spec of the thread
     * @param body the body of the thread
     * @return the created thread
     */
    @NotNull Thread createThread(@NotNull ThreadSpec spec, @NotNull Runnable body) {
        String name = spec.getName();

        if (spec.isNumbered()) {
            name += NUMBER_SEPARATOR + this.threadNumbers.computeIfAbsent(name, key -> new AtomicInteger()).incrementAndGet();
        }

        Thread.Builder.OfPlatform builder = Thread.ofPlatform().name(name).daemon(true).priority(spec.getPriority().getValue());

        if (spec.getStackSize() != ThreadSpec.DEFAULT_STACK_SIZE) {
            builder.stackSize(spec.getStackSize());
        }

        builder.uncaughtExceptionHandler((thread, throwable) -> WorkService.logFailure("thread " + thread.getName() + " ended", throwable));

        return builder.unstarted(body);
    }


    /**
     * Closes the root scope, which closes every scope of the service and waits for their work up to the stop timeout, then shuts the pools
     * down. Closing again does nothing.
     */
    @Override
    public void close() {
        this.root.close();
        this.closePools();
    }
}
