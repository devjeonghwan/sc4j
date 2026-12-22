package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a projectile ended, at its last position, after its hit was dealt and before it leaves the projectile pool.
 */
public final class ProjectileEndedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ProjectileEndedEvent> TYPE = EventType.post("projectile.ended", ProjectileEndedEvent.class,
                                                                                       ProjectileEndedEvent::new);

    private @Nullable Projectile projectile;
    private @Nullable WeaponType weapon;
    private boolean hit;

    /**
     * Creates a {@link ProjectileEndedEvent} instance that is not filled.
     */
    private ProjectileEndedEvent() {
        this.projectile = null;
        this.weapon     = null;
        this.hit        = false;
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
     * @return the weapon that launched the projectile, or {@code null} if the content has none of the stored index
     */
    public @Nullable WeaponType getWeapon() {
        return this.weapon;
    }

    /**
     * @return {@code true} if the projectile arrived and hit, {@code false} if it vanished without hitting
     */
    public boolean isHit() {
        return this.hit;
    }


    /**
     * Fills the event.
     *
     * @param projectile the projectile
     * @param weapon     the weapon that launched it, or {@code null} if the content has none of the stored index
     * @param hit        whether the projectile arrived and hit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Projectile projectile, @Nullable WeaponType weapon, boolean hit) {
        this.checkFilling();

        this.projectile = projectile;
        this.weapon     = weapon;
        this.hit        = hit;
    }
}
