package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the overlays an animation asks for ({@code SpawnOverlay}): a child visual shown on an animated entity, such as a muzzle flash or a
 * shadow. The engine has no default: overlays are entities of a game's own kind (with its own visual columns), so a game that uses them
 * registers its implementation.
 */
public interface OverlayEffects extends AnimationService {
    /**
     * Creates an overlay on an animated entity.
     *
     * @param animated   the animated entity
     * @param visualType the visual type of the overlay
     * @param offsetX    the horizontal offset from the animated entity
     * @param offsetY    the vertical offset from the animated entity
     */
    void spawnOverlay(@NotNull Animated animated, @NotNull VisualType visualType, int offsetX, int offsetY);
}
