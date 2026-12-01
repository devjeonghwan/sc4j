package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.CostProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the upgrade types ({@link UpgradeType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class UpgradeProperties {
    /**
     * The faction that researches the upgrade; none by default.
     */
    public static final @NotNull ReferenceProperty<Faction> FACTION = new ReferenceProperty<>("faction", Faction.KIND);
    /**
     * The cost of the first level.
     */
    public static final @NotNull CostProperty BASE_COST = new CostProperty("baseCost");
    /**
     * The cost each further level adds.
     */
    public static final @NotNull CostProperty COST_FACTOR = new CostProperty("costFactor");
    /**
     * The research time of the first level, in ticks.
     */
    public static final @NotNull IntProperty BASE_TIME = new IntProperty("baseTime");
    /**
     * The research time each further level adds, in ticks.
     */
    public static final @NotNull IntProperty TIME_FACTOR = new IntProperty("timeFactor");
    /**
     * The default maximum level, the initial maximum level of every player.
     */
    public static final @NotNull IntProperty MAXIMUM_LEVEL = new IntProperty("maximumLevel");

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(FACTION, BASE_COST, COST_FACTOR, BASE_TIME, TIME_FACTOR,
                                                                                      MAXIMUM_LEVEL);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private UpgradeProperties() {
    }
}
