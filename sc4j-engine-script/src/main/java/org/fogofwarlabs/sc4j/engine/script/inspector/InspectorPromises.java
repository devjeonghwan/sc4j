package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Holds the requests of a {@link ScriptInspector} that wait for a promise ({@code awaitPromise}). A wait watches its promise through a state
 * object in the machine, which holds whether the promise settled and with what. The inspector looks at the waits between the calls of the
 * machine, and only after a call, since a promise settles in a call. A wait has no time limit; it ends with an error when the promise is lost,
 * which can settle no more because nothing refers to it, when the host tells that a limit stopped the code behind an await
 * ({@link #markStopped}), and with the target, the machine's state or its connection. An error of code that no wait is known to need goes to the
 * connections instead ({@link ScriptInspector#sendException}).
 */
final class InspectorPromises {
    /**
     * The function that watches the promise it is called on and returns the state object.
     */
    static final @NotNull String WATCH_FUNCTION = """
                                                  function () {
                                                      const state = {settled: false, failed: false, value: undefined, promise: new WeakRef(this)};
                                                      const settle = (failed, value) => {
                                                          state.settled = true;
                                                          state.failed = failed;
                                                          state.value = value;
                                                      };
                                                      this.then(value => settle(false, value), error => settle(true, error));
                                                      return state;
                                                  }
                                                  """;
    /**
     * The function that returns the value of the settled state object it is called on, or throws it when the promise was rejected.
     */
    static final @NotNull String UNWRAP_FUNCTION = """
                                                   function () {
                                                       if (this.failed) {
                                                           throw this.value;
                                                       }
                                                       return this.value;
                                                   }
                                                   """;

    /**
     * The function that tells whether the promise of the state object it is called on settled: {@code true} or {@code false}, or {@code null}
     * for a lost promise.
     */
    private static final @NotNull String IS_SETTLED_FUNCTION = """
                                                               function () {
                                                                   if (this.settled) {
                                                                       return true;
                                                                   }
                                                                   return this.promise.deref() === undefined ? null : false;
                                                               }
                                                               """;

    private static final @NotNull String LOST_MESSAGE = "The promise was lost: nothing can settle it";
    private static final @NotNull String RESET_MESSAGE = "The script machine was reset";

    /**
     * A request that waits for a promise.
     */
    private static final class Wait {
        private final @NotNull ScriptInspectorRequest request;
        private final @NotNull InspectorObjects.Origin origin;
        private final @NotNull ScriptDebugValue state;

        /**
         * The error that ends the wait unless its promise settled, or {@code null} for none.
         */
        private @Nullable String stopMessage;

        private Wait(@NotNull ScriptInspectorRequest request, @NotNull InspectorObjects.Origin origin, @NotNull ScriptDebugValue state) {
            this.request = request;
            this.origin  = origin;
            this.state   = state;

            this.stopMessage = null;
        }
    }


    /**
     * Reads whether the promise of a wait settled: {@code true} or {@code false}, or {@code null} for a lost promise.
     */
    private static @Nullable Object readSettled(@NotNull ScriptDebugger debugger, @NotNull Wait wait) throws ScriptException {
        ScriptInspectorContext context = wait.origin.getContext().getContext();
        ScriptDebugResult result = context.run(debugger, true, scope -> debugger.callFunction(IS_SETTLED_FUNCTION, wait.state));

        return Objects.requireNonNull(result).getValue().findPrimitive();
    }


    private final @NotNull ScriptInspector inspector;
    private final @NotNull List<@NotNull Wait> waits;

    /**
     * The usage of the machine's last call when the waits were looked at, which marks that call.
     */
    private @Nullable ScriptCallUsage seenUsage;

    /**
     * Creates an {@link InspectorPromises} instance without waits.
     *
     * @param inspector the inspector of the requests
     */
    InspectorPromises(@NotNull ScriptInspector inspector) {
        this.inspector = inspector;
        this.waits     = new ArrayList<>();

        this.seenUsage = null;
    }

    private synchronized @NotNull List<@NotNull Wait> copyWaits() {
        return List.copyOf(this.waits);
    }


    /**
     * Adds a request that waits for a promise.
     *
     * @param request the request
     * @param origin  the group and execution context of the result
     * @param state   the state object of {@link #WATCH_FUNCTION}
     */
    synchronized void add(@NotNull ScriptInspectorRequest request, @NotNull InspectorObjects.Origin origin, @NotNull ScriptDebugValue state) {
        this.waits.add(new Wait(request, origin, state));
    }

    private synchronized boolean remove(@NotNull Wait wait) {
        return this.waits.remove(wait);
    }

    /**
     * Ends the open waits with an error at the next {@link #answerSettled}, except those whose promises settled.
     *
     * @param message the message of the error
     */
    void markStopped(@NotNull String message) {
        for (Wait wait : this.copyWaits()) {
            wait.stopMessage = message;
        }
    }

    /**
     * Answers the requests whose promises settled, on the host's thread between the calls of the machine; does nothing if the machine ran no
     * call since the last time.
     *
     * @param target the attached target
     */
    void answerSettled(@NotNull InspectedTarget target) {
        ScriptDebugger debugger = target.getDebugger();
        ScriptMachine machine = debugger.getMachine();
        List<Wait> open = this.copyWaits();

        if (open.isEmpty() || machine.getLastCallUsage() == this.seenUsage) {
            return;
        }

        for (Wait wait : open) {
            try {
                Object settled = readSettled(debugger, wait);
                String stopMessage = wait.stopMessage;

                if (Boolean.TRUE.equals(settled)) {
                    if (this.remove(wait)) {
                        wait.request.getSession().answerSettled(wait.request, target, wait.origin, wait.state);
                    }
                } else if (stopMessage != null) {
                    this.end(debugger, wait, stopMessage);
                } else if (settled == null) {
                    this.end(debugger, wait, LOST_MESSAGE);
                }
            } catch (ScriptBudgetException exception) {
                // The read itself is short: the call also ran a job that an earlier call left behind. The next call looks at the waits again.
                this.inspector.sendException(target.getTarget(), String.valueOf(exception.getMessage()), exception.findScriptStack());

                return;
            } catch (IllegalArgumentException exception) {
                this.fail(wait, RESET_MESSAGE);
            } catch (ScriptException | IllegalStateException exception) {
                this.end(debugger, wait, String.valueOf(exception.getMessage()));
            }
        }

        this.seenUsage = machine.getLastCallUsage();
    }

    /**
     * Ends a wait with an error and releases its state object, which a closed machine does not hold any more.
     */
    private void end(@NotNull ScriptDebugger debugger, @NotNull Wait wait, @NotNull String message) {
        this.fail(wait, message);

        try {
            debugger.release(wait.state);
        } catch (IllegalStateException exception) {
            // The machine is closed.
        }
    }

    private void fail(@NotNull Wait wait, @NotNull String message) {
        if (this.remove(wait)) {
            wait.request.fail(message);
        }
    }

    /**
     * Ends every wait with an error.
     *
     * @param message the message of the error
     */
    void failAll(@NotNull String message) {
        for (Wait wait : this.copyWaits()) {
            this.fail(wait, message);
        }
    }

    /**
     * Drops the waits of a closed session without an answer, on the host's thread between the calls of the machine or within a pause.
     *
     * @param target  the attached target
     * @param session the session
     */
    void drop(@NotNull InspectedTarget target, @NotNull InspectorSession session) {
        for (Wait wait : this.copyWaits()) {
            if (wait.request.getSession() == session && this.remove(wait)) {
                target.getDebugger().release(wait.state);
            }
        }
    }
}
