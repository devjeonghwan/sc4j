package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;

/**
 * Starts the work of a function that returns a promise ({@link ScriptConsoleDefinition#definePromiseFunction}).
 */
@FunctionalInterface
public interface ScriptConsoleOperation {
    /**
     * Reads the arguments and records the work. The code that called the function still runs, so the owner does the work and settles the
     * promise after the call.
     *
     * @param call    the call with its arguments
     * @param promise the promise that the function returns
     * @throws ScriptException if the arguments are wrong, which rejects the promise
     */
    void start(@NotNull ScriptCall call, @NotNull ScriptConsolePromise promise) throws ScriptException;
}
