package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Takes the one answer of a {@link ControlOperation}: for a request of a connection ({@link RequestReply}) or for the promise of script code
 * ({@link PromiseReply}).
 */
interface ControlReply {
    /**
     * @return {@code true} if somebody still waits for the answer, {@code false} once the connection that asked closed
     */
    boolean isConnected();


    /**
     * Answers with a result.
     *
     * @param result the result, of texts, whole numbers and maps of them
     */
    void succeed(@NotNull Map<@NotNull String, @Nullable Object> result);

    /**
     * Answers with an error.
     *
     * @param message the message
     */
    void fail(@NotNull String message);

    /**
     * Answers an advance whose condition threw.
     *
     * @param failure what the condition threw
     * @param result  the result of the advance until then
     */
    void failCondition(@NotNull ScriptException failure, @NotNull Map<@NotNull String, @Nullable Object> result);
}
