package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TagSetProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.DamageKind;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the weapon types ({@link WeaponType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class WeaponProperties {
    /**
     * The damage of one hit.
     */
    public static final @NotNull IntProperty DAMAGE = new IntProperty("damage");
    /**
     * The damage one upgrade level adds.
     */
    public static final @NotNull IntProperty DAMAGE_BONUS = new IntProperty("damageBonus");
    /**
     * The number of times one hit applies the damage; {@code 1} by default.
     */
    public static final @NotNull IntProperty DAMAGE_FACTOR = new IntProperty("damageFactor", 1);
    /**
     * The damage kind; none by default.
     */
    public static final @NotNull ReferenceProperty<DamageKind> DAMAGE_KIND = new ReferenceProperty<>("damageKind", DamageKind.KIND);
    /**
     * The upgrade that raises the damage; none by default.
     */
    public static final @NotNull ReferenceProperty<UpgradeType> UPGRADE = new ReferenceProperty<>("upgrade", UpgradeType.KIND);
    /**
     * The ticks between two attacks.
     */
    public static final @NotNull IntProperty COOLDOWN = new IntProperty("cooldown");
    /**
     * The minimum range, in the distance unit of the mod.
     */
    public static final @NotNull IntProperty MINIMUM_RANGE = new IntProperty("minimumRange");
    /**
     * The maximum range, in the distance unit of the mod.
     */
    public static final @NotNull IntProperty MAXIMUM_RANGE = new IntProperty("maximumRange");
    /**
     * The targets the weapon may hit; none by default.
     */
    public static final @NotNull TagSetProperty<WeaponTarget> TARGETS = new TagSetProperty<>("targets", WeaponTarget.class);
    /**
     * The motion profile of the projectile; none for a weapon that hits at once.
     */
    public static final @NotNull ReferenceProperty<MotionProfile> PROJECTILE = new ReferenceProperty<>("projectile", MotionProfile.KIND);
    /**
     * Whether the projectile follows its target; {@code true} by default.
     */
    public static final @NotNull BooleanProperty HOMING = new BooleanProperty("homing", true);
    /**
     * The radius of the inner splash share.
     */
    public static final @NotNull IntProperty SPLASH_INNER_RADIUS = new IntProperty("splashInnerRadius");
    /**
     * The radius of the middle splash share.
     */
    public static final @NotNull IntProperty SPLASH_MIDDLE_RADIUS = new IntProperty("splashMiddleRadius");
    /**
     * The radius of the outer splash share; {@code 0} for a weapon without splash.
     */
    public static final @NotNull IntProperty SPLASH_OUTER_RADIUS = new IntProperty("splashOuterRadius");

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(DAMAGE, DAMAGE_BONUS, DAMAGE_FACTOR, DAMAGE_KIND, UPGRADE,
                                                                                      COOLDOWN, MINIMUM_RANGE, MAXIMUM_RANGE, TARGETS, PROJECTILE,
                                                                                      HOMING, SPLASH_INNER_RADIUS, SPLASH_MIDDLE_RADIUS,
                                                                                      SPLASH_OUTER_RADIUS);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private WeaponProperties() {
    }
}
