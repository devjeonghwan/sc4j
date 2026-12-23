package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces a use of an ability ({@link AbilitySystem#cast}): the caster paid the energy, the cooldown started and the ability took effect.
 */
public final class AbilityCastEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<AbilityCastEvent> TYPE = EventType.post("abilities.ability-cast", AbilityCastEvent.class,
                                                                                   AbilityCastEvent::new);

    private @Nullable Unit caster;
    private @Nullable OrderType ability;
    private final @NotNull MutableOrderTarget target;

    /**
     * Creates an {@link AbilityCastEvent} instance that is not filled.
     */
    private AbilityCastEvent() {
        this.caster  = null;
        this.ability = null;
        this.target  = new MutableOrderTarget();
    }

    /**
     * @return the unit that used the ability
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getCaster() {
        Unit filled = this.caster;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the ability order type
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull OrderType getAbility() {
        OrderType filled = this.ability;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return what the ability was aimed at: {@link OrderTarget#NONE} for an ability aimed at the caster itself
     */
    public @NotNull OrderTarget getTarget() {
        return this.target;
    }


    /**
     * Fills the event.
     *
     * @param caster  the unit that used the ability
     * @param ability the ability order type
     * @param target  what the ability was aimed at; the event keeps a copy
     * @throws IllegalStateException if the event is not prepared or already published
     */
    public void set(@NotNull Unit caster, @NotNull OrderType ability, @NotNull OrderTarget target) {
        this.checkFilling();

        this.caster  = caster;
        this.ability = ability;

        this.target.set(target);
    }
}
