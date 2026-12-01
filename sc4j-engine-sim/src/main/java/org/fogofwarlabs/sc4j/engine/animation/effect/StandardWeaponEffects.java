package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fires the weapons of animated units at the target unit of their order, the engine default {@link WeaponEffects}: a weapon whose type names a
 * projectile launches it through the projectile system ({@link ProjectileSystem#launch}), any other weapon hits at once through the combat
 * system ({@link CombatSystem#dealWeaponDamage}). The weapon is the one of the unit's mount ({@link CombatSystem#getWeapon}); the combat system's
 * cooldown and range rules are not checked, since the animation decides when the weapon fires. An animated entity that is no unit, a unit
 * without the mount or without a target unit, and a game without combat or order system fire nothing.
 */
public final class StandardWeaponEffects implements WeaponEffects {
    private @Nullable CombatSystem combat;
    private @Nullable OrderSystem orders;
    private @Nullable ProjectileSystem projectiles;
    private @Nullable TypeTable<WeaponType> weapons;

    /**
     * Creates a {@link StandardWeaponEffects} instance; it fires nothing until it is attached.
     */
    public StandardWeaponEffects() {
        this.combat      = null;
        this.orders      = null;
        this.projectiles = null;
        this.weapons     = null;
    }


    /**
     * Resolves what the service uses from the game. The animation system calls it once, when it is attached.
     * <p>
     * Takes the combat, order and projectile systems if the game has them, and the weapon type table.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.combat      = game.findSystem(CombatSystem.KEY);
        this.orders      = game.findSystem(OrderSystem.KEY);
        this.projectiles = game.findSystem(ProjectileSystem.KEY);
        this.weapons     = game.getContent().getTable(WeaponType.KIND);
    }

    /**
     * Fires a weapon of the unit an animated entity shows.
     * <p>
     * Launches the weapon's projectile at the unit's order target, or hits the target at once, as the class description says.
     *
     * @param animated   the animated entity
     * @param mountIndex the index of the weapon mount among the unit's mounts ({@code UnitProperties.WEAPONS}), {@code 0} for its first mount
     */
    @Override
    public void fireWeapon(@NotNull Animated animated, int mountIndex) {
        CombatSystem attachedCombat = this.combat;
        OrderSystem attachedOrders = this.orders;
        TypeTable<WeaponType> weaponTypes = this.weapons;

        if (!(animated.getEntity() instanceof Unit unit) || attachedCombat == null || attachedOrders == null || weaponTypes == null ||
            mountIndex >= attachedCombat.getMountCount(unit)) {
            return;
        }

        WeaponType weapon = attachedCombat.getWeapon(unit, mountIndex);
        Unit target = attachedOrders.getOrderTargetUnit(unit);

        if (weapon == null || target == null) {
            return;
        }

        ProjectileSystem attachedProjectiles = this.projectiles;

        if (attachedProjectiles != null && weaponTypes.get(WeaponProperties.PROJECTILE, weapon) != null) {
            attachedProjectiles.launch(weapon, unit, target);
        } else {
            attachedCombat.dealWeaponDamage(weapon, unit, target);
        }
    }
}
