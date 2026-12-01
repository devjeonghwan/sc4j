package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.map.MapDataKey;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerArea;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerDefinition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the data of the engine map format beyond the engine map model, the map's extension under {@link #KEY}: the name of the tileset graphics,
 * the tile codes of the terrain, the slot of the neutral player that owns the resources, the named locations and the triggers of the standard
 * trigger system.
 */
public final class StandardMapData {
    /**
     * The key of the data of the engine map format in a map ({@link org.fogofwarlabs.sc4j.engine.map.MapModel#find}).
     */
    public static final @NotNull MapDataKey<StandardMapData> KEY = MapDataKey.of("sc4j:standard-map-data", StandardMapData.class);

    private final @NotNull String tilesetName;
    private final @NotNull TileCodeGrid tileCodes;
    private final int neutralSlotIndex;
    private final @NotNull List<@NotNull TriggerArea> locations;
    private final @NotNull List<@NotNull TriggerDefinition> triggers;

    /**
     * Creates a {@link StandardMapData} instance.
     *
     * @param tilesetName      the name of the tileset graphics, which the mod's data pack resolves
     * @param tileCodes        the tile code of every tile
     * @param neutralSlotIndex the player slot of the neutral player, at least {@code 0}
     * @param locations        the named locations in map order, copied
     * @param triggers         the triggers in map order, copied
     */
    public StandardMapData(@NotNull String tilesetName, @NotNull TileCodeGrid tileCodes, int neutralSlotIndex,
                           @NotNull List<@NotNull TriggerArea> locations, @NotNull List<@NotNull TriggerDefinition> triggers) {
        this.tilesetName      = tilesetName;
        this.tileCodes        = tileCodes;
        this.neutralSlotIndex = neutralSlotIndex;
        this.locations        = List.copyOf(locations);
        this.triggers         = List.copyOf(triggers);
    }

    /**
     * @return the name of the tileset graphics, which the mod's data pack resolves
     */
    public @NotNull String getTilesetName() {
        return this.tilesetName;
    }

    /**
     * @return the tile code of every tile, the codes of the map's terrain rows
     */
    public @NotNull TileCodeGrid getTileCodes() {
        return this.tileCodes;
    }

    /**
     * @return the player slot of the neutral player that owns the resource containers
     */
    public int getNeutralSlotIndex() {
        return this.neutralSlotIndex;
    }

    /**
     * @return the named locations in map order, unmodifiable
     */
    public @NotNull List<@NotNull TriggerArea> getLocations() {
        return this.locations;
    }

    /**
     * @return the triggers in map order, unmodifiable
     */
    public @NotNull List<@NotNull TriggerDefinition> getTriggers() {
        return this.triggers;
    }


    /**
     * Finds a named location.
     *
     * @param name the location name
     * @return the location, or {@code null} if the map has none of the name
     */
    public @Nullable TriggerArea findLocation(@NotNull String name) {
        for (TriggerArea location : this.locations) {
            if (location.getName().equals(name)) {
                return location;
            }
        }

        return null;
    }
}
