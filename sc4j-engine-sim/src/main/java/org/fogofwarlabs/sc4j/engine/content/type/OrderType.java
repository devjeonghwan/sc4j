package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one order type: a kind of unit behavior. Its values are in the per-game order type table.
 */
public final class OrderType extends ContentType {
    /**
     * Creates an {@link OrderType} instance.
     *
     * @param id the content id
     */
    public OrderType(@NotNull ContentId id) {
        super(id);
    }
}
