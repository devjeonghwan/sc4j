package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.CostProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.KeyedReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TagSetProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the unit types ({@link UnitType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class UnitProperties {
    /**
     * The faction the unit type belongs to; none by default.
     */
    public static final @NotNull ReferenceProperty<Faction> FACTION = new ReferenceProperty<>("faction", Faction.KIND);
    /**
     * The motion profile that moves and draws the unit; none by default.
     */
    public static final @NotNull ReferenceProperty<MotionProfile> MOTION_PROFILE = new ReferenceProperty<>("motionProfile", MotionProfile.KIND);
    /**
     * The maximum hit points, in the hit point unit of the mod.
     */
    public static final @NotNull IntProperty HIT_POINTS = new IntProperty("hitPoints");
    /**
     * The base armor.
     */
    public static final @NotNull IntProperty ARMOR = new IntProperty("armor");
    /**
     * The upgrade that raises the armor; none by default.
     */
    public static final @NotNull ReferenceProperty<UpgradeType> ARMOR_UPGRADE = new ReferenceProperty<>("armorUpgrade", UpgradeType.KIND);
    /**
     * The sight range, in the distance unit of the mod.
     */
    public static final @NotNull IntProperty SIGHT_RANGE = new IntProperty("sightRange");
    /**
     * The range in which the unit picks targets by itself, in the distance unit of the mod.
     */
    public static final @NotNull IntProperty TARGET_ACQUISITION_RANGE = new IntProperty("targetAcquisitionRange");
    /**
     * The weapon against ground targets; none by default.
     */
    public static final @NotNull ReferenceProperty<WeaponType> GROUND_WEAPON = new ReferenceProperty<>("groundWeapon", WeaponType.KIND);
    /**
     * The weapon against air targets; none by default.
     */
    public static final @NotNull ReferenceProperty<WeaponType> AIR_WEAPON = new ReferenceProperty<>("airWeapon", WeaponType.KIND);
    /**
     * The cost of one unit.
     */
    public static final @NotNull CostProperty COST = new CostProperty("cost");
    /**
     * The build time in ticks.
     */
    public static final @NotNull IntProperty BUILD_TIME = new IntProperty("buildTime");
    /**
     * The supply the unit provides to its owner.
     */
    public static final @NotNull IntProperty SUPPLY_PROVIDED = new IntProperty("supplyProvided");
    /**
     * The supply the unit uses.
     */
    public static final @NotNull IntProperty SUPPLY_REQUIRED = new IntProperty("supplyRequired");
    /**
     * The transport space the unit takes.
     */
    public static final @NotNull IntProperty SPACE_REQUIRED = new IntProperty("spaceRequired");
    /**
     * The transport space the unit offers.
     */
    public static final @NotNull IntProperty SPACE_PROVIDED = new IntProperty("spaceProvided");
    /**
     * The width of the placement footprint in pixels.
     */
    public static final @NotNull IntProperty PLACEMENT_WIDTH = new IntProperty("placementWidth");
    /**
     * The height of the placement footprint in pixels.
     */
    public static final @NotNull IntProperty PLACEMENT_HEIGHT = new IntProperty("placementHeight");
    /**
     * The extent of the collision box left of the position, in pixels.
     */
    public static final @NotNull IntProperty COLLISION_LEFT = new IntProperty("collisionLeft");
    /**
     * The extent of the collision box above the position, in pixels.
     */
    public static final @NotNull IntProperty COLLISION_UP = new IntProperty("collisionUp");
    /**
     * The extent of the collision box right of the position, in pixels.
     */
    public static final @NotNull IntProperty COLLISION_RIGHT = new IntProperty("collisionRight");
    /**
     * The extent of the collision box below the position, in pixels.
     */
    public static final @NotNull IntProperty COLLISION_DOWN = new IntProperty("collisionDown");
    /**
     * The traits; none by default.
     */
    public static final @NotNull TagSetProperty<UnitTrait> TRAITS = new TagSetProperty<>("traits", UnitTrait.class);
    /**
     * The order a unit of the type idles with, by the controller kind of its owner: the order it starts with once completed; none by default.
     */
    public static final @NotNull KeyedReferenceProperty<ControllerKind, OrderType> IDLE_ORDERS = new KeyedReferenceProperty<>("idleOrders", ControllerKind.class, OrderType.KIND);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(FACTION, MOTION_PROFILE, HIT_POINTS, ARMOR, ARMOR_UPGRADE,
                                                                                      SIGHT_RANGE, TARGET_ACQUISITION_RANGE, GROUND_WEAPON,
                                                                                      AIR_WEAPON, COST, BUILD_TIME, SUPPLY_PROVIDED, SUPPLY_REQUIRED,
                                                                                      SPACE_REQUIRED, SPACE_PROVIDED, PLACEMENT_WIDTH,
                                                                                      PLACEMENT_HEIGHT, COLLISION_LEFT, COLLISION_UP, COLLISION_RIGHT,
                                                                                      COLLISION_DOWN, TRAITS, IDLE_ORDERS);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private UnitProperties() {
    }
}
