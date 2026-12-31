package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Signals that a parameter of a request is missing or has another type than the domain reads ({@link ScriptInspectorRequest}). The inspector
 * answers the request with an error that names the parameter.
 */
public final class ScriptInspectorParameterException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link ScriptInspectorParameterException} instance.
     *
     * @param message the message, which names the parameter
     */
    ScriptInspectorParameterException(@NotNull String message) {
        super(message);
    }
}
