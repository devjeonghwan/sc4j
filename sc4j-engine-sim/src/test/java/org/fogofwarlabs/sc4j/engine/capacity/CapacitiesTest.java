package org.fogofwarlabs.sc4j.engine.capacity;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the capacity keys and capacities: range checks, the order of set values and combining capacities.
 */
final class CapacitiesTest {
    private static final @NotNull CapacityKey ORDERS = new CapacityKey("orders", 100);
    private static final @NotNull CapacityKey PATHS = new CapacityKey("paths");

    @Test
    void set_should_accept_values_from_zero_up_to_the_maximum() {
        Capacities capacities = new Capacities.Builder().set(ORDERS, 100).set(PATHS, Integer.MAX_VALUE).build();
        CapacityKey units = Unit.KIND.getCapacityKey();

        Assertions.assertEquals(100, capacities.get(ORDERS));
        Assertions.assertEquals(Integer.MAX_VALUE, capacities.get(PATHS));
        Assertions.assertEquals(0, new Capacities.Builder().set(ORDERS, 0).build().get(ORDERS));
        Assertions.assertEquals(EntityRef.MAXIMUM_SLOT_INDEX, units.getMaximum());
        Assertions.assertEquals(EntityRef.MAXIMUM_SLOT_INDEX, new Capacities.Builder().set(units, EntityRef.MAXIMUM_SLOT_INDEX).build().get(units));
    }

    @Test
    void set_should_reject_a_negative_value_and_a_value_above_the_maximum() {
        CapacityKey units = Unit.KIND.getCapacityKey();

        Assertions.assertThrows(IllegalArgumentException.class, () -> new Capacities.Builder().set(ORDERS, 101));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new Capacities.Builder().set(ORDERS, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new Capacities.Builder().set(PATHS, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new Capacities.Builder().set(units, EntityRef.MAXIMUM_SLOT_INDEX + 1));
    }

    @Test
    void capacity_key_should_reject_an_invalid_name_and_a_negative_maximum() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new CapacityKey("queued orders"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new CapacityKey(""));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new CapacityKey("orders", -1));
        Assertions.assertEquals("unit.queue-2", new CapacityKey("unit.queue-2").getName());
    }

    @Test
    void build_should_keep_the_order_a_key_was_first_set_in() {
        Capacities capacities = new Capacities.Builder().set(PATHS, 3).set(ORDERS, 5).set(PATHS, 7).build();

        Assertions.assertEquals(2, capacities.getCount());
        Assertions.assertSame(PATHS, capacities.getKey(0));
        Assertions.assertEquals(7, capacities.getValue(0));
        Assertions.assertSame(ORDERS, capacities.getKey(1));
        Assertions.assertEquals(5, capacities.getValue(1));
        Assertions.assertNotEquals(new Capacities.Builder().set(ORDERS, 5).set(PATHS, 7).build(), capacities);
        Assertions.assertEquals(new Capacities.Builder().set(PATHS, 7).set(ORDERS, 5).build(), capacities);
    }

    @Test
    void get_should_return_zero_for_a_capacity_that_is_not_set() {
        Capacities capacities = new Capacities.Builder().set(ORDERS, 5).build();

        Assertions.assertEquals(0, capacities.get(PATHS));
        Assertions.assertFalse(capacities.contains(PATHS));
        Assertions.assertTrue(capacities.contains(ORDERS));
        Assertions.assertEquals(0, Capacities.EMPTY.getCount());
        Assertions.assertEquals(0, Capacities.EMPTY.get(ORDERS));
    }

    @Test
    void with_should_replace_the_values_of_the_overrides_and_keep_the_others() {
        Capacities base = new Capacities.Builder().set(ORDERS, 5).set(PATHS, 7).build();
        Capacities overrides = new Capacities.Builder().set(PATHS, 9).build();
        Capacities combined = base.with(overrides);

        Assertions.assertEquals(5, combined.get(ORDERS));
        Assertions.assertEquals(9, combined.get(PATHS));
        Assertions.assertSame(ORDERS, combined.getKey(0));
        Assertions.assertSame(base, base.with(Capacities.EMPTY));
        Assertions.assertEquals(7, base.get(PATHS), "with leaves the base unchanged");
    }
}
