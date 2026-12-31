/**
 * What an advance did.
 */
interface AdvanceResult {
    /** The ticks that ran. */
    ticksRun: number;
    /** The ticks that the game ran since its start. */
    tick: number;
    /**
     * Why the advance stopped: the ticks ran, the condition was true, the game ended, the time limit passed, the game did not run a tick it was
     * asked for (for example while a menu pauses it), or the advance was canceled.
     */
    stoppedBy: "ticks" | "until" | "ended" | "timeLimit" | "blocked" | "canceled";
}

/**
 * How a game ended.
 */
interface GameEnd {
    /** "outcome", "finished", "error", "left" or a reason of the mod. */
    reason: string;
    message: string;
    tick: number;
    details: Record<string, string | number | boolean>;
}

type ControlModifier = "shift" | "control" | "alt";

/**
 * Drives the client. A function that returns a promise resolves it after the frame that shows the result.
 */
declare const control: {
    /**
     * Runs ticks of the held game. While a game loads, the advance waits for it. The condition is tested after each tick; an error of it
     * rejects the promise.
     *
     * @param ticks   the most ticks, 1 or more
     * @param options the condition that stops the advance, or it with a time limit in milliseconds
     */
    advance(ticks: number, options?: (() => unknown) | { until?: () => unknown; timeLimit?: number }): Promise<AdvanceResult>;

    /**
     * Holds a key down for 2 ticks, or for `ticks`, and lets it go. With a held game the call runs these ticks itself, and it is an error while
     * an advance, a press or a click runs. While no game is held, client frames count instead of ticks. The key types its character unless
     * control or alt is held.
     *
     * @param key the name of the key: "Q", "1", "ENTER", "F5", "KP_1"
     */
    press(key: string, options?: { modifiers?: ControlModifier[]; ticks?: number }): Promise<void>;

    /**
     * Moves the pointer and holds a button down for 2 ticks, or for `ticks`, and lets it go. With a held game the call runs these ticks itself,
     * and it is an error while an advance, a press or a click runs. While no game is held, client frames count instead of ticks.
     *
     * @param x the column in pixels of the picture, from the left
     * @param y the row in pixels of the picture, from the top
     */
    click(x: number, y: number, options?: { button?: "left" | "right" | "middle"; modifiers?: ControlModifier[]; ticks?: number }): Promise<void>;

    /**
     * Sends the next drawn frame to the connections as the event Page.screenshotTaken.
     */
    screenshot(name: string): Promise<void>;

    /**
     * Calls a function after every tick, before the condition of an advance is tested.
     *
     * @returns a function that ends the listening
     */
    on(event: "tick", listener: (tick: number) => unknown): () => void;
    /**
     * Calls a function once for each game that ends.
     */
    on(event: "ended", listener: (end: GameEnd) => unknown): () => void;
    /**
     * Calls a function for each event of the name that the mod sends.
     */
    on(event: string, listener: (...values: any[]) => unknown): () => void;
};
