package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a projectile ended, at its last position, after its hit was dealt and before it leaves the projectile pool: who is credited with
 * it, its target and whether it hit.
 */
public final class ProjectileEndedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ProjectileEndedEvent> TYPE = EventType.post("projectile.ended", ProjectileEndedEvent.class,
                                                                                       ProjectileEndedEvent::new);

    private @Nullable Projectile projectile;
    private final @NotNull DamageCredit credit;
    private @Nullable Unit targetUnit;

    private boolean hit;

    /**
     * Creates a {@link ProjectileEndedEvent} instance that is not filled.
     */
    private ProjectileEndedEvent() {
        this.projectile = null;
        this.credit     = new DamageCredit();
        this.targetUnit = null;

        this.hit = false;
    }

    /**
     * @return the projectile
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Projectile getProjectile() {
        Projectile filled = this.projectile;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return who is credited with the projectile: the source unit while it lives, the source's owner at the launch and the weapon
     */
    public @NotNull DamageCredit getCredit() {
        return this.credit;
    }

    /**
     * @return the target unit while it is a target, or {@code null} for a projectile launched at a point or whose target is gone
     */
    public @Nullable Unit getTargetUnit() {
        return this.targetUnit;
    }

    /**
     * @return {@code true} if the projectile arrived and hit, {@code false} if it vanished or was removed without hitting
     */
    public boolean isHit() {
        return this.hit;
    }


    /**
     * Fills the event.
     *
     * @param projectile the projectile
     * @param credit     who is credited with the projectile
     * @param targetUnit the target unit, or {@code null} for none
     * @param hit        whether the projectile arrived and hit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Projectile projectile, @NotNull DamageCredit credit, @Nullable Unit targetUnit, boolean hit) {
        this.checkFilling();

        this.projectile = projectile;
        this.credit.set(credit);
        this.targetUnit = targetUnit;

        this.hit = hit;
    }
}
