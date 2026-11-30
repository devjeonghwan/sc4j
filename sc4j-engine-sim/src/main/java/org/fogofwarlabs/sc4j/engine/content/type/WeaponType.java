package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one weapon type. Its values are in the per-game weapon type table.
 */
public final class WeaponType extends ContentType {
    /**
     * Creates a {@link WeaponType} instance.
     *
     * @param id the content id
     */
    public WeaponType(@NotNull ContentId id) {
        super(id);
    }
}
