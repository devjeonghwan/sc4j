// The prelude of ControlScript. It defines the object control, which control.d.ts declares. A host function that returns a promise adds an
// operation, which the client runs at the start of a frame; the client settles the promise when the operation is done.
(function () {
    'use strict';

    const host = {
        getGameState, getGameTick, getGameStateHash, holdGame, resumeGame, advanceGame, quitClient,
        movePointer, pressButton, releaseButton, scrollWheel, pressKey, releaseKey, typeText, holdKey, holdButton,
        takePicture
    };
    const {on, addCondition} = sc4j;

    const DEFAULT_PRESS_TICKS = 2;
    const MAXIMUM_TICKS = 0x7FFFFFFF;

    const readTicks = ticks => {
        if (!Number.isInteger(ticks) || ticks < 1 || ticks > MAXIMUM_TICKS) {
            throw new RangeError("'ticks' must be a whole number, 1 or more.");
        }

        return ticks;
    };

    const readTimeLimit = timeLimit => {
        if (timeLimit === undefined) {
            return null;
        }

        if (!Number.isFinite(timeLimit) || timeLimit <= 0) {
            throw new RangeError("'timeLimit' must be a number of milliseconds above 0.");
        }

        return timeLimit;
    };

    const control = {
        getState: () => host.getGameState(),
        getTick: () => host.getGameTick(),
        getStateHash: () => host.getGameStateHash(),

        hold: () => host.holdGame(),
        resume: () => host.resumeGame(),
        advance: async (ticks, options) => {
            const {until, timeLimit} = typeof options === 'function' ? {until: options} : options ?? {};
            const tickCount = readTicks(ticks);
            const timeLimitMilliseconds = readTimeLimit(timeLimit);

            // The condition is added after the arguments are checked. The advance removes it when it ends.
            return await host.advanceGame(tickCount, until === undefined ? null : addCondition(until), timeLimitMilliseconds);
        },
        quit: () => host.quitClient(),

        movePointer: (x, y) => host.movePointer(x, y),
        pressButton: async (x, y, {button = 'left', modifiers = []} = {}) => host.pressButton(x, y, button, modifiers),
        releaseButton: async (x, y, {button = 'left', modifiers = []} = {}) => host.releaseButton(x, y, button, modifiers),
        scroll: (x, y, deltaX, deltaY) => host.scrollWheel(x, y, deltaX, deltaY),
        pressKey: async (key, {modifiers = []} = {}) => host.pressKey(key, modifiers),
        releaseKey: async (key, {modifiers = []} = {}) => host.releaseKey(key, modifiers),
        typeText: text => host.typeText(text),
        press: async (key, {modifiers = [], ticks = DEFAULT_PRESS_TICKS} = {}) => host.holdKey(key, modifiers, readTicks(ticks)),
        click: async (x, y, {button = 'left', modifiers = [], ticks = DEFAULT_PRESS_TICKS} = {}) =>
            host.holdButton(x, y, button, modifiers, readTicks(ticks)),

        screenshot: name => host.takePicture(name),
        on: on
    };

    Object.defineProperty(globalThis, 'control', {value: Object.freeze(control)});
})();
