package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the overlays an animation asks for ({@code SpawnOverlay}): a child visual shown on an animated entity, such as a muzzle flash or a
 * shadow. The engine has no default: overlays are entities of a game's own kind (with its own visual columns), so a game that uses them
 * registers its implementation.
 * <p>
 * The offsets are picture-space offsets in pixels of the parent's sprite sheet, not world units: an overlay is drawn on the picture of its
 * parent, so its offset is a place on that picture rather than on the map and stays the same in every projection.
 */
public interface OverlayEffects extends AnimationService {
    /**
     * Creates an overlay on an animated entity.
     *
     * @param animated   the animated entity
     * @param visualType the visual type of the overlay
     * @param offsetX    the horizontal offset on the animated entity's picture, in pixels
     * @param offsetY    the vertical offset on the animated entity's picture, in pixels
     */
    void spawnOverlay(@NotNull Animated animated, @NotNull VisualType visualType, int offsetX, int offsetY);
}
