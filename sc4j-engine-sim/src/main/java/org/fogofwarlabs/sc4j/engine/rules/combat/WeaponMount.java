package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Mounts one weapon on a unit type: the weapon type and, optionally, a target filter that narrows the targets of the weapon's own filter for this
 * mount (a weapon that hits any layer mounted to fire at air units only, for example). A unit type has a list of mounts; its units keep a
 * cooldown per mount index, and a unit attacks a target with the first mount whose filters select it. A data file writes a mount as the weapon id
 * or as {@code {"weapon": "bow", "targets": {...}}}.
 */
public final class WeaponMount {
    private static final @NotNull String WEAPON_FIELD = "weapon";
    private static final @NotNull String TARGETS_FIELD = "targets";
    private static final @NotNull Set<@NotNull String> FIELDS = Set.of(WEAPON_FIELD, TARGETS_FIELD);

    /**
     * Creates a {@link WeaponMount} instance that fires at every target of its weapon.
     *
     * @param weapon the weapon type
     * @return the created {@link WeaponMount} instance
     */
    public static @NotNull WeaponMount of(@NotNull WeaponType weapon) {
        return new WeaponMount(weapon, null);
    }

    /**
     * Creates a {@link WeaponMount} instance that fires only at the targets of its weapon that a filter selects too.
     *
     * @param weapon  the weapon type
     * @param targets the filter of the mount
     * @return the created {@link WeaponMount} instance
     */
    public static @NotNull WeaponMount of(@NotNull WeaponType weapon, @NotNull TargetFilter targets) {
        return new WeaponMount(weapon, targets);
    }

    /**
     * Reads a list of mounts from a data file: an array whose elements are weapon ids or objects of {@code weapon} and an optional
     * {@code targets} filter ({@link TargetFilter#readJson}).
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids
     * @return the mounts in array order, unmodifiable
     * @throws IOException if the value is not such an array or names a missing type
     */
    public static @NotNull List<@NotNull WeaponMount> readList(@NotNull Object value, @NotNull String location,
                                                               @NotNull PropertyReadContext context) throws IOException {
        List<?> elements = JsonObjectReader.toArray(value, location);
        List<WeaponMount> mounts = new ArrayList<>(elements.size());

        for (int index = 0; index < elements.size(); index++) {
            String elementLocation = JsonObjectReader.getElementLocation(location, index);
            Object element = elements.get(index);

            if (element instanceof String id) {
                mounts.add(of(context.resolve(WeaponType.KIND, id, elementLocation)));

                continue;
            }

            JsonObjectReader mount = JsonObjectReader.of(element, elementLocation);

            for (Object name : mount.getNames()) {
                if (!FIELDS.contains(String.valueOf(name))) {
                    throw Exceptions.newIOException("{0}: unknown field.", mount.getLocation(String.valueOf(name)));
                }
            }

            WeaponType weapon = context.resolve(WeaponType.KIND, mount.getText(WEAPON_FIELD), mount.getLocation(WEAPON_FIELD));
            Object targets = mount.get(TARGETS_FIELD);

            mounts.add(targets != null
                       ? of(weapon, TargetFilter.readJson(targets, mount.getLocation(TARGETS_FIELD), context))
                       : of(weapon));
        }

        return List.copyOf(mounts);
    }


    private final @NotNull WeaponType weapon;
    private final @Nullable TargetFilter targets;

    private WeaponMount(@NotNull WeaponType weapon, @Nullable TargetFilter targets) {
        this.weapon  = weapon;
        this.targets = targets;
    }

    /**
     * @return the weapon type
     */
    public @NotNull WeaponType getWeapon() {
        return this.weapon;
    }

    /**
     * @return the filter of the mount, or {@code null} if the mount fires at every target of its weapon
     */
    public @Nullable TargetFilter getTargets() {
        return this.targets;
    }

    /**
     * @return the weapon and the filter, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.targets != null ? this.weapon + " (" + this.targets + ")" : this.weapon.toString();
    }
}
