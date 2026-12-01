package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the verdicts of an action's checks into refusals ({@link CommandRefusal#of}) and keeps the last one, so that an action checked every frame
 * with the same verdict allocates nothing; the game's systems return shared verdicts.
 */
final class RefusalCache {
    private @Nullable ActionVerdict lastVerdict;
    private @Nullable CommandRefusal lastRefusal;

    /**
     * Creates a {@link RefusalCache} instance without a verdict.
     */
    RefusalCache() {
        this.lastVerdict = null;
        this.lastRefusal = null;
    }


    /**
     * Returns the refusal of a verdict.
     *
     * @param verdict the verdict
     * @return the refusal, or {@code null} if the verdict allows the action
     */
    @Nullable CommandRefusal toRefusal(@NotNull ActionVerdict verdict) {
        if (verdict.isAllowed()) {
            return null;
        }

        CommandRefusal refusal = this.lastRefusal;

        if (verdict != this.lastVerdict || refusal == null) {
            refusal          = CommandRefusal.of(verdict);
            this.lastVerdict = verdict;
            this.lastRefusal = refusal;
        }

        return refusal;
    }
}
