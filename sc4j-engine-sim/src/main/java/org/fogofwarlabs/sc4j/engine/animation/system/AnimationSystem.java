package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.Image;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the animation programs of the images of a game; the system is its own tick phase, which updates every image once.
 * The engine default is {@link StandardAnimationSystem}; a mod replaces the whole system by registering another
 * implementation under {@link #KEY}.
 * <p>
 * The animation set of an image is the set its image type ({@link Image#getType()}) names in the per-game image type table, a set of the
 * content's animation library ({@link AnimationLibrary}).
 * <p>
 * The system owns the run budget of its programs ({@link #getInstructionLimit()}): no gameplay operation passes an instruction limit; an effect
 * that an instruction starts runs inside the budget of the update that runs the instruction.
 * <p>
 * Determinism contract: images are updated once per running tick, in pool order of the used image slots, after the
 * phases registered before the animation phase; random values come only from the game generator with the system's one
 * random source; starting and stopping an animation draws nothing and runs no instruction.
 */
public interface AnimationSystem extends GameSystem, TickPhase {
    /**
     * The key of the animation system.
     */
    @NotNull SystemKey<AnimationSystem> KEY = SystemKey.of("animation", AnimationSystem.class);

    /**
     * @return the animation library of the game
     */
    @NotNull AnimationLibrary getLibrary();

    /**
     * @return the running animation of every image, indexed by the image index
     */
    @NotNull AnimationState getState();

    /**
     * @return the number of instructions one update of an image may run, the nested runs its instructions start included
     */
    int getInstructionLimit();

    /**
     * Starts an animation of an image's set; the first instruction runs in the next update of the image.
     *
     * @param image the allocated image
     * @param kind  the kind
     * @return {@code true} if the image's set has the animation and it was started, {@code false} otherwise
     */
    boolean play(@NotNull Image image, @NotNull AnimationKind kind);

    /**
     * Stops the animation of an image; it keeps the frame it shows.
     *
     * @param image the image
     */
    void stop(@NotNull Image image);

    /**
     * Checks whether an image runs its animation program.
     *
     * @param image the image
     * @return {@code true} if the program runs, {@code false} if it ended, was stopped or never started
     */
    boolean isPlaying(@NotNull Image image);

    /**
     * Updates the animation of one image outside the tick phase, for example right after it is started.
     *
     * @param image the image
     * @throws IllegalStateException if the update reaches the instruction limit or the end of the program, or an instruction fails
     */
    void update(@NotNull Image image);
}
