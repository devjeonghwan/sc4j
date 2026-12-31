// The prelude of ControlScript: the object control, declared in control.d.ts. The functions of the host are taken here; each returns a promise
// that the client settles after the frame that shows the result.
(function () {
    'use strict';

    const {advanceGame, pressKey, clickButton, takePicture} = globalThis;
    const {on, addCondition} = sc4j;

    const DEFAULT_PRESS_TICKS = 2;
    const MOST_TICKS = 0x7FFFFFFF;

    const readTicks = ticks => {
        if (!Number.isInteger(ticks) || ticks < 1 || ticks > MOST_TICKS) {
            throw new RangeError("'ticks' must be a whole number, 1 or more");
        }

        return ticks;
    };
    const readTimeLimit = timeLimit => {
        if (timeLimit === undefined) {
            return null;
        }

        if (typeof timeLimit !== 'number' || !(timeLimit > 0)) {
            throw new RangeError("'timeLimit' must be a number of milliseconds above 0");
        }

        return timeLimit;
    };

    const control = {
        advance: async (ticks, options) => {
            const {until, timeLimit} = typeof options === 'function' ? {until: options} : options ?? {};
            const count = readTicks(ticks);
            const longest = readTimeLimit(timeLimit);

            // The advance removes the condition, so it is added once nothing refuses the call any more.
            return await advanceGame(count, until === undefined ? null : addCondition(until), longest);
        },
        press: async (key, {modifiers = [], ticks = DEFAULT_PRESS_TICKS} = {}) => {
            await pressKey(key, modifiers, ticks);
        },
        click: async (x, y, {button = 'left', modifiers = [], ticks = DEFAULT_PRESS_TICKS} = {}) => {
            await clickButton(x, y, button, modifiers, ticks);
        },
        screenshot: async name => {
            await takePicture(name);
        },
        on: on
    };

    Object.defineProperty(globalThis, 'control', {value: Object.freeze(control)});
})();
