package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Chooses the order each unit of a group takes for a requested order ({@link PlayerActions#issueGroupOrder}): for example the order a unit
 * takes for a click on a target (move to a point, attack an enemy, gather from a container), or the unit's own attack order for a general attack.
 * A unit without an order for the request is left out.
 * <p>
 * Determinism contract: a resolution reads the game state only, changes nothing, draws no random value and allocates nothing.
 */
@FunctionalInterface
public interface OrderResolver {
    /**
     * The resolution that gives every unit the requested order.
     */
    @NotNull OrderResolver REQUESTED = (unit, orderType, target) -> orderType;

    /**
     * Chooses the order a unit takes for a requested order.
     *
     * @param unit      the unit
     * @param orderType the requested order type
     * @param target    what the requested order is aimed at
     * @return the order type the unit takes, or {@code null} if the unit takes no order for the request
     */
    @Nullable OrderType resolve(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target);
}
