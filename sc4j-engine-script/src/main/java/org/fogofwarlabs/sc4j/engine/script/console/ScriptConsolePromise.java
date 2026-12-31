package org.fogofwarlabs.sc4j.engine.script.console;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents the promise of one call of a promise function ({@link ScriptConsoleOperation}). The owner settles it once, on its thread and not
 * from within a function of the console. The code after the {@code await} runs within the settling call and may start the next operation; an
 * error that ends it goes to the connection.
 */
public final class ScriptConsolePromise {
    private final @NotNull ScriptConsole console;
    private final int id;

    private boolean settled;

    /**
     * Creates a {@link ScriptConsolePromise} instance that is not settled.
     *
     * @param console the console
     * @param id      the id of the promise in the machine
     */
    ScriptConsolePromise(@NotNull ScriptConsole console, int id) {
        this.console = console;
        this.id      = id;

        this.settled = false;
    }

    /**
     * @return {@code true} if the promise was resolved or rejected, {@code false} otherwise
     */
    public boolean isSettled() {
        return this.settled;
    }


    /**
     * Resolves the promise; does nothing if it is settled or the console is closed.
     *
     * @param value the value, a plain value of {@link org.fogofwarlabs.sc4j.engine.script.ScriptMachine}, or {@code null} for
     *              {@code undefined}
     * @throws IllegalArgumentException if the value is no plain value
     * @throws IllegalStateException    if a function of the console runs
     */
    public void resolve(@Nullable Object value) {
        this.settle(false, value);
    }

    /**
     * Rejects the promise with an error; does nothing if it is settled or the console is closed.
     *
     * @param message the message of the error
     * @throws IllegalStateException if a function of the console runs
     */
    public void reject(@NotNull String message) {
        this.settle(true, message);
    }

    private void settle(boolean failed, @Nullable Object value) {
        if (this.settled) {
            return;
        }

        this.console.settle(this.id, failed, value);
        this.settled = true;
    }
}
