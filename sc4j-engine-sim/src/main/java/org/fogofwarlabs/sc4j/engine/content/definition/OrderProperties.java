package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the order types ({@link OrderType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class OrderProperties {
    /**
     * The weapon the order uses; none by default.
     */
    public static final @NotNull ReferenceProperty<WeaponType> WEAPON = new ReferenceProperty<>("weapon", WeaponType.KIND);
    /**
     * The tech the order uses; none by default.
     */
    public static final @NotNull ReferenceProperty<TechType> TECH = new ReferenceProperty<>("tech", TechType.KIND);
    /**
     * Whether another order may interrupt the order.
     */
    public static final @NotNull BooleanProperty INTERRUPTIBLE = new BooleanProperty("interruptible", false);
    /**
     * Whether the order may be queued after others.
     */
    public static final @NotNull BooleanProperty QUEUEABLE = new BooleanProperty("queueable", false);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(WEAPON, TECH, INTERRUPTIBLE, QUEUEABLE);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private OrderProperties() {
    }
}
