package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one unit type: a kind of unit or building. Its values are in the per-game unit type table.
 */
public final class UnitType extends ContentType {
    /**
     * Creates a {@link UnitType} instance.
     *
     * @param id the content id
     */
    public UnitType(@NotNull ContentId id) {
        super(id);
    }
}
