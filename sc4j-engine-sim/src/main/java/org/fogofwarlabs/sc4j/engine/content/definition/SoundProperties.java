package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the sound types ({@link SoundType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class SoundProperties {
    /**
     * The priority of the sound against other sounds.
     */
    public static final @NotNull IntProperty PRIORITY = new IntProperty("priority");
    /**
     * The volume of the sound.
     */
    public static final @NotNull IntProperty VOLUME = new IntProperty("volume");

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(PRIORITY, VOLUME);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private SoundProperties() {
    }
}
