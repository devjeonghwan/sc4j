package org.fogofwarlabs.sc4j.engine.trigger;

/**
 * Holds the timers of a trigger system: a number of countdowns in ticks, which the timer conditions read and the timer actions set. A timer at
 * {@code 0} has run out or was never set; the trigger system counts every timer down by the ticks between its runs. The engine default storage is
 * {@link StandardTriggerTimers}; a game may supply its own, for example timers that live in its own memory, which its memory writes change and
 * whose state hash and snapshot its own state covers.
 * <p>
 * Determinism contract: the timers change only through {@link #set}, {@link #countDown} and the game state they live in, allocate nothing and are
 * part of the state hash and the snapshot of whoever stores them.
 */
public interface TriggerTimers {
    /**
     * @return the number of timers
     */
    int getCount();

    /**
     * Returns the ticks a timer still counts down.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @return the remaining ticks, {@code 0} for a timer that ran out or was never set
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    int get(int timer);

    /**
     * Sets a timer.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @param ticks the ticks the timer counts down from; a negative value counts as {@code 0}
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    void set(int timer, int ticks);


    /**
     * Counts every timer down by a number of ticks, to {@code 0} at the least.
     *
     * @param ticks the ticks that passed
     */
    void countDown(int ticks);
}
