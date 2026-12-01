package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.PositionedEntity;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MotionModel;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves animated entities forward, the engine default {@link MovementEffects}: a unit by the motion state of the movement system, keeping its
 * place in the spatial index, and a projectile by the motion state of the projectile system. The step is the vector of the entity's heading
 * scaled by the distance ({@link MotionModel#getVectorX}); the entity's position and its exact position move by it, its speed and destination
 * stay. An entity of another kind, of a kind whose system the game does not have, or a unit that is no longer in the game (a dying unit) does
 * not move.
 */
public final class StandardMovementEffects implements MovementEffects {
    private final @NotNull MotionModel motionModel;

    private @Nullable MovementSystem movement;
    private @Nullable ProjectileSystem projectiles;
    private @Nullable SpatialIndex spatialIndex;

    /**
     * Creates a {@link StandardMovementEffects} instance; it moves nothing until it is attached.
     *
     * @param motionModel the motion model whose direction vectors scale the steps
     */
    public StandardMovementEffects(@NotNull MotionModel motionModel) {
        this.motionModel = motionModel;

        this.movement     = null;
        this.projectiles  = null;
        this.spatialIndex = null;
    }


    /**
     * Resolves what the service uses from the game. The animation system calls it once, when it is attached.
     * <p>
     * Takes the movement system, the projectile system and the spatial index if the game has them.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.movement     = game.findSystem(MovementSystem.KEY);
        this.projectiles  = game.findSystem(ProjectileSystem.KEY);
        this.spatialIndex = game.findSystem(SpatialIndex.KEY);
    }

    /**
     * Moves an animated entity forward, in the direction it faces.
     * <p>
     * Moves a unit or a projectile by its heading's vector as the class description says.
     *
     * @param animated the animated entity
     * @param distance the distance in world units
     */
    @Override
    public void move(@NotNull Animated animated, int distance) {
        Entity entity = animated.getEntity();
        MovementSystem attachedMovement = this.movement;
        ProjectileSystem attachedProjectiles = this.projectiles;

        if (entity instanceof Unit unit && unit.isInGame() && attachedMovement != null) {
            int startX = unit.getPositionX();
            int startY = unit.getPositionY();

            this.moveForward(attachedMovement.getMotionState(), unit, distance);

            SpatialIndex attachedIndex = this.spatialIndex;

            if (attachedIndex != null) {
                attachedIndex.relocate(unit, unit.getPositionX() - startX, unit.getPositionY() - startY);
            }
        } else if (entity instanceof Projectile projectile && attachedProjectiles != null) {
            this.moveForward(attachedProjectiles.getMotionState(), projectile, distance);
        }
    }

    private void moveForward(@NotNull MotionState motion, @NotNull PositionedEntity entity, int distance) {
        int direction = motion.getHeading(entity).toResolution(this.motionModel.getDirectionResolution()).getStep();
        int positionX = entity.getPositionX() + this.motionModel.getVectorX(direction, distance);
        int positionY = entity.getPositionY() + this.motionModel.getVectorY(direction, distance);

        entity.setPosition(positionX, positionY);
        motion.setFixedPositionX(entity, positionX << FixedPointUtils.FRACTION_BITS);
        motion.setFixedPositionY(entity, positionY << FixedPointUtils.FRACTION_BITS);
    }
}
