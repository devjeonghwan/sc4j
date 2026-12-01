package org.fogofwarlabs.sc4j.engine.content.value;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the cost per level of a {@link LevelCost}: one curve per resource kind, nothing of a kind without a curve.
 */
final class LevelCostTest {
    private static final @NotNull ResourceKind GOLD = new ResourceKind(ContentId.of("test", "gold"));
    private static final @NotNull ResourceKind WOOD = new ResourceKind(ContentId.of("test", "wood"));
    private static final @NotNull ResourceKind STONE = new ResourceKind(ContentId.of("test", "stone"));

    @Test
    void get_amount_should_read_the_curve_of_the_kind_at_the_level() {
        LevelCost cost = new LevelCost.Builder().set(GOLD, LevelCurve.linear(100, 50)).set(WOOD, LevelCurve.table(20, 40)).build();

        Assertions.assertEquals(2, cost.getCount());
        Assertions.assertSame(GOLD, cost.getKind(0));
        Assertions.assertEquals(100, cost.getAmount(GOLD, 1));
        Assertions.assertEquals(200, cost.getAmount(GOLD, 3));
        Assertions.assertEquals(40, cost.getAmount(WOOD, 2));
        Assertions.assertEquals(0, cost.getAmount(STONE, 2));
        Assertions.assertEquals(0, LevelCost.NONE.getAmount(GOLD, 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new LevelCost.Builder().set(GOLD, LevelCurve.ZERO).set(GOLD, LevelCurve.ZERO));
    }
}
