package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Answers a request of a connection.
 */
final class RequestReply implements ControlReply {
    private final @NotNull ScriptInspector inspector;
    private final @NotNull ScriptInspectorRequest request;

    /**
     * Creates a {@link RequestReply} instance.
     *
     * @param inspector the inspector of the connection
     * @param request   the request
     */
    RequestReply(@NotNull ScriptInspector inspector, @NotNull ScriptInspectorRequest request) {
        this.inspector = inspector;
        this.request   = request;
    }

    /**
     * @return {@code true} if somebody still waits for the answer, {@code false} once the connection that asked closed
     */
    @Override
    public boolean isConnected() {
        return this.request.isConnected();
    }


    /**
     * Answers with a result.
     *
     * @param result the result, of texts, whole numbers and maps of them
     */
    @Override
    public void succeed(@NotNull Map<@NotNull String, @Nullable Object> result) {
        this.request.reply(result);
    }

    /**
     * Answers with an error.
     *
     * @param message the message
     */
    @Override
    public void fail(@NotNull String message) {
        this.request.fail(message);
    }

    /**
     * Answers an advance whose condition threw: with its result and the exception details.
     *
     * @param failure what the condition threw
     * @param result  the result of the advance until then
     */
    @Override
    public void failCondition(@NotNull ScriptException failure, @NotNull Map<@NotNull String, @Nullable Object> result) {
        Map<String, Object> described = new LinkedHashMap<>(result);

        described.put("exceptionDetails", this.inspector.createExceptionDetails(failure));

        this.request.reply(described);
    }
}
