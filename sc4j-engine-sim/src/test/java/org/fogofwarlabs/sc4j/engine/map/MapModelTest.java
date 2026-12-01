package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine map model: copied start locations and preplaced units, and the typed map data.
 */
final class MapModelTest {
    private static final @NotNull MapDataKey<String> TRIGGERS = MapDataKey.of("test:triggers", String.class);
    private static final @NotNull MapDataKey<Integer> MISSING = MapDataKey.of("test:missing", Integer.class);

    @Test
    void map_model_keeps_copies_and_the_map_data() {
        SquareGridTopology tiles = new SquareGridTopology(32, 4, 4);
        TerrainGrid terrain = new TerrainGrid(tiles, tiles.subdivide(4));
        UnitType peasant = new UnitType(ContentId.of("test", "peasant"));
        MapModel.Builder builder = new MapModel.Builder("grassland", terrain).addStartLocation(new StartLocation(0, 48, 48))
                                                                            .addStartLocation(new StartLocation(1, 80, 80))
                                                                            .addPreplacedUnit(new PreplacedUnit(peasant, 0, 56, 48))
                                                                            .set(TRIGGERS, "triggers");
        MapModel model = builder.build();

        builder.addStartLocation(new StartLocation(2, 16, 16));
        builder.addPreplacedUnit(new PreplacedUnit(peasant, 1, 80, 80));
        builder.set(TRIGGERS, "changed");

        Assertions.assertSame(terrain, model.getTerrain());
        Assertions.assertSame(tiles, model.getTopology());
        Assertions.assertEquals("grassland", model.getName());
        Assertions.assertEquals(2, model.getStartLocations().size());
        Assertions.assertEquals(1, model.getStartLocations().get(1).getSlotIndex());
        Assertions.assertSame(model.getStartLocations().get(1), model.findStartLocation(1));
        Assertions.assertNull(model.findStartLocation(2));
        Assertions.assertEquals(1, model.getPreplacedUnits().size());
        Assertions.assertSame(peasant, model.getPreplacedUnits().get(0).getType());
        Assertions.assertTrue(model.getContentSettings().isEmpty());
        Assertions.assertEquals("triggers", model.get(TRIGGERS));
        Assertions.assertNull(model.find(MISSING));
        Assertions.assertThrows(IllegalStateException.class, () -> model.get(MISSING));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> model.getStartLocations().clear());
    }
}
