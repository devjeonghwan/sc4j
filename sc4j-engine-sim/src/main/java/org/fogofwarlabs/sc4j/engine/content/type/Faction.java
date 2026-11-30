package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one faction, the side a player plays. Its {@link org.fogofwarlabs.sc4j.engine.content.faction.FactionDefinition} is game-invariant: a
 * faction has no per-game table. A player slot names its faction by the identity ({@code PlayerSlot.getFaction()}).
 */
public final class Faction extends ContentType {
    /**
     * Creates a {@link Faction} instance.
     *
     * @param id the content id
     */
    public Faction(@NotNull ContentId id) {
        super(id);
    }
}
