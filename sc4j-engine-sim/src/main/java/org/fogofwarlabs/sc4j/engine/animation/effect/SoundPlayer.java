package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.jetbrains.annotations.NotNull;

/**
 * Plays the sound of an animation on the client: a {@link SoundEffectListener} calls it once for each sound the tick effect journal plays.
 * <p>
 * The player gets the entity whose animation made the sound, so a client can choose by it: play only the sounds of entities the local player
 * sees, limit the sounds of one entity, or take its owner's voice. The journal plays the sound after its tick, possibly after later ticks, when
 * the entity may be freed and its slot taken by another entity: a player that reads the entity's state (its owner, whether the local player
 * sees it) reads the state at the play step.
 */
@FunctionalInterface
public interface SoundPlayer {
    /**
     * Plays a sound at a world position.
     *
     * @param source the entity whose animation made the sound
     * @param sound  the sound type
     * @param x      the world x of the sound, in world units
     * @param y      the world y of the sound, in world units
     */
    void play(@NotNull Entity source, @NotNull SoundType sound, int x, int y);
}
