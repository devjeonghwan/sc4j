package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.jetbrains.annotations.NotNull;

/**
 * Plays the sound of an animation on the client: a {@link SoundEffectListener} calls it once for each sound the tick effect journal plays.
 */
@FunctionalInterface
public interface SoundPlayer {
    /**
     * Plays a sound at a world position.
     *
     * @param sound the sound type
     * @param x     the world x of the sound, in world units
     * @param y     the world y of the sound, in world units
     */
    void play(@NotNull SoundType sound, int x, int y);
}
