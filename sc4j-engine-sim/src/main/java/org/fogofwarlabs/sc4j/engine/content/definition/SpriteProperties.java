package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ImageType;
import org.fogofwarlabs.sc4j.engine.content.type.SpriteType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the sprite types ({@link SpriteType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class SpriteProperties {
    /**
     * The main image of the sprite; none by default.
     */
    public static final @NotNull ReferenceProperty<ImageType> IMAGE = new ReferenceProperty<>("image", ImageType.KIND);
    /**
     * The size of the selection circle.
     */
    public static final @NotNull IntProperty SELECTION_SIZE = new IntProperty("selectionSize");

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(IMAGE, SELECTION_SIZE);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private SpriteProperties() {
    }
}
