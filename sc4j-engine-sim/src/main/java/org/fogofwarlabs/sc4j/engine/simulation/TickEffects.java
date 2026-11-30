package org.fogofwarlabs.sc4j.engine.simulation;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Keeps the effects of the ticks that a simulation may still run again, so that a rollback neither plays an effect twice nor keeps one its
 * new run no longer has. Every effect carries a key: its tick, its source (for example a unit) and its kind (for example a sound name). The
 * producer submits each effect of a tick after the tick ran ({@link #submit}); the {@link Simulation} that owns the journal drives it:
 * <ul>
 *     <li>an effect submitted for the first time plays at once, even while its tick is not confirmed yet;</li>
 *     <li>a restore of the game to an earlier tick ({@link Simulation#restore}) marks the effects of the ticks that run again; an effect
 *     submitted again with the same key is a duplicate and is skipped;</li>
 *     <li>once a tick ran again, its marked effects that were not submitted again vanished: they are cancelled ({@link TickEffect#cancel})
 *     and forgotten;</li>
 *     <li>once a tick is confirmed ({@link Simulation#confirm}), no restore reaches it, and its effects are forgotten.</li>
 * </ul>
 * A driver that never rolls back (a local game, a turn-based network game) confirms each tick after it ran, so every effect simply plays.
 * Presentation that is rebuilt from the game state every tick needs no journal.
 * <p>
 * The journal is not thread-safe; the simulation and the producer use it on the game's thread.
 */
public final class TickEffects {
    /**
     * Holds one played effect with its key.
     */
    private static final class Entry {
        private final int tick;
        private final @NotNull Object source;
        private final @NotNull Object kind;
        private final @NotNull TickEffect effect;

        private boolean current;

        private Entry(int tick, @NotNull Object source, @NotNull Object kind, @NotNull TickEffect effect) {
            this.tick   = tick;
            this.source = source;
            this.kind   = kind;
            this.effect = effect;

            this.current = true;
        }

        private boolean hasKey(int tick, @NotNull Object source, @NotNull Object kind) {
            return this.tick == tick && Objects.equals(this.source, source) && Objects.equals(this.kind, kind);
        }
    }

    private final @NotNull List<@NotNull Entry> entries;

    private int confirmedTicks;
    private int playedCount;
    private int skippedCount;
    private int cancelledCount;

    /**
     * Creates a {@link TickEffects} instance without effects, before the first tick. The simulation creates its journal.
     */
    TickEffects() {
        this.entries = new ArrayList<>();

        this.confirmedTicks = 0;
        this.playedCount    = 0;
        this.skippedCount   = 0;
        this.cancelledCount = 0;
    }

    /**
     * @return the ticks confirmed so far: the effects of the ticks below this count are final
     */
    public int getConfirmedTicks() {
        return this.confirmedTicks;
    }

    /**
     * @return the effects kept for a rollback: played, of ticks not confirmed yet
     */
    public int getPendingCount() {
        return this.entries.size();
    }

    /**
     * @return the effects played so far
     */
    public int getPlayedCount() {
        return this.playedCount;
    }

    /**
     * @return the effects skipped so far as duplicates of a tick that ran again
     */
    public int getSkippedCount() {
        return this.skippedCount;
    }

    /**
     * @return the effects cancelled so far because a tick that ran again no longer had them
     */
    public int getCancelledCount() {
        return this.cancelledCount;
    }


    /**
     * Submits an effect of a tick: plays it unless the journal holds an effect of the same key, which a run of the tick before the
     * rollback played. Within one run of a tick, a second effect of the same key is skipped too.
     *
     * @param tick   the tick of the effect
     * @param source the source of the effect, compared by {@link Object#equals}
     * @param kind   the kind of the effect, compared by {@link Object#equals}
     * @param effect the effect
     * @return {@code true} if the effect played, {@code false} if it was skipped
     */
    public boolean submit(int tick, @NotNull Object source, @NotNull Object kind, @NotNull TickEffect effect) {
        if (tick >= this.confirmedTicks) {
            for (Entry entry : this.entries) {
                if (entry.hasKey(tick, source, kind)) {
                    entry.current = true;
                    this.skippedCount++;

                    return false;
                }
            }

            this.entries.add(new Entry(tick, source, kind, effect));
        }

        this.playedCount++;
        effect.play();

        return true;
    }

    /**
     * Marks the effects of the ticks from a tick on, which run again after a rollback: an effect that their new run submits again is a
     * duplicate, one that it does not submit is cancelled at the end of its tick.
     *
     * @param tick the first tick that runs again
     */
    void rollback(int tick) {
        for (Entry entry : this.entries) {
            if (entry.tick >= tick) {
                entry.current = false;
            }
        }
    }

    /**
     * Ends a run of a tick: cancels and forgets the effects of the tick that a rollback marked and its new run did not submit again.
     *
     * @param tick the tick that ran
     */
    void endTick(int tick) {
        for (int index = this.entries.size() - 1; index >= 0; index--) {
            Entry entry = this.entries.get(index);

            if (entry.tick == tick && !entry.current) {
                this.entries.remove(index);
                this.cancelledCount++;
                entry.effect.cancel();
            }
        }
    }

    /**
     * Confirms the ticks below a count: no rollback reaches them any more, so their effects are final and forgotten.
     *
     * @param ticks the ticks confirmed so far
     */
    void confirm(int ticks) {
        if (ticks <= this.confirmedTicks) {
            return;
        }

        this.confirmedTicks = ticks;
        this.entries.removeIf(entry -> entry.tick < ticks);
    }
}
