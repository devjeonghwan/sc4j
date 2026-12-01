package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.PositionedEntity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Keeps the sounds the animations of one tick ask for, the engine default {@link SoundEffects}: each with its source entity and the world
 * position the source had. The sounds are output of the tick, not game state: they are neither hashed nor snapshotted. A {@link SoundEffectListener}
 * takes them after every tick and plays them through the tick effect journal; the first sound of a later tick drops the sounds no listener took,
 * so a game without a listener keeps at most the sounds of one tick.
 * <p>
 * Recording allocates nothing once the arrays hold the largest number of sounds of a tick so far.
 */
public final class StandardSoundEffects implements SoundEffects {
    private static final int INITIAL_CAPACITY = 16;
    private static final int NO_TICK = -1;

    private static <T> @NotNull T requireHeld(@Nullable T value, int index) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The sound {0} is not held.", index);
        }

        return value;
    }


    private @Nullable Game game;
    private int tick;

    private @Nullable Entity @NotNull [] sources;
    private @Nullable SoundType @NotNull [] sounds;
    private int @NotNull [] positionsX;
    private int @NotNull [] positionsY;
    private int count;

    /**
     * Creates a {@link StandardSoundEffects} instance without sounds; it records nothing until it is attached.
     */
    public StandardSoundEffects() {
        this.game = null;
        this.tick = NO_TICK;

        this.sources    = new Entity[INITIAL_CAPACITY];
        this.sounds     = new SoundType[INITIAL_CAPACITY];
        this.positionsX = new int[INITIAL_CAPACITY];
        this.positionsY = new int[INITIAL_CAPACITY];
        this.count      = 0;
    }

    /**
     * @return the tick whose sounds the effects hold
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the number of sounds held
     */
    public int getCount() {
        return this.count;
    }

    /**
     * Returns the entity a held sound plays at.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the entity
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    public @NotNull Entity getSource(int index) {
        return requireHeld(this.sources[this.checkIndex(index)], index);
    }

    /**
     * Returns the sound type of a held sound.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the sound type
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    public @NotNull SoundType getSound(int index) {
        return requireHeld(this.sounds[this.checkIndex(index)], index);
    }

    /**
     * Returns the world x of a held sound in world units: the position its source had, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world x
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    public int getX(int index) {
        return this.positionsX[this.checkIndex(index)];
    }

    /**
     * Returns the world y of a held sound in world units: the position its source had, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world y
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    public int getY(int index) {
        return this.positionsY[this.checkIndex(index)];
    }


    /**
     * Resolves what the service uses from the game. The animation system calls it once, when it is attached.
     * <p>
     * Takes the game whose ticks the recorded sounds belong to and drops every held sound.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.game = game;

        this.clear();
    }

    /**
     * Plays a sound at an animated entity.
     * <p>
     * Records the sound with the entity and its position, after dropping the sounds of an earlier tick.
     *
     * @param animated the animated entity
     * @param sound    the sound type
     * @throws IllegalStateException if the effects are not attached
     */
    @Override
    public void playSound(@NotNull Animated animated, @NotNull SoundType sound) {
        Game attachedGame = this.game;

        if (attachedGame == null) {
            throw Exceptions.newIllegalStateException("The standard sound effects are not attached.");
        }

        int currentTick = attachedGame.getTick();

        if (currentTick != this.tick) {
            this.clear();

            this.tick = currentTick;
        }

        if (this.count == this.sources.length) {
            int capacity = this.count * 2;

            this.sources    = Arrays.copyOf(this.sources, capacity);
            this.sounds     = Arrays.copyOf(this.sounds, capacity);
            this.positionsX = Arrays.copyOf(this.positionsX, capacity);
            this.positionsY = Arrays.copyOf(this.positionsY, capacity);
        }

        Entity source = animated.getEntity();
        boolean positioned = source instanceof PositionedEntity;

        this.sources[this.count]    = source;
        this.sounds[this.count]     = sound;
        this.positionsX[this.count] = positioned ? ((PositionedEntity) source).getPositionX() : 0;
        this.positionsY[this.count] = positioned ? ((PositionedEntity) source).getPositionY() : 0;
        this.count++;
    }

    /**
     * Drops every held sound.
     */
    public void clear() {
        Arrays.fill(this.sources, 0, this.count, null);
        Arrays.fill(this.sounds, 0, this.count, null);

        this.count = 0;
    }

    private int checkIndex(int index) {
        if (index < 0 || index >= this.count) {
            throw Exceptions.newIndexOutOfBoundsException("No sound {0} of {1}.", index, this.count);
        }

        return index;
    }
}
