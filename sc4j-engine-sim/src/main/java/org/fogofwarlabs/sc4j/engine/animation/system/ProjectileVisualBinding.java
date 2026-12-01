package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Binds the projectiles to the animation system, the engine default: a projectile shows the visual of the motion profile it flies with
 * ({@link MotionProperties#VISUAL}) and plays {@link AnimationKind#IDLE} for its whole flight. A game without projectile system has no
 * projectile with a visual.
 */
public final class ProjectileVisualBinding implements VisualBinding<Projectile> {
    private @Nullable TypeTable<MotionProfile> motionProfiles;
    private @Nullable ProjectileSystem projectiles;

    /**
     * Creates a {@link ProjectileVisualBinding} instance; it binds nothing until it is attached.
     */
    public ProjectileVisualBinding() {
        this.motionProfiles = null;
        this.projectiles    = null;
    }

    /**
     * @return the entity kind the binding animates, {@link Projectile#KIND}
     */
    @Override
    public @NotNull EntityKind<Projectile> getKind() {
        return Projectile.KIND;
    }


    /**
     * Resolves what the binding uses from the game. The animation system calls it once, when it is attached.
     * <p>
     * Takes the motion profile table and the projectile system if the game has one.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.motionProfiles = game.getContent().getTable(MotionProfile.KIND);
        this.projectiles    = game.findSystem(ProjectileSystem.KEY);
    }

    /**
     * Finds the visual type an entity shows, usually the one its type names.
     * <p>
     * Returns the visual of the projectile's motion profile.
     *
     * @param projectile the allocated projectile
     * @return the visual type, or {@code null} for a projectile without motion profile or without visual, or a game without projectile system
     * @throws IllegalStateException if the binding is not attached
     */
    @Override
    public @Nullable VisualType findVisualType(@NotNull Projectile projectile) {
        TypeTable<MotionProfile> attachedMotionProfiles = this.motionProfiles;
        ProjectileSystem attachedProjectiles = this.projectiles;

        if (attachedMotionProfiles == null) {
            throw Exceptions.newIllegalStateException("The projectile visual binding is not attached.");
        }

        MotionProfile motionProfile = attachedProjectiles != null ? attachedProjectiles.getMotionState().getMotionProfile(projectile) : null;

        return motionProfile != null ? attachedMotionProfiles.get(MotionProperties.VISUAL, motionProfile) : null;
    }

    /**
     * Selects the animation an entity plays from what it does. The system starts it when it differs from the running one, and plays
     * {@link AnimationKind#IDLE} instead of an animation its set does not have.
     * <p>
     * Selects {@link AnimationKind#IDLE}, the flight.
     *
     * @param projectile the allocated projectile with a visual
     * @return the kind
     */
    @Override
    public @NotNull AnimationKind selectAnimation(@NotNull Projectile projectile) {
        return AnimationKind.IDLE;
    }
}
