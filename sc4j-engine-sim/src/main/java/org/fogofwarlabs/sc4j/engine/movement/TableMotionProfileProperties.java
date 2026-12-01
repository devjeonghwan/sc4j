package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the motion profile values of a unit or projectile from the game's motion profile table by the motion profile of its motion state
 * ({@link MotionState#getMotionProfileIndex}): the engine default {@link MotionProfileProperties}. An object without a motion profile has top
 * speed, acceleration and stopping distance {@code 0} and no accelerating turn. The columns are resolved when it is created; a read is two array
 * reads.
 */
public final class TableMotionProfileProperties implements MotionProfileProperties {
    private final @NotNull IntColumn topSpeed;
    private final @NotNull IntColumn acceleration;
    private final @NotNull IntColumn stoppingDistance;
    private final @NotNull BooleanColumn acceleratingTurn;

    /**
     * Creates a {@link TableMotionProfileProperties} instance over a motion profile table.
     *
     * @param motionProfiles the motion profile table of the game
     */
    public TableMotionProfileProperties(@NotNull TypeTable<MotionProfile> motionProfiles) {
        this.topSpeed         = motionProfiles.getColumn(MotionProperties.TOP_SPEED);
        this.acceleration     = motionProfiles.getColumn(MotionProperties.ACCELERATION);
        this.stoppingDistance = motionProfiles.getColumn(MotionProperties.STOPPING_DISTANCE);
        this.acceleratingTurn = motionProfiles.getColumn(MotionProperties.ACCELERATING_TURN);
    }

    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return the top speed of the object's motion profile, fixed-point with eight fraction bits
     */
    @Override
    public int getTopSpeed(@NotNull MotionState motion, @NotNull Entity object) {
        int index = motion.getMotionProfileIndex(object);

        return index != TypeRegistry.NO_INDEX ? this.topSpeed.get(index) : 0;
    }

    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return the acceleration of the object's motion profile, fixed-point with eight fraction bits
     */
    @Override
    public int getAcceleration(@NotNull MotionState motion, @NotNull Entity object) {
        int index = motion.getMotionProfileIndex(object);

        return index != TypeRegistry.NO_INDEX ? this.acceleration.get(index) : 0;
    }

    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return the distance the object's motion profile needs to stop from its top speed, fixed-point with eight fraction bits
     */
    @Override
    public int getStoppingDistance(@NotNull MotionState motion, @NotNull Entity object) {
        int index = motion.getMotionProfileIndex(object);

        return index != TypeRegistry.NO_INDEX ? this.stoppingDistance.get(index) : 0;
    }

    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return {@code true} if the turn rate of the object grows by one each tick it turns, {@code false} otherwise
     */
    @Override
    public boolean isAcceleratingTurn(@NotNull MotionState motion, @NotNull Entity object) {
        int index = motion.getMotionProfileIndex(object);

        return index != TypeRegistry.NO_INDEX && this.acceleratingTurn.get(index);
    }
}
