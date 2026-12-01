package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads one projectile slot of an engine game's projectile pool: the engine default {@link ProjectileView}. The flight is the slot's pool
 * generation; the heading is converted from the projectile system's directions to the world directions.
 */
public final class StandardProjectileView implements ProjectileView {
    private final @NotNull EntityPool<@NotNull Projectile> pool;
    private final @NotNull MotionState motion;
    private final @NotNull Projectile projectile;

    /**
     * Creates a {@link StandardProjectileView} instance.
     *
     * @param pool       the game's projectile pool
     * @param motion     the motion state of the projectiles
     * @param projectile the projectile of one slot of the pool
     */
    public StandardProjectileView(@NotNull EntityPool<@NotNull Projectile> pool, @NotNull MotionState motion, @NotNull Projectile projectile) {
        this.pool       = pool;
        this.motion     = motion;
        this.projectile = projectile;
    }

    /**
     * @return the projectile
     */
    @Override
    public @NotNull Projectile getProjectile() {
        return this.projectile;
    }

    /**
     * @return the flight of the projectile's pool slot, which changes when the slot carries a new projectile
     */
    @Override
    public int getFlight() {
        return this.pool.getGeneration(this.projectile.getIndex());
    }

    /**
     * @return the motion profile of the projectile, which names its picture, or {@code null} if it has none
     */
    @Override
    public @Nullable MotionProfile getMotionProfile() {
        return this.motion.getMotionProfile(this.projectile);
    }

    /**
     * @return the world x of the projectile's ground position
     */
    @Override
    public int getX() {
        return this.projectile.getPositionX();
    }

    /**
     * @return the world y of the projectile's ground position
     */
    @Override
    public int getY() {
        return this.projectile.getPositionY();
    }

    /**
     * @return the direction the projectile flies, {@code 0} up and clockwise in the world's directions
     */
    @Override
    public int getHeading() {
        return WorldProjection.toWorldDirection(this.motion.getHeading(this.projectile).getStep(), this.motion.getDirectionResolution().getStepCount());
    }
}
