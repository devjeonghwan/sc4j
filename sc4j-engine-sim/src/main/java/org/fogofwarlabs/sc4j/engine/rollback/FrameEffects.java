package org.fogofwarlabs.sc4j.engine.rollback;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Keeps the effects of the game loops that a session may still run again, so that a rollback neither plays an effect twice nor keeps one
 * its new run no longer has. Every effect carries a key: its game loop, its source (for example a unit) and its kind (for example a sound
 * name). The producer submits each effect of a loop after the loop ran ({@link #submit}); the session drives the journal:
 * <ul>
 *     <li>an effect submitted for the first time plays at once, even while its loop is not confirmed yet;</li>
 *     <li>a rollback ({@link #rollback}) marks the effects of the loops it runs again; an effect submitted again with the same key is a
 *     duplicate and is skipped;</li>
 *     <li>once a loop ran again ({@link #endFrame}), its marked effects that were not submitted again vanished: they are cancelled
 *     ({@link FrameEffect#cancel}) and forgotten;</li>
 *     <li>once a loop is confirmed ({@link #confirm}), no rollback reaches it, and its effects are forgotten.</li>
 * </ul>
 * A session that never rolls back (a local game, a turn-based network game) confirms each loop after it ran, so every effect simply plays.
 * Presentation that is rebuilt from the game state every frame needs no journal.
 * <p>
 * The journal is not thread-safe; the session and the producer use it on the game's thread.
 */
public final class FrameEffects {
    /**
     * Holds one played effect with its key.
     */
    private static final class Entry {
        private final int loop;
        private final @NotNull Object source;
        private final @NotNull Object kind;
        private final @NotNull FrameEffect effect;

        private boolean current;

        private Entry(int loop, @NotNull Object source, @NotNull Object kind, @NotNull FrameEffect effect) {
            this.loop   = loop;
            this.source = source;
            this.kind   = kind;
            this.effect = effect;

            this.current = true;
        }

        private boolean hasKey(int loop, @NotNull Object source, @NotNull Object kind) {
            return this.loop == loop && Objects.equals(this.source, source) && Objects.equals(this.kind, kind);
        }
    }

    private final @NotNull List<@NotNull Entry> entries;

    private int confirmedLoops;
    private int playedCount;
    private int skippedCount;
    private int cancelledCount;

    /**
     * Creates a {@link FrameEffects} instance without effects, before the first game loop.
     */
    public FrameEffects() {
        this.entries = new ArrayList<>();

        this.confirmedLoops = 0;
        this.playedCount    = 0;
        this.skippedCount   = 0;
        this.cancelledCount = 0;
    }

    /**
     * @return the game loops confirmed so far: the effects of the loops below this count are final
     */
    public int getConfirmedLoops() {
        return this.confirmedLoops;
    }

    /**
     * @return the effects kept for a rollback: played, of loops not confirmed yet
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
     * @return the effects skipped so far as duplicates of a loop that ran again
     */
    public int getSkippedCount() {
        return this.skippedCount;
    }

    /**
     * @return the effects cancelled so far because a loop that ran again no longer had them
     */
    public int getCancelledCount() {
        return this.cancelledCount;
    }


    /**
     * Submits an effect of a game loop: plays it unless the journal holds an effect of the same key, which a run of the loop before the
     * rollback played. Within one run of a loop, a second effect of the same key is skipped too.
     *
     * @param loop   the game loop of the effect
     * @param source the source of the effect, compared by {@link Object#equals}
     * @param kind   the kind of the effect, compared by {@link Object#equals}
     * @param effect the effect
     * @return {@code true} if the effect played, {@code false} if it was skipped
     */
    public boolean submit(int loop, @NotNull Object source, @NotNull Object kind, @NotNull FrameEffect effect) {
        if (loop >= this.confirmedLoops) {
            for (Entry entry : this.entries) {
                if (entry.hasKey(loop, source, kind)) {
                    entry.current = true;
                    this.skippedCount++;

                    return false;
                }
            }

            this.entries.add(new Entry(loop, source, kind, effect));
        }

        this.playedCount++;
        effect.play();

        return true;
    }

    /**
     * Marks the effects of the game loops from a loop on, which run again after a rollback: an effect that their new run submits again is a
     * duplicate, one that it does not submit is cancelled at the end of its loop.
     *
     * @param loop the first game loop that runs again
     */
    public void rollback(int loop) {
        for (Entry entry : this.entries) {
            if (entry.loop >= loop) {
                entry.current = false;
            }
        }
    }

    /**
     * Ends a run of a game loop: cancels and forgets the effects of the loop that a rollback marked and its new run did not submit again.
     *
     * @param loop the game loop that ran
     */
    public void endFrame(int loop) {
        for (int index = this.entries.size() - 1; index >= 0; index--) {
            Entry entry = this.entries.get(index);

            if (entry.loop == loop && !entry.current) {
                this.entries.remove(index);
                this.cancelledCount++;
                entry.effect.cancel();
            }
        }
    }

    /**
     * Confirms the game loops below a count: no rollback reaches them any more, so their effects are final and forgotten.
     *
     * @param loops the game loops confirmed so far
     */
    public void confirm(int loops) {
        if (loops <= this.confirmedLoops) {
            return;
        }

        this.confirmedLoops = loops;
        this.entries.removeIf(entry -> entry.loop < loops);
    }
}
