package org.fogofwarlabs.sc4j.engine.client.host;

import java.time.Duration;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.jetbrains.annotations.NotNull;

/**
 * Lets the game's window step aside ({@link HostWindow#setYielding}) before another prompt shows its window, and come back after the answer. The window
 * changes on its own thread, once per frame ({@link #update}); a question that no frame takes in time is sent anyway.
 */
@ClosedToMods("Use ModFiles, Permissions and ModContext.openWebsite.")
public final class ClientUserPrompt implements UserPrompt {
    private static final @NotNull Duration FRAME_WAIT = Duration.ofMillis(500);

    private final @NotNull UserPrompt prompt;
    private final @NotNull Executor executor;

    private final @NotNull AtomicInteger openQuestions;
    private final @NotNull Queue<@NotNull CompletableFuture<Void>> waiting;

    private volatile boolean updated;
    private boolean yielding;

    /**
     * Creates a {@link ClientUserPrompt} instance without a window.
     *
     * @param prompt   the prompt that asks the user
     * @param executor sends the questions
     */
    public ClientUserPrompt(@NotNull UserPrompt prompt, @NotNull Executor executor) {
        this.prompt   = prompt;
        this.executor = executor;

        this.openQuestions = new AtomicInteger();
        this.waiting       = new ConcurrentLinkedQueue<>();

        this.updated  = false;
        this.yielding = false;
    }

    /**
     * Makes the window step aside or come back; the client host calls it once per frame on the window's thread.
     *
     * @param window the game's window
     */
    public void update(@NotNull HostWindow window) {
        boolean wanted = this.openQuestions.get() > 0;

        this.updated = true;

        if (wanted != this.yielding) {
            this.yielding = wanted;
            window.setYielding(wanted);
        }

        if (wanted) {
            CompletableFuture<Void> question = this.waiting.poll();

            while (question != null) {
                question.complete(null);
                question = this.waiting.poll();
            }
        }
    }

    /**
     * Asks for permissions in one window. Questions may overlap; the prompt shows them one after another. A failed future allows nothing.
     *
     * @param permissions the permissions, at least one
     * @return the future of the permissions the user allowed; the user refused the others
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        return this.send(() -> this.prompt.ask(permissions));
    }

    /**
     * Opens the file window of the system. What the user picks is the permission to use it for the run.
     *
     * @param kind   what is picked
     * @param choice what the window offers
     * @return the future of the permissions of the picked places, empty if the user cancelled
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
        return this.send(() -> this.prompt.choose(kind, choice));
    }

    /**
     * Shows a web address and opens it in the user's browser once the user confirms. Every call asks.
     *
     * @param address the {@code http} or {@code https} address
     * @return the future of whether the address was opened
     */
    @Override
    public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
        return this.send(() -> this.prompt.openWebsite(address));
    }

    private <T> @NotNull CompletableFuture<T> send(@NotNull Supplier<@NotNull CompletableFuture<T>> question) {
        CompletableFuture<Void> ready = new CompletableFuture<>();

        this.openQuestions.incrementAndGet();

        if (this.updated) {
            ready.completeOnTimeout(null, FRAME_WAIT.toMillis(), TimeUnit.MILLISECONDS);
            this.waiting.add(ready);
        } else {
            ready.complete(null);
        }

        return ready.thenComposeAsync(ignored -> question.get(), this.executor).whenComplete((answer, failure) -> this.openQuestions.decrementAndGet());
    }
}
