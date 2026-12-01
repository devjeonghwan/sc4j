package org.fogofwarlabs.sc4j.engine.content.modifier;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Adds the damage bonus of a weapon type once per level of the weapon's own upgrade, both read from the weapon type
 * table: {@code value + level(upgrade) * damageBonus}. A weapon without an upgrade keeps its value. Meant for
 * {@link Stat#WEAPON_DAMAGE}.
 */
public final class WeaponDamageUpgradeModifier implements StatModifier {
    /**
     * Creates a {@link WeaponDamageUpgradeModifier} instance.
     */
    public WeaponDamageUpgradeModifier() {
        // The modifier reads everything from the tables.
    }

    /**
     * Applies this modifier to a value.
     *
     * @param content    the content of the game
     * @param player     the owner
     * @param unitType   the unit type, or {@code null} for a weapon stat without a unit
     * @param weaponType the weapon type for a weapon stat, otherwise {@code null}
     * @param value      the value before this modifier
     * @return the value after this modifier
     */
    @Override
    public int apply(@NotNull GameContent content, @NotNull Player player, @Nullable UnitType unitType, @Nullable WeaponType weaponType, int value) {
        if (weaponType == null) {
            return value;
        }

        TypeTable<WeaponType> weapons = content.getTable(WeaponType.KIND);
        UpgradeType upgrade = weapons.get(WeaponProperties.UPGRADE, weaponType);

        if (upgrade == null) {
            return value;
        }

        int level = content.getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, player, upgrade);

        return value + level * weapons.get(WeaponProperties.DAMAGE_BONUS, weaponType);
    }
}
