package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptBudget;
import org.fogofwarlabs.sc4j.engine.script.ScriptFunction;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachineSettings;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Holds the functions, the preludes and the limits of a {@link ScriptConsole}.
 * <p>
 * The functions are global only while the preludes run. A prelude keeps references to them and defines the globals that the code of the clients
 * uses. The global object {@code sc4j} has two functions: {@code on(event, listener)} adds a listener of an event
 * ({@link ScriptConsole#sendEvent}) and returns a function that removes it; {@code addCondition(function)} adds a condition and returns its id,
 * which a prelude passes to a promise function ({@link ScriptConsoleCall#findCondition}).
 */
public final class ScriptConsoleDefinition {
    private static final long DEFAULT_STEP_LIMIT = 5_000_000L;
    private static final long HARD_FUEL_PER_STEP = 40_000L;

    /**
     * Represents a function of the console. The host function returns the result, or the id of the promise if the function returns a promise.
     */
    static final class DefinedFunction {
        private final int argumentCount;
        private final boolean promised;
        private final @NotNull Function<@NotNull ScriptConsole, @NotNull ScriptFunction> factory;

        private DefinedFunction(int argumentCount, boolean promised, @NotNull Function<@NotNull ScriptConsole, @NotNull ScriptFunction> factory) {
            this.argumentCount = argumentCount;
            this.promised      = promised;
            this.factory       = factory;
        }

        /**
         * @return the number of arguments the function expects
         */
        int getArgumentCount() {
            return this.argumentCount;
        }

        /**
         * @return {@code true} if the function returns a promise, {@code false} otherwise
         */
        boolean isPromised() {
            return this.promised;
        }

        /**
         * Creates a {@link ScriptFunction} instance for a console.
         *
         * @param console the console
         * @return the created {@link ScriptFunction} instance
         */
        @NotNull ScriptFunction createFunction(@NotNull ScriptConsole console) {
            return this.factory.apply(console);
        }
    }


    private final @NotNull Map<@NotNull String, @NotNull DefinedFunction> functions;
    private final @NotNull Map<@NotNull String, @NotNull String> preludes;

    private @NotNull ScriptBudget budget;
    private long memoryLimit;

    /**
     * Creates a {@link ScriptConsoleDefinition} instance without functions, with the default limits.
     */
    ScriptConsoleDefinition() {
        this.functions = new LinkedHashMap<>();
        this.preludes  = new LinkedHashMap<>();

        this.budget      = ScriptBudget.of(DEFAULT_STEP_LIMIT, ScriptBudget.UNLIMITED_FUEL, DEFAULT_STEP_LIMIT * HARD_FUEL_PER_STEP);
        this.memoryLimit = ScriptMachineSettings.DEFAULT_MEMORY_LIMIT;
    }

    /**
     * @return the functions by name, in the order of their definitions
     */
    @NotNull Map<@NotNull String, @NotNull DefinedFunction> getFunctions() {
        return this.functions;
    }

    /**
     * @return the sources of the preludes by file name, in the order of their definitions
     */
    @NotNull Map<@NotNull String, @NotNull String> getPreludes() {
        return this.preludes;
    }

    /**
     * @return the budget of each call of the machine
     */
    @NotNull ScriptBudget getBudget() {
        return this.budget;
    }

    /**
     * Sets the budget of each call of the machine: an evaluation, an event or a condition. By default a call runs at most 5,000,000 steps.
     *
     * @param budget the budget
     * @return this instance for chaining
     */
    public @NotNull ScriptConsoleDefinition setBudget(@NotNull ScriptBudget budget) {
        this.budget = budget;

        return this;
    }

    /**
     * @return the memory limit of the script machine in bytes
     */
    long getMemoryLimit() {
        return this.memoryLimit;
    }

    /**
     * Sets the memory limit of the script machine; by default {@link ScriptMachineSettings#DEFAULT_MEMORY_LIMIT}.
     *
     * @param memoryLimit the memory limit in bytes, at most {@link ScriptMachineSettings#MAXIMUM_MEMORY_LIMIT}
     * @return this instance for chaining
     */
    public @NotNull ScriptConsoleDefinition setMemoryLimit(long memoryLimit) {
        this.memoryLimit = memoryLimit;

        return this;
    }


    /**
     * Defines a function that returns its result directly. It runs on the machine's thread while the owner's thread is blocked in the machine
     * call, and may read the owner's state. A {@link RuntimeException} of the function is thrown in the script as an error.
     *
     * @param name          the name of the function
     * @param argumentCount the number of arguments it expects
     * @param function      the function
     * @return this instance for chaining
     * @throws IllegalArgumentException if the console has a function of the name
     */
    public @NotNull ScriptConsoleDefinition defineFunction(@NotNull String name, int argumentCount, @NotNull ScriptFunction function) {
        this.addFunction(name, new DefinedFunction(argumentCount, false, console -> function));

        return this;
    }

    /**
     * Defines a function that returns a promise. The owner settles it with the {@link ScriptConsolePromise} that the operation receives.
     *
     * @param name          the name of the function
     * @param argumentCount the number of arguments it expects
     * @param operation     the operation that a call starts
     * @return this instance for chaining
     * @throws IllegalArgumentException if the console has a function of the name
     */
    public @NotNull ScriptConsoleDefinition definePromiseFunction(@NotNull String name, int argumentCount, @NotNull ScriptConsoleOperation operation) {
        this.addFunction(name, new DefinedFunction(argumentCount, true, console -> console.createStart(operation)));

        return this;
    }

    private void addFunction(@NotNull String name, @NotNull DefinedFunction function) {
        if (this.functions.putIfAbsent(name, function) != null) {
            throw Exceptions.newIllegalArgumentException("The console already has a function {0}.", name);
        }
    }

    /**
     * Adds code that runs once when the console opens, after the functions are defined, in the order of the calls. The file counts as
     * host code ({@link ScriptConsole#isHostFile}): the debugger does not pause in it and error stacks do not contain it.
     *
     * @param fileName the file name of the code
     * @param source   the code
     * @return this instance for chaining
     * @throws IllegalArgumentException if the console has a prelude of the file name
     */
    public @NotNull ScriptConsoleDefinition addPrelude(@NotNull String fileName, @NotNull String source) {
        if (fileName.equals(ScriptConsole.PRELUDE_FILE_NAME) || this.preludes.putIfAbsent(fileName, source) != null) {
            throw Exceptions.newIllegalArgumentException("The console already has a prelude {0}.", fileName);
        }

        return this;
    }
}
