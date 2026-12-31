// The engine's own prelude of ScriptConsole: the object console, the object sc4j for the other preludes and the functions that Java calls by
// their global names. A name with a dot is no identifier, so no name of other code meets it. The host functions are removed here; the
// functions of the APIs stay until all preludes ran (sc4j.removeFunctions).
(function () {
    'use strict';

    const LONGEST_TEXT = 10000;

    const takeFunction = name => {
        const taken = globalThis[name];

        delete globalThis[name];

        return taken;
    };
    const hideGlobal = (name, value) => Object.defineProperty(globalThis, name, {value: value});

    const writeLine = takeFunction('sc4j.writeLine');
    const reportError = takeFunction('sc4j.reportError');
    const reportListened = takeFunction('sc4j.reportListened');

    // The text of a value: a string as it is, an error with its stack, anything else as JSON, or as String gives it when JSON cannot hold it.
    const describe = value => {
        if (typeof value === 'string') {
            return value;
        }

        try {
            if (value instanceof Error) {
                return value.stack ? `${value}\n${value.stack}` : String(value);
            }

            const text = JSON.stringify(value);

            return text === undefined ? String(value) : text;
        } catch (error) {
            try {
                return String(value);
            } catch (failure) {
                return Object.prototype.toString.call(value);
            }
        }
    };
    const write = (level, values) => writeLine(level, values.map(describe).join(' ').slice(0, LONGEST_TEXT));

    const console = {
        log: (...values) => write('info', values),
        info: (...values) => write('info', values),
        debug: (...values) => write('debug', values),
        warn: (...values) => write('warning', values),
        error: (...values) => write('error', values),
        assert: (condition, ...values) => {
            if (!condition) {
                write('error', ['Assertion failed', ...values]);
            }
        },
        trace: (...values) => write('debug', [...values, `\n${new Error().stack}`])
    };

    Object.defineProperty(globalThis, 'console', {value: console, writable: true, configurable: true});

    const report = error => {
        if (error instanceof Error) {
            reportError(String(error), typeof error.stack === 'string' ? error.stack : null);
        } else {
            reportError(describe(error), null);
        }
    };

    // The listeners by event, each in an object of its own, so that a function may listen twice.
    const listeners = new Map();
    // Whether the listeners of an event run, which stays true when a limit stops one of them.
    let delivering = false;

    const on = (event, listener) => {
        if (typeof listener !== 'function') {
            throw new TypeError('The listener is no function');
        }

        const name = String(event);
        const entry = {listener: listener};

        if (!listeners.has(name)) {
            listeners.set(name, new Set());
        }

        listeners.get(name).add(entry);
        reportListened(name);

        return () => {
            listeners.get(name)?.delete(entry);
        };
    };

    const conditions = new Map();
    let nextConditionId = 1;

    const addCondition = condition => {
        if (typeof condition !== 'function') {
            throw new TypeError('The condition is no function');
        }

        const id = nextConditionId++;

        conditions.set(id, condition);

        return id;
    };

    hideGlobal('sc4j', Object.freeze({on: on, addCondition: addCondition}));

    // Calls the listeners of an event and returns the number that is left.
    hideGlobal('sc4j.sendEvent', (event, ...values) => {
        delivering = true;

        for (const entry of [...listeners.get(event) ?? []]) {
            try {
                const result = entry.listener(...values);

                if (result instanceof Promise) {
                    result.then(undefined, report);
                }
            } catch (error) {
                report(error);
            }
        }

        delivering = false;

        return listeners.get(event)?.size ?? 0;
    });
    // Removes the listeners of an event and returns whether a limit stopped one of them, not the code behind an await.
    hideGlobal('sc4j.removeListeners', event => {
        const stopped = delivering;

        delivering = false;
        listeners.delete(event);

        return stopped;
    });

    hideGlobal('sc4j.testCondition', id => {
        const condition = conditions.get(id);

        if (condition === undefined) {
            throw new Error(`No condition has the id ${id}`);
        }

        const result = condition();

        if (result instanceof Promise) {
            throw new TypeError('A condition returns a value, not a promise');
        }

        return Boolean(result);
    });
    hideGlobal('sc4j.removeCondition', id => {
        conditions.delete(id);
    });

    // The promises of the running operations by the id that Java gave them.
    const operations = new Map();

    hideGlobal('sc4j.settle', (id, failed, value) => {
        const operation = operations.get(id);

        operations.delete(id);

        if (failed) {
            operation?.reject(new Error(value));
        } else {
            operation?.resolve(value);
        }
    });

    // The functions of the APIs as they were defined, by name.
    const functions = new Map();

    hideGlobal('sc4j.addFunction', (name, promised) => {
        if (promised) {
            const start = globalThis[name];

            globalThis[name] = (...values) => new Promise((resolve, reject) => {
                operations.set(start(...values), {resolve: resolve, reject: reject});
            });
        }

        functions.set(name, globalThis[name]);
    });
    hideGlobal('sc4j.removeFunctions', () => {
        for (const [name, defined] of functions) {
            if (globalThis[name] === defined) {
                delete globalThis[name];
            }
        }

        functions.clear();
    });
})();
