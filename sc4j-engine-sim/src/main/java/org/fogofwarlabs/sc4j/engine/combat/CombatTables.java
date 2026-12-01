package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds what the standard combat reads from the content of one game, resolved once when it is attached: the weapon mounts of every unit type
 * with their filters, the filter and the splash profile of every weapon type, the unit and weapon tables, and the stat modifiers of the content.
 * The targeting, the weapons and the unit health of the standard combat share it.
 */
final class CombatTables {
    /**
     * The mount index of a unit that has no mount for a target.
     */
    static final int NO_MOUNT = -1;

    /**
     * Returns the largest number of weapon mounts of a unit type of a content.
     *
     * @param definition the content definition
     * @return the mount count, {@code 0} for a content without armed unit types
     */
    static int findMountCount(@NotNull ContentDefinition definition) {
        TypeRegistry<UnitType> unitRegistry = definition.getTypes(UnitType.KIND);
        int mountCount = 0;

        for (int typeIndex = 0; typeIndex < unitRegistry.getCount(); typeIndex++) {
            List<WeaponMount> mounts = definition.getDefinition(UnitType.KIND, typeIndex).get(UnitProperties.WEAPONS);

            mountCount = Math.max(mountCount, mounts != null ? mounts.size() : 0);
        }

        return mountCount;
    }


    private final @NotNull ContentRules rules;
    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull TypeRegistry<WeaponType> weaponTypes;

    private final @NotNull TypeTable<UnitType> unitTable;
    private final @NotNull TypeTable<WeaponType> weaponTable;
    private final @NotNull IntColumn layers;
    private final @NotNull IntColumn tags;

    private final @NotNull WeaponType @NotNull [] @NotNull [] mountWeapons;
    private final @Nullable TargetFilter.Resolved @NotNull [] @NotNull [] mountFilters;
    private final TargetFilter.@NotNull Resolved @NotNull [] weaponFilters;
    private final @NotNull SplashProfile @NotNull [] splashProfiles;
    private final int maximumMountCount;

    private final @NotNull StatQuery<UnitType> unitQuery;
    private final @NotNull StatQuery<WeaponType> weaponQuery;

    /**
     * Creates a {@link CombatTables} instance over the content of a game.
     *
     * @param content the content of the game
     * @throws IllegalArgumentException if a mount names a weapon or a filter names a type that is not registered
     */
    CombatTables(@NotNull GameContent content) {
        ContentDefinition definition = content.getDefinition();

        this.rules       = definition.getRules();
        this.unitTypes   = definition.getTypes(UnitType.KIND);
        this.weaponTypes = definition.getTypes(WeaponType.KIND);

        this.unitTable   = content.getTable(UnitType.KIND);
        this.weaponTable = content.getTable(WeaponType.KIND);
        this.layers      = this.unitTable.getColumn(UnitProperties.MOVEMENT_LAYER);
        this.tags        = this.unitTable.getColumn(UnitProperties.TAGS);

        this.mountWeapons      = new WeaponType[this.unitTypes.getCount()][];
        this.mountFilters      = new TargetFilter.Resolved[this.unitTypes.getCount()][];
        this.weaponFilters     = new TargetFilter.Resolved[this.weaponTypes.getCount()];
        this.splashProfiles    = new SplashProfile[this.weaponTypes.getCount()];
        this.maximumMountCount = findMountCount(definition);

        this.unitQuery   = new StatQuery<>(content);
        this.weaponQuery = new StatQuery<>(content);

        for (int typeIndex = 0; typeIndex < this.mountWeapons.length; typeIndex++) {
            this.resolveMounts(definition, typeIndex);
        }

        for (int weaponIndex = 0; weaponIndex < this.weaponFilters.length; weaponIndex++) {
            WeaponType weapon = this.weaponTypes.get(weaponIndex);

            this.weaponFilters[weaponIndex]  = this.weaponTable.get(WeaponProperties.TARGETS, weapon).resolve(definition);
            this.splashProfiles[weaponIndex] = this.weaponTable.get(WeaponProperties.SPLASH, weapon);
        }
    }

    private void resolveMounts(@NotNull ContentDefinition definition, int typeIndex) {
        List<WeaponMount> mounts = definition.getDefinition(UnitType.KIND, typeIndex).get(UnitProperties.WEAPONS);
        List<WeaponMount> typeMounts = mounts != null ? mounts : List.of();

        this.mountWeapons[typeIndex] = new WeaponType[typeMounts.size()];
        this.mountFilters[typeIndex] = new TargetFilter.Resolved[typeMounts.size()];

        for (int mountIndex = 0; mountIndex < typeMounts.size(); mountIndex++) {
            WeaponMount mount = typeMounts.get(mountIndex);
            TargetFilter mountTargets = mount.getTargets();

            this.weaponTypes.requireIndex(mount.getWeapon());

            this.mountWeapons[typeIndex][mountIndex] = mount.getWeapon();
            this.mountFilters[typeIndex][mountIndex] = mountTargets != null ? mountTargets.resolve(definition) : null;
        }
    }

