package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Represents a script machine whose code comes from the connection of a {@link ScriptInspector}: the console is the inspector's target, so a
 * client declares functions, runs code and awaits promises in it. The {@link ScriptConsoleApi} of its owners give the code its functions.
 * <p>
 * Owner's thread: one thread opens and closes the console, sends the events, tests the conditions, settles the promises and calls
 * {@link ScriptInspector#runRequests()}. It waits for each call of the machine; the functions of the APIs run on the machine's thread during
 * that wait, so they may read the owner's state. They call no method of the console that runs the machine.
 * <p>
 * Errors: an error of a listener, or of the code after a settled promise, goes to the connection as an exception, and the owner goes on.
 * When a listener exceeds the budget or the memory, or the machine traps, the console removes every listener of the event, since the machine
 * cannot tell which one ran. When the code behind an await does, the requests that wait for a promise are answered with that error, since the
 * machine cannot tell which promise the code would have settled.
 * <p>
 * Life: the machine keeps its state until the console closes. The names that the connection's code declared with {@code var} and
 * {@code function} stay for its later code and for the conditions, until that code exceeds a limit; properties of {@code globalThis} stay
 * longer. The names of {@code let}, {@code const} and {@code class} end with their evaluation. The machine is no part of a game's state.
 */
public final class ScriptConsole implements ScriptInspectorTarget, AutoCloseable {
    /**
     * The file name of the console's own prelude.
     */
    static final @NotNull String PRELUDE_FILE_NAME = "sc4j:console.js";

    private static final @NotNull Logger LOGGER = Logger.of(ScriptConsole.class);

    private static final @NotNull String PRELUDE_RESOURCE = "console.js";
    private static final long SEED = 1;

    /**
     * The global functions of the console's own prelude.
     */
    private static final @NotNull String ADD_FUNCTION = "sc4j.addFunction";
    private static final @NotNull String REMOVE_FUNCTIONS = "sc4j.removeFunctions";
    private static final @NotNull String SEND_EVENT = "sc4j.sendEvent";
    private static final @NotNull String REMOVE_LISTENERS = "sc4j.removeListeners";
    private static final @NotNull String TEST_CONDITION = "sc4j.testCondition";
    private static final @NotNull String REMOVE_CONDITION = "sc4j.removeCondition";
    private static final @NotNull String SETTLE = "sc4j.settle";

    private static final @NotNull String ADD_CONDITION_FUNCTION = "function (condition) { return sc4j.addCondition(condition); }";


    /**
     * Opens a console: starts the script runtime, defines the functions of the APIs, runs their preludes and attaches the console to the
     * inspector, whose server runs.
     *
     * @param name      the name of the console, which the inspector shows for the target
     * @param work      the work scope of the script runtime
     * @param inspector the inspector
     * @param apis      the APIs, in the order of their definitions
     * @return the opened {@link ScriptConsole} instance
     * @throws IOException              if the script runtime does not start, as on a platform without the wasmtime library
     * @throws ScriptException          if a prelude fails; the message names its file
     * @throws IllegalArgumentException if the APIs define a name twice
     * @throws IllegalStateException    if the server of the inspector does not run
     */
    public static @NotNull ScriptConsole open(@NotNull String name, @NotNull WorkScope work, @NotNull ScriptInspector inspector,
                                              @NotNull List<? extends ScriptConsoleApi> apis) throws IOException, ScriptException {
        if (!inspector.isRunning()) {
            throw Exceptions.newIllegalStateException("The server of the inspector {0} does not run", inspector.getName());
        }

        ScriptConsoleDefinition definition = new ScriptConsoleDefinition();

        for (ScriptConsoleApi api : apis) {
            api.define(definition);
        }

        ScriptRuntime runtime = ScriptRuntime.open(work);

        try {
            return new ScriptConsole(name, inspector, runtime, definition);
        } catch (ScriptException | RuntimeException exception) {
            runtime.close();

            throw exception;
        }
    }

    private static @NotNull ScriptMachine createMachine(@NotNull ScriptRuntime runtime, @NotNull ScriptConsoleDefinition definition) {
        ScriptMachine created = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setMemoryLimit(definition.getMemoryLimit())
                                                                                             .setClock(System::currentTimeMillis)
                                                                                             .setDebuggable(true)
                                                                                             .build());

        created.setBudget(definition.getBudget());

        return created;
    }

    private static @NotNull String readPreludeSource() {
        try (InputStream input = ScriptConsole.class.getResourceAsStream(PRELUDE_RESOURCE)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The resource {0} is missing", PRELUDE_RESOURCE);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }


    private final @NotNull String name;
    private final @NotNull ScriptInspector inspector;

    private final @NotNull ScriptRuntime runtime;
    private final @NotNull ScriptMachine machine;
    private final @NotNull ScriptDebugger debugger;

    private final @NotNull Set<@NotNull String> hostFiles;

    /**
     * The events that code listens to, or listened to when the event was sent the last time; not the event that is sent now, unless code
     * listened to it again meanwhile.
     */
    private final @NotNull Set<@NotNull String> listenedEvents;
    private int nextPromiseId;

    /**
     * The thread that runs a function of the console, or {@code null} while none runs.
     */
    private volatile @Nullable Thread functionThread;

    private boolean closed;

    private ScriptConsole(@NotNull String name, @NotNull ScriptInspector inspector, @NotNull ScriptRuntime runtime,
                          @NotNull ScriptConsoleDefinition definition) throws ScriptException {
        this.name      = name;
        this.inspector = inspector;

        this.runtime  = runtime;
        this.machine  = createMachine(runtime, definition);
        this.debugger = Objects.requireNonNull(this.machine.findDebugger());

        this.hostFiles = new HashSet<>(definition.getPreludes().keySet());

        this.listenedEvents = new HashSet<>();
        this.nextPromiseId  = 1;

        this.functionThread = null;

        this.closed = false;

        this.hostFiles.add(PRELUDE_FILE_NAME);

        try {
            this.debugger.setSkippedFiles(this.hostFiles::contains);
            this.runPreludes(definition);
        } catch (ScriptException | RuntimeException exception) {
            this.machine.close();

            throw exception;
        }

        this.inspector.attach(this);
    }

    /**
     * @return the name of the target, the title of its entry in the discovery list of DevTools
     */
    @Override
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the debugger of the machine
     */
    @Override
    public @NotNull ScriptDebugger getDebugger() {
        return this.debugger;
    }

    /**
     * @return the sources of the script files that DevTools lists and sets breakpoints in, by file name as the machine evaluated them: none,
     *         since the code of the connection has no file
     */
    @Override
    public @NotNull Map<String, String> getSources() {
        return Map.of();
    }

    /**
     * Tells whether a file belongs to the host's own code.
     *
     * @param fileName the file name, as the machine evaluated the file
     * @return {@code true} if the file is of the host's own code, {@code false} otherwise; by default {@code false}
     */
    @Override
    public boolean isHostFile(@NotNull String fileName) {
        return this.hostFiles.contains(fileName);
    }

    /**
     * Tells whether code may listen to an event. An owner asks it before it builds the values of a frequent event.
     *
     * @param event the name of the event
     * @return {@code false} if no code listened to the event since it was sent the last time, {@code true} otherwise
     */
    public boolean isListened(@NotNull String event) {
        return this.listenedEvents.contains(event);
    }


    private void runPreludes(@NotNull ScriptConsoleDefinition definition) throws ScriptException {
        this.defineFunction("sc4j.writeLine", 2, call -> {
            this.inspector.sendConsoleMessage(this, Objects.requireNonNull(LogLevel.parse(call.getString(0))), call.getString(1));

            return null;
        });
        this.defineFunction("sc4j.reportError", 2, call -> {
            this.inspector.sendException(this, call.getString(0), call.isNull(1) ? null : call.getString(1));

            return null;
        });
        this.defineFunction("sc4j.reportListened", 1, call -> {
            this.listenedEvents.add(call.getString(0));

            return null;
        });
        this.runPrelude(PRELUDE_FILE_NAME, readPreludeSource());

        for (Map.Entry<String, ScriptConsoleDefinition.DefinedFunction> entry : definition.getFunctions().entrySet()) {
            ScriptConsoleDefinition.DefinedFunction function = entry.getValue();

            this.defineFunction(entry.getKey(), function.getArgumentCount(), function.createFunction(this));
            this.machine.call(ADD_FUNCTION, entry.getKey(), function.isPromised());
        }

        for (Map.Entry<String, String> prelude : definition.getPreludes().entrySet()) {
            this.runPrelude(prelude.getKey(), prelude.getValue());
        }

        this.machine.call(REMOVE_FUNCTIONS);
    }

    private void runPrelude(@NotNull String fileName, @NotNull String source) throws ScriptException {
        try {
            this.machine.run(fileName, source);
        } catch (ScriptException exception) {
            String stack = exception.findScriptStack();

            throw new ScriptException(Exceptions.format("The prelude {0} failed: {1}{2}", fileName, exception.getMessage(),
                                                         stack == null ? "" : "\n" + stack));
        }
    }

    /**
     * Defines a host function whose exceptions become errors of the script; an {@link Error} traps the machine.
     */
    private void defineFunction(@NotNull String functionName, int argumentCount, @NotNull ScriptFunction function) throws ScriptException {
        this.machine.defineFunction(functionName, argumentCount, call -> {
            Thread previous = this.functionThread;

            this.functionThread = Thread.currentThread();

            try {
                return function.call(call);
            } catch (RuntimeException exception) {
                LOGGER.exception(LogLevel.ERROR, exception, "SCRIPT CONSOLE: the function {0} failed", functionName);

                throw new ScriptException(Exceptions.format("{0} failed: {1}", functionName, exception.getMessage()));
            } finally {
                this.functionThread = previous;
            }
        });
    }

    /**
     * Creates the host function that starts an operation and returns the id of its promise.
     *
     * @param operation the operation
     * @return the host function
     */
    @NotNull ScriptFunction createStart(@NotNull ScriptConsoleOperation operation) {
        return call -> {
            int id = this.nextPromiseId++;

            operation.start(call, new ScriptConsolePromise(this, id));

            return id;
        };
    }

    /**
     * Calls the listeners of an event. An error of a listener goes to the connection and the next listener runs. Does nothing if no code
     * listens or the console is closed.
     *
     * @param event  the name of the event
     * @param values the values that the listeners get, plain values of {@link ScriptMachine}
     * @throws IllegalArgumentException if a value is no plain value
     * @throws IllegalStateException    if a function of the console runs
     */
    public void sendEvent(@NotNull String event, @Nullable Object @NotNull ... values) {
        this.checkNoFunction();

        if (this.closed || !this.listenedEvents.contains(event)) {
            return;
        }

        Object[] arguments = new Object[values.length + 1];

        arguments[0] = event;
        System.arraycopy(values, 0, arguments, 1, values.length);

        this.listenedEvents.remove(event);

        try {
            // The count is that before the code behind an await ran, whose new listeners report themselves.
            if (!(this.machine.call(SEND_EVENT, arguments) instanceof Integer count) || count != 0) {
                this.listenedEvents.add(event);
            }
        } catch (ScriptException exception) {
            this.report(exception);
            this.removeListeners(event, exception);
        }
    }

    /**
     * Removes the listeners of an event whose sending failed.
     */
    private void removeListeners(@NotNull String event, @NotNull ScriptException failure) {
        String message = Exceptions.format("The listeners of the event {0} were removed, since one of them exceeded a limit", event);

        this.listenedEvents.remove(event);

        try {
            if (!Boolean.TRUE.equals(this.machine.call(REMOVE_LISTENERS, event))) {
                this.inspector.failAwaited(this, failure);
            }
        } catch (ScriptException exception) {
            this.report(exception);
            this.inspector.failAwaited(this, exception);
        }

        LOGGER.warning("SCRIPT CONSOLE: {0}", message);
        this.inspector.sendConsoleMessage(this, LogLevel.WARNING, message);
    }

    private void report(@NotNull ScriptException exception) {
        this.inspector.sendException(this, String.valueOf(exception.getMessage()), exception.findScriptStack());
    }

    /**
     * Settles a promise and runs the code that waits for it.
     *
     * @param promiseId the id of the promise
     * @param failed    whether the promise is rejected
     * @param value     the value, or the message of the error
     * @throws IllegalArgumentException if the value is no plain value
     * @throws IllegalStateException    if a function of the console runs
     */
    void settle(int promiseId, boolean failed, @Nullable Object value) {
        this.checkNoFunction();

        if (this.closed) {
            return;
        }

        try {
            this.machine.call(SETTLE, promiseId, failed, value);
        } catch (ScriptException exception) {
            this.report(exception);
            this.inspector.failAwaited(this, exception);
        }
    }

    private void checkNoFunction() {
        if (this.functionThread == Thread.currentThread()) {
            throw Exceptions.newIllegalStateException("A function of the console {0} runs", this.name);
        }
    }

    /**
     * Creates a condition from an expression, which sees the names that the connection's code declared.
     *
     * @param expression the expression
     * @return the created {@link ScriptConsoleCondition} instance
     * @throws ScriptException       if the expression does not compile or the memory runs out
     * @throws IllegalStateException if the console is closed
     */
    public @NotNull ScriptConsoleCondition createCondition(@NotNull String expression) throws ScriptException {
        ScriptDebugValue scope = this.debugger.getGlobalObject();
        ScriptDebugValue condition = null;

        try {
            condition = this.takeValue(this.debugger.evaluate(scope, scope, "(() => (" + expression + "\n))"));

            ScriptDebugValue id = this.takeValue(this.debugger.callFunction(ADD_CONDITION_FUNCTION, null, condition));

            return this.getCondition(((Number) Objects.requireNonNull(id.findPrimitive())).intValue());
        } finally {
            if (condition != null) {
                this.debugger.release(condition);
            }

            this.debugger.release(scope);
        }
    }

    /**
     * Returns the value of a result, or throws the value that the code threw.
     */
    private @NotNull ScriptDebugValue takeValue(@NotNull ScriptDebugResult result) throws ScriptException {
        ScriptDebugValue value = result.getValue();

        if (result.isThrown()) {
            this.debugger.release(value);

            throw new ScriptException(value.getDescription().lines().findFirst().orElse(""));
        }

        return value;
    }

    /**
     * Returns a condition that a prelude added.
     *
     * @param conditionId the id that {@code sc4j.addCondition} gave the prelude
     * @return the condition
     */
    public @NotNull ScriptConsoleCondition getCondition(int conditionId) {
        return new ScriptConsoleCondition(this, conditionId);
    }

    /**
     * Tests a condition.
     *
     * @param conditionId the id of the condition
     * @return {@code true} if its value is true for the script language, {@code false} otherwise
     * @throws ScriptException       if the condition throws, runs out of memory or budget, returns a promise or was removed
     * @throws IllegalStateException if the console is closed
     */
    boolean testCondition(int conditionId) throws ScriptException {
        return Boolean.TRUE.equals(this.machine.call(TEST_CONDITION, conditionId));
    }

    /**
     * Removes a condition; does nothing if the console is closed.
     *
     * @param conditionId the id of the condition
     */
    void removeCondition(int conditionId) {
        if (this.closed) {
            return;
        }

        try {
            this.machine.call(REMOVE_CONDITION, conditionId);
        } catch (ScriptException exception) {
            this.report(exception);
        }
    }


    /**
     * Leaves the inspector and closes the script runtime. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        this.inspector.detach(this);
        this.machine.close();
        this.runtime.close();
    }
}
