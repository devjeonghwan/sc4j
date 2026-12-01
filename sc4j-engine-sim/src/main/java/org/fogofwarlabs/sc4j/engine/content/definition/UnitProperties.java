package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.AmountsProperty;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ConstantProperty;
import org.fogofwarlabs.sc4j.engine.content.property.CostProperty;
import org.fogofwarlabs.sc4j.engine.content.property.FootprintProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeSetProperty;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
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
     * The motion profile that moves the unit; none by default.
     */
    public static final @NotNull ReferenceProperty<MotionProfile> MOTION_PROFILE = new ReferenceProperty<>("motionProfile", MotionProfile.KIND);
    /**
     * The movement layer the unit moves on; {@link MovementLayer#GROUND} by default.
     */
    public static final @NotNull ReferenceProperty<MovementLayer> MOVEMENT_LAYER = new ReferenceProperty<>("movementLayer", MovementLayer.KIND,
                                                                                                           MovementLayer.GROUND);
    /**
     * The maximum hit points, in the hit point unit of the mod.
     */
    public static final @NotNull IntProperty HIT_POINTS = new IntProperty("hitPoints");
    /**
     * The base armor.
     */
    public static final @NotNull IntProperty ARMOR = new IntProperty("armor");
    /**
     * The sight range, in the distance unit of the mod.
     */
    public static final @NotNull IntProperty SIGHT_RANGE = new IntProperty("sightRange");
    /**
     * The range in which the unit picks targets by itself, in world units.
     */
    public static final @NotNull IntProperty TARGET_ACQUISITION_RANGE = new IntProperty("targetAcquisitionRange");
    /**
     * The weapons the unit fires, a constant list of mounts; none by default.
     */
    public static final @NotNull ConstantProperty<List<WeaponMount>> WEAPONS = new ConstantProperty<>("weapons", List.of(), WeaponMount::readList);
    /**
     * The cost of one unit.
     */
    public static final @NotNull CostProperty COST = new CostProperty("cost");
    /**
     * The build time in ticks.
     */
    public static final @NotNull IntProperty BUILD_TIME = new IntProperty("buildTime");
    /**
     * The capacity of each capacity kind the unit provides to its owner once completed.
     */
    public static final @NotNull AmountsProperty<CapacityKind> CAPACITY_PROVIDED = new AmountsProperty<>("capacityProvided", CapacityKind.KIND);
    /**
     * The capacity of each capacity kind the unit uses from the time it is queued.
     */
    public static final @NotNull AmountsProperty<CapacityKind> CAPACITY_USED = new AmountsProperty<>("capacityUsed", CapacityKind.KIND);
    /**
     * The transport space the unit takes.
     */
    public static final @NotNull IntProperty SPACE_REQUIRED = new IntProperty("spaceRequired");
    /**
     * The transport space the unit offers.
     */
    public static final @NotNull IntProperty SPACE_PROVIDED = new IntProperty("spaceProvided");
    /**
     * The cells the unit stands on when it is placed on the grid; none by default.
     */
    public static final @NotNull FootprintProperty FOOTPRINT = new FootprintProperty("footprint");
    /**
     * The space the unit takes around its position, in world units; its position alone by default.
     */
    public static final @NotNull CollisionShapeProperty COLLISION = new CollisionShapeProperty("collision");
    /**
     * The tags; none by default.
     */
    public static final @NotNull TypeSetProperty<UnitTag> TAGS = new TypeSetProperty<>("tags", UnitTag.KIND);
    /**
     * The order a unit of the type idles with: the order it starts with once completed and returns to once its orders are done; none by default.
     */
    public static final @NotNull ReferenceProperty<OrderType> IDLE_ORDER = new ReferenceProperty<>("idleOrder", OrderType.KIND);
    /**
     * The amount of each resource kind a worker of the type carries from one gathering trip, replacing the amount of the resource kind;
     * {@code 0} for a kind keeps the amount of the kind.
     */
    public static final @NotNull AmountsProperty<ResourceKind> GATHER_AMOUNTS = new AmountsProperty<>("gatherAmounts", ResourceKind.KIND);
    /**
     * The resource kinds a resource depot of the type accepts; none accepts every kind.
     */
    public static final @NotNull TypeSetProperty<ResourceKind> ACCEPTED_RESOURCES = new TypeSetProperty<>("acceptedResources", ResourceKind.KIND);
    /**
     * The visual a unit of the type shows; none by default, a unit without picture.
     */
    public static final @NotNull ReferenceProperty<VisualType> VISUAL = new ReferenceProperty<>("visual", VisualType.KIND);
    /**
     * The ticks a unit of the type that died stays dying, playing its death, before its slot is freed; {@code 0} by default, freed at once.
     */
    public static final @NotNull IntProperty DYING_TIME = new IntProperty("dyingTime");

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(FACTION, MOTION_PROFILE, MOVEMENT_LAYER, HIT_POINTS, ARMOR,
                                                                                      SIGHT_RANGE, TARGET_ACQUISITION_RANGE, WEAPONS, COST,
                                                                                      BUILD_TIME, CAPACITY_PROVIDED, CAPACITY_USED, SPACE_REQUIRED,
                                                                                      SPACE_PROVIDED, FOOTPRINT, COLLISION, TAGS, IDLE_ORDER,
                                                                                      GATHER_AMOUNTS, ACCEPTED_RESOURCES, VISUAL, DYING_TIME);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private UnitProperties() {
    }
}
