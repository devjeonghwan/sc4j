package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ImageType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the image types ({@link ImageType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class ImageProperties {
    /**
     * The set of the animation library of the content the image plays; none by default.
     */
    public static final @NotNull ReferenceProperty<AnimationSet> ANIMATION_SET = new ReferenceProperty<>("animationSet", AnimationSet.KIND);
    /**
     * Whether the image turns with its sprite.
     */
    public static final @NotNull BooleanProperty TURNING = new BooleanProperty("turning", false);
    /**
     * Whether a click on the image selects its unit.
     */
    public static final @NotNull BooleanProperty CLICKABLE = new BooleanProperty("clickable", false);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(ANIMATION_SET, TURNING, CLICKABLE);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private ImageProperties() {
    }
}
