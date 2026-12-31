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
 * Collects what the code of a {@link ScriptConsole} sees, and its limits.
 * <p>
 * The functions are global only while the preludes run: a prelude takes them and defines what the code of the connection uses, as globals of
 * its own. It also reaches the object {@code sc4j}, whose {@code on(event, listener)} listens to an event of the owner
 * ({@link ScriptConsole#sendEvent}) and returns a function that ends the listening, and whose {@code addCondition(function)} returns the id
 * of a condition ({@link ScriptConsole#getCondition}).
 */
public final class ScriptConsoleDefinition {
    private static final long DEFAULT_STEP_LIMIT = 5_000_000L;
    private static final long HARD_FUEL_PER_STEP = 40_000L;

    /**
     * A function of the console: its host function returns the result, or the id of the promise that the scripts create.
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
         * Creates the host function for a console.
         *
         * @param console the console
         * @return the host function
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
     * Sets the budget of each call of the machine: an evaluation, an event or a condition. By default a call takes at most 5,000,000 steps.
     *
     * @param budget the budget
     * @return this instance for chaining
     */
    public @NotNull ScriptConsoleDefinition setBudget(@NotNull ScriptBudget budget) {
        this.budget = budget;

        return this;
    }

    /**
     * @return the largest memory of the scripts in bytes
     */
    long getMemoryLimit() {
        return this.memoryLimit;
    }

    /**
     * Sets the largest memory of the scripts; by default {@link ScriptMachineSettings#DEFAULT_MEMORY_LIMIT}.
     *
     * @param memoryLimit the largest memory in bytes, at most {@link ScriptMachineSettings#MAXIMUM_MEMORY_LIMIT}
     * @return this instance for chaining
     */
    public @NotNull ScriptConsoleDefinition setMemoryLimit(long memoryLimit) {
        this.memoryLimit = memoryLimit;

        return this;
    }


    /**
     * Defines a function that returns at once. It runs while the owner's thread waits for the machine, so it may read the owner's state. An
     * exception of it becomes an error of the script.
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
     * Defines a function that returns a promise, which the owner settles later.
     *
     * @param name          the name of the function
     * @param argumentCount the number of arguments it expects
     * @param operation     starts the work of a call
     * @return this instance for chaining
     * @throws IllegalArgumentException if the console has a function of the name
     */
    public @NotNull ScriptConsoleDefinition definePromiseFunction(@NotNull String name, int argumentCount,
                                                                  @NotNull ScriptConsoleOperation operation) {
        this.addFunction(name, new DefinedFunction(argumentCount, true, console -> console.createStart(operation)));

        return this;
    }

    private void addFunction(@NotNull String name, @NotNull DefinedFunction function) {
        if (this.functions.putIfAbsent(name, function) != null) {
            throw Exceptions.newIllegalArgumentException("The console has a function {0} already.", name);
        }
    }

    /**
     * Adds code that runs once when the console opens, after the functions are defined, in the order of the calls. The file is one of the
     * host's own code: the debugger skips it and the stacks of errors leave it out.
     *
     * @param fileName the file name of the code
     * @param source   the code
     * @return this instance for chaining
     * @throws IllegalArgumentException if the console has a prelude of the file name
     */
    public @NotNull ScriptConsoleDefinition addPrelude(@NotNull String fileName, @NotNull String source) {
        if (fileName.equals(ScriptConsole.PRELUDE_FILE_NAME) || this.preludes.putIfAbsent(fileName, source) != null) {
            throw Exceptions.newIllegalArgumentException("The console has a prelude {0} already.", fileName);
        }

        return this;
    }
}
