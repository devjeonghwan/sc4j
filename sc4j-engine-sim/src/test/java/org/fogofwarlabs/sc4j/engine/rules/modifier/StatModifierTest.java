package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UpgradeProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the engine stat modifiers and their application in registration order.
 */
final class StatModifierTest {
    private static final @NotNull Player OWNER = new Player(1);
    private static final @NotNull Player OTHER = new Player(0);
    private static final int BASE_ARMOR = 1;
    private static final int BASE_DAMAGE = 6;
    private static final int DAMAGE_BONUS = 2;
    private static final int SIGHT_BONUS = 64;
    private static final int DOUBLING = 2;
    private static final int MAXIMUM_LEVEL = 3;
    private static final int BLADES_LEVEL = 3;
    private static final int SPEED_BONUS = 5;
    private static final int HIT_POINT_BONUS = 10;

    private static int applyUnitStat(@NotNull GameContent content, @NotNull Stat<UnitType> stat, @NotNull Player player, @NotNull UnitType type,
                                     int value) {
        return applyStat(content, stat, player, type, type, value);
    }

    private static <S extends ContentType> int applyStat(@NotNull GameContent content, @NotNull Stat<S> stat, @NotNull Player player,
                                                         @NotNull S subject, @NotNull UnitType unitType, int value) {
        return content.getDefinition().getRules().apply(stat, new StatQuery<S>(content).set(player, subject, unitType, null), value);
    }


    private final @NotNull UpgradeType plating;
    private final @NotNull UpgradeType blades;
    private final @NotNull TechType optics;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType scout;
    private final @NotNull WeaponType sword;
    private final @NotNull ContentRegistry registry;

    StatModifierTest() {
        this.plating  = new UpgradeType(ContentId.of("test", "plating"));
        this.blades   = new UpgradeType(ContentId.of("test", "blades"));
        this.optics   = new TechType(ContentId.of("test", "optics"));
        this.soldier  = new UnitType(ContentId.of("test", "soldier"));
        this.scout    = new UnitType(ContentId.of("test", "scout"));
        this.sword    = new WeaponType(ContentId.of("test", "sword"));
        this.registry = new ContentRegistry();

        this.registry.register(this.plating, new TypeDefinition.Builder<>(UpgradeType.KIND).set(UpgradeProperties.MAXIMUM_LEVEL, MAXIMUM_LEVEL)
                                                                                           .build());
        this.registry.register(this.blades, new TypeDefinition.Builder<>(UpgradeType.KIND).set(UpgradeProperties.MAXIMUM_LEVEL, MAXIMUM_LEVEL)
                                                                                          .build());
        this.registry.register(this.optics);
        this.registry.register(this.sword, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, BASE_DAMAGE)
                                                                                        .build());
        this.registry.register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.ARMOR, BASE_ARMOR)
                                                                                        .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.sword))).build());
        this.registry.register(this.scout);
    }

    @Test
    void upgrade_modifiers_read_the_levels_of_the_owner() {
        this.registry.addModifier(Stat.ARMOR, new UpgradeLevelModifier<>(this.plating, 1, this.soldier));
        this.registry.addModifier(Stat.WEAPON_DAMAGE, new UpgradeLevelModifier<>(this.blades, DAMAGE_BONUS, this.sword));

        GameContent content = GameContent.create(this.registry.build(), 2);

        content.getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, OWNER, this.plating, 2);
        content.getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, OWNER, this.blades, BLADES_LEVEL);

        Assertions.assertEquals(BASE_ARMOR + 2, applyUnitStat(content, Stat.ARMOR, OWNER, this.soldier, BASE_ARMOR));
        Assertions.assertEquals(BASE_ARMOR, applyUnitStat(content, Stat.ARMOR, OTHER, this.soldier, BASE_ARMOR));
        Assertions.assertEquals(BASE_DAMAGE + BLADES_LEVEL * DAMAGE_BONUS,
                                applyStat(content, Stat.WEAPON_DAMAGE, OWNER, this.sword, this.soldier, BASE_DAMAGE));
        Assertions.assertEquals(0, applyUnitStat(content, Stat.ARMOR, OWNER, this.scout, 0));
    }

    @Test
    void modifiers_of_a_stat_apply_in_registration_order() {
        this.registry.addModifier(Stat.SIGHT_RANGE, new TechResearchedModifier<>(this.optics, SIGHT_BONUS, this.scout));
        this.registry.addModifier(Stat.SIGHT_RANGE, (query, value) -> value * DOUBLING);

        GameContent content = GameContent.create(this.registry.build(), 2);

        Assertions.assertEquals(2 * DOUBLING, applyUnitStat(content, Stat.SIGHT_RANGE, OWNER, this.scout, 2));

        content.getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_RESEARCHED, OWNER, this.optics, true);

        Assertions.assertEquals((2 + SIGHT_BONUS) * DOUBLING, applyUnitStat(content, Stat.SIGHT_RANGE, OWNER, this.scout, 2));
        Assertions.assertEquals(2 * DOUBLING, applyUnitStat(content, Stat.SIGHT_RANGE, OWNER, this.soldier, 2));
    }

    @Test
    void modifiers_belong_to_the_built_definition_and_serve_every_game() {
        StatModifier<UnitType> bonus = (query, value) -> value + SIGHT_BONUS;

        this.registry.addModifier(Stat.SIGHT_RANGE, bonus);

        ContentDefinition definition = this.registry.build();

        Assertions.assertEquals(List.of(bonus), definition.getRules().getModifiers(Stat.SIGHT_RANGE));
        Assertions.assertEquals(List.of(), definition.getRules().getModifiers(Stat.ARMOR));
        Assertions.assertEquals(2 + SIGHT_BONUS, applyUnitStat(GameContent.create(definition, 2), Stat.SIGHT_RANGE, OWNER, this.scout, 2));
        Assertions.assertEquals(2 + SIGHT_BONUS, applyUnitStat(GameContent.create(definition, 2), Stat.SIGHT_RANGE, OTHER, this.scout, 2));
        Assertions.assertThrows(IllegalStateException.class, () -> this.registry.addModifier(Stat.SIGHT_RANGE, (query, value) -> value));
    }

    @Test
    void upgrade_level_modifier_applies_to_selected_unit_types() {
        this.registry.addModifier(Stat.TOP_SPEED, new UpgradeLevelModifier<>(this.plating, SPEED_BONUS, this.scout));
        this.registry.addModifier(Stat.HIT_POINTS, new UpgradeLevelModifier<>(this.plating, HIT_POINT_BONUS));

        GameContent content = GameContent.create(this.registry.build(), 2);

        content.getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, OWNER, this.plating, 1);

        Assertions.assertEquals(SPEED_BONUS, applyUnitStat(content, Stat.TOP_SPEED, OWNER, this.scout, 0));
        Assertions.assertEquals(0, applyUnitStat(content, Stat.TOP_SPEED, OWNER, this.soldier, 0));
        Assertions.assertEquals(HIT_POINT_BONUS, applyUnitStat(content, Stat.HIT_POINTS, OWNER, this.soldier, 0));
    }
}
