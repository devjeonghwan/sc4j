package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.jetbrains.annotations.NotNull;

/**
 * Plays the sounds an animation asks for ({@code PlaySound}). The engine default is {@link StandardSoundEffects}, which keeps the sounds of the
 * tick for the client to play through the tick effect journal.
 */
public interface SoundEffects extends AnimationService {
    /**
     * Plays a sound at an animated entity.
     *
     * @param animated the animated entity
     * @param sound    the sound type
     */
    void playSound(@NotNull Animated animated, @NotNull SoundType sound);
}