    /**
     * @return the stat modifiers and damage layers of the content
     */
    @NotNull ContentRules getRules() {
        return this.rules;
    }

    /**
     * @return the unit type table of the game
     */
    @NotNull TypeTable<UnitType> getUnitTable() {
        return this.unitTable;
    }

    /**
     * @return the weapon type table of the game
     */
    @NotNull TypeTable<WeaponType> getWeaponTable() {
        return this.weaponTable;
    }

    /**
     * @param unit the unit
     * @return the content index of the unit's type, or {@link TypeRegistry#NO_INDEX} for a unit without type
     */
    int getTypeIndex(@NotNull Unit unit) {
        UnitType type = unit.getType();

        return type != null ? this.unitTypes.indexOf(type) : TypeRegistry.NO_INDEX;
    }

    /**
     * @param weapon the weapon type
     * @return the content index of the weapon type
     */
    int getWeaponIndex(@NotNull WeaponType weapon) {
        return this.weaponTypes.requireIndex(weapon);
    }

    /**
     * @param typeIndex the content index of a unit type
     * @return the number of weapon mounts of the unit type
     */
    int getMountCount(int typeIndex) {
        return this.mountWeapons[typeIndex].length;
    }

    /**
     * @param typeIndex  the content index of a unit type
     * @param mountIndex the mount index, {@code 0} up to the mount count of the type minus one
     * @return the weapon of the mount
     */
    @NotNull WeaponType getWeapon(int typeIndex, int mountIndex) {
        return this.mountWeapons[typeIndex][mountIndex];
    }

    /**
     * @return the largest number of weapon mounts of a unit type
     */
    int getMaximumMountCount() {
        return this.maximumMountCount;
    }

    /**
     * @param weaponIndex the content index of a weapon type
     * @return the splash profile of the weapon type, {@link SplashProfile#NONE} without splash
     */
    @NotNull SplashProfile getSplashProfile(int weaponIndex) {
        return this.splashProfiles[weaponIndex];
    }


    /**
     * Finds the first mount of a unit type whose weapon filter and mount filter select a target type.
     *
     * @param typeIndex       the content index of the attacking unit type
     * @param targetTypeIndex the content index of the target unit type
     * @return the mount index, or {@link #NO_MOUNT} if no mount selects the target type
     */
    int findTargetMount(int typeIndex, int targetTypeIndex) {
        for (int mountIndex = 0; mountIndex < this.mountWeapons[typeIndex].length; mountIndex++) {
            if (this.isMountTarget(typeIndex, mountIndex, targetTypeIndex)) {
                return mountIndex;
            }
        }

        return NO_MOUNT;
    }

    /**
     * Checks whether the weapon filter and the mount filter of one mount of a unit type select a target type.
     *
     * @param typeIndex       the content index of the attacking unit type
     * @param mountIndex      the mount index
     * @param targetTypeIndex the content index of the target unit type
     * @return {@code true} if both filters select the target type, {@code false} otherwise
     */
    boolean isMountTarget(int typeIndex, int mountIndex, int targetTypeIndex) {
        int weaponIndex = this.weaponTypes.indexOf(this.mountWeapons[typeIndex][mountIndex]);
        TargetFilter.Resolved mountFilter = this.mountFilters[typeIndex][mountIndex];

        return this.isWeaponTarget(weaponIndex, targetTypeIndex) &&
               (mountFilter == null || mountFilter.matches(this.layers.get(targetTypeIndex), this.tags, targetTypeIndex));
    }

    /**
     * Checks whether the filter of a weapon type selects a target type.
     *
     * @param weaponIndex     the content index of the weapon type
     * @param targetTypeIndex the content index of the target unit type
     * @return {@code true} if the filter selects the target type, {@code false} otherwise
     */
    boolean isWeaponTarget(int weaponIndex, int targetTypeIndex) {
        return this.weaponFilters[weaponIndex].matches(this.layers.get(targetTypeIndex), this.tags, targetTypeIndex);
    }

    /**
     * Applies the content's modifiers of a unit stat.
     *
     * @param stat  the stat
     * @param owner the owner of the unit
     * @param type  the unit's type
     * @param unit  the unit
     * @param value the value before the modifiers
     * @return the value after the modifiers
     */
    int getUnitStat(@NotNull Stat<UnitType> stat, @NotNull Player owner, @NotNull UnitType type, @NotNull Unit unit, int value) {
        return this.rules.apply(stat, this.unitQuery.set(owner, type, type, unit), value);
    }

    /**
     * Applies the content's modifiers of a weapon stat.
     *
     * @param stat   the stat
     * @param owner  the owner of the unit
     * @param weapon the weapon type
     * @param unit   the unit that has the weapon
     * @param value  the value before the modifiers
     * @return the value after the modifiers
     */
    int getWeaponStat(@NotNull Stat<WeaponType> stat, @NotNull Player owner, @NotNull WeaponType weapon, @NotNull Unit unit, int value) {
        return this.rules.apply(stat, this.weaponQuery.set(owner, weapon, unit.getType(), unit), value);
    }
}
