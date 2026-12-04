package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Plays the sounds an animation asks for ({@code PlaySound}) and holds the sounds of the latest tick that asked for one, each with its source
 * entity, the world position the source had and the values the game took when it raised the sound, for the client to play through the tick
 * effect journal ({@link SoundEffectListener}). The sounds are output of the tick, not game state: they are neither hashed nor snapshotted. The
 * engine default is {@link StandardSoundEffects}.
 */
public interface SoundEffects extends AnimationService {
    /**
     * @return the number of sounds held
     */
    int getCount();

    /**
     * Returns the entity a held sound plays at.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the entity
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @NotNull Entity getSource(int index);

    /**
     * Returns the sound type of a held sound.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the sound type
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @NotNull SoundType getSound(int index);

    /**
     * Returns the world x of a held sound in world units: the position its source had, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world x
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    int getX(int index);

    /**
     * Returns the world y of a held sound in world units: the position its source had, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world y
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    int getY(int index);

    /**
     * Returns the values the game took when it raised a held sound, such as a voice or a volume choice that depends on the state of that tick.
     * The sound player gets them with the sound ({@link SoundEffect#findValues}).
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the values, or {@code null} for a sound without values
     * @throws IndexOutOfBoundsException if no sound has the index
     * @implSpec Checks the index and returns {@code null}: the sounds carry no values.
     */
    default @Nullable Object getValues(int index) {
        Objects.checkIndex(index, this.getCount());

        return null;
    }


    /**
     * Plays a sound at an animated entity.
     *
     * @param animated the animated entity
     * @param sound    the sound type
     */
    void playSound(@NotNull Animated animated, @NotNull SoundType sound);

    /**
     * Drops every held sound.
     */
    void clear();
}
