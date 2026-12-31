package org.fogofwarlabs.sc4j.engine.script.console;

import org.jetbrains.annotations.NotNull;

/**
 * Gives the code of a {@link ScriptConsole} its functions. A console may have more than one API, such as one of its owner and one of a mod;
 * their functions and preludes share one machine.
 */
@FunctionalInterface
public interface ScriptConsoleApi {
    /**
     * Adds the functions and preludes of the API to a console that opens.
     *
     * @param definition the definition of the console
     */
    void define(@NotNull ScriptConsoleDefinition definition);
}
