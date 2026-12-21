package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the fields of one condition or action object of the engine map format, passed to a {@link JsonConditionWriter} or
 * {@link JsonActionWriter}; the counterpart of {@link JsonTriggerFields}. Besides raw values ({@link #set}) it writes the shared operand forms
 * that {@link JsonTriggerFields} reads: players, content types by content id, regions by the name of a location of the map, comparisons and
 * the unit filter of the unit conditions and actions.
 */
public final class JsonTriggerFieldWriter {
    /**
     * The value of a player operand that names the player whose triggers run.
     */
    private static final @NotNull String CURRENT_PLAYER = "current";

    private final @NotNull String location;
    private final @NotNull List<@NotNull RectangleRegion> locations;

    private final @NotNull Map<@NotNull String, @Nullable Object> object;

    /**
     * Creates a {@link JsonTriggerFieldWriter} instance without fields.
     *
     * @param location  the location of the condition or action object, for diagnostics
     * @param locations the named locations of the map
     */
    public JsonTriggerFieldWriter(@NotNull String location, @NotNull List<@NotNull RectangleRegion> locations) {
        this.location  = location;
        this.locations = locations;

        this.object = new LinkedHashMap<>();
    }

    /**
     * @return the written fields in the order they were first set, the values in the forms of {@link org.fogofwarlabs.sc4j.base.json.JsonWriterUtils}
     */
    @NotNull Map<@NotNull String, @Nullable Object> getObject() {
        return this.object;
    }


    /**
     * Sets a raw field, replacing a previous value of the field.
     *
     * @param field the field name
     * @param value a value {@link org.fogofwarlabs.sc4j.base.json.JsonWriterUtils#write} writes
     */
    public void set(@NotNull String field, @Nullable Object value) {
        this.object.put(field, value);
    }

    /**
     * Writes a player operand: {@code "current"} for the player whose triggers run, or the slot index.
     *
     * @param field  the field name, such as {@code "player"}
     * @param player the player selector
     */
    public void setPlayer(@NotNull String field, @NotNull PlayerSelector player) {
        this.object.put(field, player.isCurrent() ? CURRENT_PLAYER : player.getSlotIndex());
    }

    /**
     * Writes a content type operand by its content id.
     *
     * @param field the field name, such as {@code "unitType"}
     * @param type  the type, or {@code null} to write no field
     */
    public void setType(@NotNull String field, @Nullable ContentType type) {
        if (type != null) {
            this.object.put(field, type.getId().toString());
        }
    }

    /**
     * Writes a region operand by the name of a location of the map.
     *
     * @param field  the field name, such as {@code "location"}
     * @param region the region, or {@code null} to write no field
     * @throws IOException if the region is not a location of the map
     */
    public void setRegion(@NotNull String field, @Nullable WorldRegion region) throws IOException {
        if (region == null) {
            return;
        }

        for (RectangleRegion location : this.locations) {
            if (location == region) {
                this.object.put(field, location.getName());

                return;
            }
        }

        throw Exceptions.newIOException("{0}.{1}: the region {2} is not a location of the map.", this.location, field, region);
    }

    /**
     * Writes a comparison operand by name.
     *
     * @param field      the field name, such as {@code "comparison"}
     * @param comparison the comparison
     */
    public void setComparison(@NotNull String field, @NotNull Comparison comparison) {
        this.object.put(field, comparison.getMapName());
    }

    /**
     * Writes a number operand.
     *
     * @param field the field name, such as {@code "amount"}
     * @param value the number
     */
    public void setInt(@NotNull String field, int value) {
        this.object.put(field, value);
    }

    /**
     * Writes a text operand.
     *
     * @param field the field name, such as {@code "text"}
     * @param value the text
     */
    public void setText(@NotNull String field, @NotNull String value) {
        this.object.put(field, value);
    }

    /**
     * Writes the unit filter of the unit conditions and actions: {@code player}, and {@code unitType}, {@code unitTag} (the content id of a
     * {@link UnitTag}) and {@code location} where the filter has them.
     *
     * @param units the unit filter
     * @throws IOException if the filter's region is not a location of the map
     */
    public void setUnitFilter(@NotNull TriggerUnitFilter units) throws IOException {
        this.setPlayer("player", units.getPlayer());
        this.setType("unitType", units.getUnitType());
        this.setType("unitTag", units.getUnitTag());
        this.setRegion("location", units.getRegion());
    }
}
