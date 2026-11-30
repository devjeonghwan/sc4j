package org.fogofwarlabs.sc4j.engine.content.registry;

import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitDefinition;
import org.fogofwarlabs.sc4j.engine.content.modifier.ArmorUpgradeModifier;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the registration of content and its freeze into a {@link ContentDefinition}.
 */
final class ContentRegistryTest {
    private static final @NotNull ColumnKey<IntColumn> GROUP = ColumnKey.ofInt("group", 0, ColumnReset.KEEP);
    private static final int SOLDIER_HIT_POINTS = 40;
    private static final int ARCHER_HIT_POINTS = 30;

    @Test
    void engine_stats_come_first_in_every_content() {
        ContentRegistry first = new ContentRegistry();
        ContentRegistry second = new ContentRegistry();
        Stat modStat = first.getStats().register(new Stat(ContentId.of("test", "mod-stat")));

        Assertions.assertEquals(Stat.getEngineStats(), second.getStats().getTypes());
        Assertions.assertEquals(Stat.getEngineStats().size(), first.getStats().indexOf(modStat));

        first.addModifier(modStat, new ArmorUpgradeModifier(1));

        Assertions.assertEquals(1, first.build().getModifiers(modStat).length);
        Assertions.assertEquals(0, first.build().getModifiers(Stat.ARMOR).length);
    }

    @Test
    void one_identity_has_the_index_of_each_definition_that_registers_it() {
        UnitType soldier = new UnitType(ContentId.of("test", "soldier"));
        UnitType archer = new UnitType(ContentId.of("test", "archer"));
        ContentRegistry first = new ContentRegistry();
        ContentRegistry second = new ContentRegistry();

        first.getUnitTypes().register(soldier, new UnitDefinition.Builder().setHitPoints(SOLDIER_HIT_POINTS).build());
        first.getUnitTypes().register(archer, new UnitDefinition.Builder().setHitPoints(ARCHER_HIT_POINTS).build());
        second.getUnitTypes().register(archer, new UnitDefinition.Builder().setHitPoints(ARCHER_HIT_POINTS).build());
        second.getUnitTypes().register(soldier, new UnitDefinition.Builder().setHitPoints(SOLDIER_HIT_POINTS).build());

        ContentDefinition firstDefinition = first.build();
        ContentDefinition secondDefinition = second.build();
        GameContent firstContent = GameContent.create(firstDefinition, 1);
        GameContent secondContent = GameContent.create(secondDefinition, 1);

        Assertions.assertEquals(0, firstDefinition.getUnitTypes().getTypes().indexOf(soldier));
        Assertions.assertEquals(1, secondDefinition.getUnitTypes().getTypes().indexOf(soldier));
        Assertions.assertEquals(1, firstDefinition.requireIndex(archer));
        Assertions.assertEquals(0, secondDefinition.requireIndex(archer));
        Assertions.assertSame(soldier, secondDefinition.getTypes(UnitType.class).get(ContentId.of("test", "soldier")));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, firstContent.getUnitTypes().getHitPoints(soldier));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, secondContent.getUnitTypes().getHitPoints(soldier));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, firstContent.getUnitTypes().getHitPoints(0));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, secondContent.getUnitTypes().getHitPoints(1));
        Assertions.assertEquals(1, secondContent.getUnitTypes().indexOf(soldier));
        Assertions.assertThrows(IllegalArgumentException.class, () -> firstDefinition.getTypes(Faction.class).get(ContentId.of("test", "soldier")));
    }

    @Test
    void build_should_freeze_every_registry_and_close_the_registration() {
        ContentRegistry registry = new ContentRegistry();

        registry.getUnitTypes().register(new UnitType(ContentId.of("test", "soldier")), new UnitDefinition.Builder().build());

        ContentDefinition definition = registry.build();

        Assertions.assertSame(definition, registry.build());
        Assertions.assertEquals(1, definition.getUnitTypes().getCount());
        Assertions.assertTrue(definition.getUnitTypes().getTypes().isFrozen());
        Assertions.assertTrue(definition.getStats().isFrozen());
        Assertions.assertThrows(IllegalStateException.class, registry::getUnitTypes);
        Assertions.assertThrows(IllegalStateException.class, () -> registry.setAnimations(AnimationLibrary.EMPTY));
    }

    @Test
    void add_column_and_modifier_should_reject_invalid_registrations() {
        ContentRegistry registry = new ContentRegistry();

        registry.addColumn(TableKind.UNIT, GROUP, column -> column.set(0, 1));
        registry.addColumn(TableKind.WEAPON, GROUP, column -> column.set(0, 1));

        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.addColumn(TableKind.UNIT, GROUP, column -> column.set(0, 1)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.addModifier(new Stat(ContentId.of("test", "unregistered")), new ArmorUpgradeModifier(1)));
        Assertions.assertEquals(1, registry.build().getColumns(TableKind.WEAPON).size());
    }
}
