package org.fogofwarlabs.sc4j.engine.animation.instruction;

import org.fogofwarlabs.sc4j.engine.animation.AnimationContext;
import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationStep;
import org.fogofwarlabs.sc4j.engine.animation.effect.OverlayEffects;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.jetbrains.annotations.NotNull;

/**
 * Creates an overlay, a child visual, at an offset from the animated entity ({@link OverlayEffects#spawnOverlay}) and goes on.
 * <p>
 * The offsets are picture-space offsets in pixels of the parent's sprite sheet, not world units: an overlay is drawn on the picture of its
 * parent, so its offset is a place on that picture rather than on the map and stays the same in every projection.
 */
public final class SpawnOverlay extends AnimationInstruction {
    private final @NotNull VisualType visualType;
    private final int offsetX;
    private final int offsetY;

    /**
     * Creates a {@link SpawnOverlay} instance.
     *
     * @param visualType the visual type of the overlay
     * @param offsetX    the horizontal offset on the animated entity's picture, in pixels
     * @param offsetY    the vertical offset on the animated entity's picture, in pixels
     */
    public SpawnOverlay(@NotNull VisualType visualType, int offsetX, int offsetY) {
        this.visualType = visualType;
        this.offsetX    = offsetX;
        this.offsetY    = offsetY;
    }

    /**
     * @return the visual type of the overlay
     */
    public @NotNull VisualType getVisualType() {
        return this.visualType;
    }

    /**
     * @return the horizontal offset on the animated entity's picture, in pixels
     */
    public int getOffsetX() {
        return this.offsetX;
    }

    /**
     * @return the vertical offset on the animated entity's picture, in pixels
     */
    public int getOffsetY() {
        return this.offsetY;
    }


    /**
     * Runs this instruction for the animated object of the context.
     * <p>
     * Creates the overlay through the game's {@link OverlayEffects} and continues at the next position; a game without them fails with an
     * {@link IllegalStateException}.
     *
     * @param context the running animation of one object
     * @return how the program continues
     */
    @Override
    public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
        context.require(OverlayEffects.class).spawnOverlay(context.getAnimated(), this.visualType, this.offsetX, this.offsetY);

        return AnimationStep.CONTINUE;
    }
}
