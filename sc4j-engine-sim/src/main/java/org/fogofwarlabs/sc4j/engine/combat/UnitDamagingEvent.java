package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.DamageKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks for the damage of a weapon hit of a damage kind, before the combat system applies its minimum damage and deals it: a listener changes the
 * damage ({@link #setDamage}), for example to halve one kind against large units, and a later listener may change it again. A listener may
 * change its own state and draw random values from the game's random generator.
 */
public final class UnitDamagingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitDamagingEvent> TYPE = EventType.pre("combat.unit-damaging", UnitDamagingEvent.class,
                                                                                   UnitDamagingEvent::new);

    private @Nullable DamageKind damageKind;
    private @Nullable Unit targetUnit;

    private int damage;

    /**
     * Creates a {@link UnitDamagingEvent} instance that is not filled.
     */
    private UnitDamagingEvent() {
        this.damageKind = null;
        this.targetUnit = null;

        this.damage = 0;
    }

    /**
     * @return the damage kind of the weapon
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull DamageKind getDamageKind() {
        DamageKind filled = this.damageKind;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the hit unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getTargetUnit() {
        Unit filled = this.targetUnit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the damage of the hit, in the combat system's fixed-point unit
     */
    public int getDamage() {
        return this.damage;
    }

    /**
     * Sets the damage of the hit.
     *
     * @param damage the damage, in the combat system's fixed-point unit
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setDamage(int damage) {
        this.checkDispatching();

        this.damage = damage;
    }


    /**
     * Fills the event.
     *
     * @param damageKind the damage kind of the weapon
     * @param targetUnit the hit unit
     * @param damage     the damage after the damage layers and armor, in the combat system's fixed-point unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull DamageKind damageKind, @NotNull Unit targetUnit, int damage) {
        this.checkFilling();

        this.damageKind = damageKind;
        this.targetUnit = targetUnit;

        this.damage = damage;
    }
}
