package org.fogofwarlabs.sc4j.engine.state;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a part of the simulation state that also names the parts of its own hash in a state hash breakdown ({@link StateHashBreakdown}).
 * <p>
 * The game asks a shared system for its parts only while it builds a detailed breakdown
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeDetailedSharedStateHashBreakdown()}), after the system's own part; the state hash
 * does not take them. Each part is hashed alone as the shared pass holds it ({@link StateHashParts#add}), so the parts that differ between two
 * machines name the values that differ. The determinism contract of {@link StateHashContributor} applies to every part.
 */
public interface StateHashPartContributor extends StateHashContributor {
    /**
     * Adds the named parts of this part's hash to a breakdown under construction.
     *
     * @param parts the parts of the breakdown
     */
    void contributeStateHashParts(@NotNull StateHashParts parts);
}
