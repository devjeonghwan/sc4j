package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsolePromise;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Settles the promise of script code.
 */
final class PromiseReply implements ControlReply {
    private final @NotNull ScriptConsolePromise promise;

    /**
     * Creates a {@link PromiseReply} instance.
     *
     * @param promise the promise
     */
    PromiseReply(@NotNull ScriptConsolePromise promise) {
        this.promise = promise;
    }

    /**
     * @return {@code true}: the console does not know which connection started the code
     */
    @Override
    public boolean isConnected() {
        return true;
    }


    /**
     * Resolves the promise with a result, an empty one as {@code undefined}.
     *
     * @param result the result, of texts, whole numbers and maps of them
     */
    @Override
    public void succeed(@NotNull Map<@NotNull String, @Nullable Object> result) {
        this.promise.resolve(result.isEmpty() ? null : result);
    }

    /**
     * Rejects the promise with an error.
     *
     * @param message the message
     */
    @Override
    public void fail(@NotNull String message) {
        this.promise.reject(message);
    }

    /**
     * Rejects the promise with the error of the condition.
     *
     * @param failure what the condition threw
     * @param result  the result of the advance until then
     */
    @Override
    public void failCondition(@NotNull ScriptException failure, @NotNull Map<@NotNull String, @Nullable Object> result) {
        this.promise.reject(String.valueOf(failure.getMessage()));
    }
}
