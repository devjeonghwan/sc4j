package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.content.table.ContentSettings;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.MapLoader;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.PreplacedUnit;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.trigger.ActionRecord;
import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.ConditionRecord;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerActionUtils;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerConditionUtils;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerSystem;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerUtils;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerArea;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerDefinition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads maps of the engine map format, a JSON file, into the engine map model with {@link StandardMapData} as its extension
 * ({@link StandardMapData#KEY}): the engine default {@link MapLoader}. A mod creates it over a content schema, its built content or its open
 * content registry with the types the map may name; the map names types by their content ids ({@code namespace:name}, for example
 * {@code "demo:gold-mine"}) and properties by their names.
 * {@snippet :
 * MapModel map = new JsonMapLoader(definition.getContent()).load(file);
 *}
 * <p>
 * The file is one object (format {@value #FORMAT}, version {@value #VERSION}); every field name outside this list is an error:
 * <ul>
 * <li>{@code format}, {@code version}: the format name and version.</li> <li>{@code name}, {@code tileset}: the map name and the name of its tileset
 * graphics.</li> <li>{@code grid}: the map's topology, an object with {@code shape} ({@code "square"} or {@code "isometric"}), {@code cellWidth} and
 * {@code cellHeight} (world units; equal for square cells, even for diamonds), {@code columns}, {@code rows} and {@code walkDivisions}, the walk
 * cells along each side of a tile ({@link SquareGridTopology#subdivide}, {@link IsometricGridTopology#subdivide}).</li> <li>{@code terrain}:
 * {@code legend}, an object from one-character tile codes to {@code passable} (an array of the movement layers whose units pass the tile, such as
 * {@code ["sc4j:ground"]}; default none), {@code buildable} (default {@code false}) and {@code elevation} ({@code 0} up to
 * {@value TerrainLayer#MAXIMUM_VALUE}, default {@code 0}); and {@code rows}, one string of {@code columns} codes per grid row, the first row first.
 * Every walk cell of a tile gets the tile's passability and elevation; the codes are kept as the map data's {@link StandardMapData#getTileCodes()},
 * which a {@link org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend} gives pictures.</li> <li>{@code neutralSlot}: the player slot
 * that owns the resources.</li>
 * <li>{@code startLocations}: objects with {@code slot}, {@code x}, {@code y}.</li> <li>{@code units}: preplaced units, objects with {@code type},
 * {@code slot}, {@code x}, {@code y}.</li> <li>{@code resources}: resource containers, objects with {@code type}, {@code kind}, {@code amount},
 * {@code x}, {@code y}, preplaced units of the neutral slot that come before the {@code units}.</li> <li>{@code locations}: objects with
 * {@code name}, {@code left}, {@code top}, {@code right}, {@code bottom} (world units, inclusive).</li> <li>{@code victory}:
 * {@code "annihilation"}, {@code "elimination"} or {@code "none"} (default): the triggers of {@link StandardTriggerUtils} that come before the
 * map's own.</li> <li>{@code content}: optional content settings, an object from kind names to objects from type ids to objects from property
 * names to values, like the content file of a pack ({@link org.fogofwarlabs.sc4j.engine.pack.PackContentReader}): each value replaces the initial
 * value of the property of the type in every game of the map.</li> <li>{@code playerContent}: optional per-player settings, objects with
 * {@code slot} and, like {@code content}, kind names to type ids to per-player property names to values, such as
 * {@code "units": {"demo:pikeward": {"available": false}}}.</li> <li>{@code triggers}: objects with {@code players} ({@code "all"} or an array
 * of slots), {@code repeating} (default {@code false}), {@code conditions} and {@code actions}. A condition or action names its {@code type}
 * (a name of {@link StandardTriggerConditionUtils#findType} or {@link StandardTriggerActionUtils#findType}) and its operands: {@code player} and
 * {@code targetPlayer} ({@code "current"}, the default, or a slot), {@code unitType}, {@code unitTag} (the content id of a {@link UnitTag}, such
 * as {@code "sc4j:structure"}), {@code location} (a location name), {@code resourceKind}, {@code comparison} (a name of {@link Comparison}:
 * {@code "at-least"}, the default, {@code "at-most"} or {@code "exactly"}), {@code amount}, {@code timer} and {@code text}.</li>
 * </ul>
 * Positions are world units and must lie in a cell of the map.
 * <p>
 * Every violation of the format is an {@link IOException} whose message names the file and the field path.
 */
public final class JsonMapLoader implements MapLoader {
    /**
     * The format name of the engine map format.
     */
    public static final @NotNull String FORMAT = "sc4j-map";
    /**
     * The version of the engine map format this loader reads.
     */
    public static final int VERSION = 1;

    /**
     * The field names a map object may have.
     */
    private static final @NotNull Set<@NotNull String> MAP_FIELDS = Set.of("format", "version", "name", "tileset", "grid", "terrain", "neutralSlot",
                                                                           "startLocations", "units", "resources", "locations", "victory",
                                                                           "triggers", "content", "playerContent");
    /**
     * The field names of the grid object.
     */
    private static final @NotNull Set<@NotNull String> GRID_FIELDS = Set.of("shape", "cellWidth", "cellHeight", "columns", "rows", "walkDivisions");
    /**
     * The grid shape of square cells.
     */
    private static final @NotNull String SQUARE_SHAPE = "square";
    /**
     * The grid shape of diamond cells.
     */
    private static final @NotNull String ISOMETRIC_SHAPE = "isometric";
    /**
     * The slot of a type setting, which holds for every player.
     */
    private static final int NO_SLOT = -1;
    /**
     * The value of {@code players} that names every player that is not neutral.
     */
    private static final @NotNull String ALL_PLAYERS = "all";
    /**
     * The value of a player operand that names the player whose triggers run.
     */
    private static final @NotNull String CURRENT_PLAYER = "current";

    private final @NotNull ContentSchema schema;

    /**
     * Creates a {@link JsonMapLoader} instance over a content schema: the kinds and properties the content settings of a map may name, and the
     * types the map may name. A map read before the game definition is built (for example to list the maps of a menu) is read over the mod's
     * open content registry once the types are registered in it.
     *
     * @param schema the content schema, which also resolves the types
     */
    public JsonMapLoader(@NotNull ContentSchema schema) {
        this.schema = schema;
    }

    /**
     * Loads a map file.
     *
     * @param file the map file
     * @return the loaded map
     * @throws IOException if the file cannot be read or is not a map of the format
     */
    @Override
    public @NotNull MapModel load(@NotNull Path file) throws IOException {
        return this.read(Files.readAllBytes(file), file.toString());
    }

    /**
     * Reads a map from the contents of a map file.
     *
     * @param contents the file contents
     * @param location the file location, for diagnostics
     * @return the map
     * @throws IOException if the contents are not a map of the format
     */
    public @NotNull MapModel read(byte @NotNull [] contents, @NotNull String location) throws IOException {
        JsonObjectReader map = JsonObjectReader.parse(contents, location);

        for (Object name : map.getNames()) {
            if (!MAP_FIELDS.contains(String.valueOf(name))) {
                throw Exceptions.newIOException("{0}: unknown field.", map.getLocation(String.valueOf(name)));
            }
        }

        if (!FORMAT.equals(map.getText("format")) || map.getInt("version") != VERSION) {
            throw Exceptions.newIOException("{0}: not a map of format {1} version {2}.", location, FORMAT, VERSION);
        }

        TerrainGrid terrain = this.readTerrain(map);
        GridTopology topology = terrain.getTileGrid();
        int neutralSlot = requireSlot(map.getInt("neutralSlot"), map.getLocation("neutralSlot"));
        List<TriggerArea> locations = this.readLocations(map, topology);
        List<TriggerDefinition> triggers = new ArrayList<>(this.readVictory(map));
        List<?> elements = map.getArray("triggers");

        for (int index = 0; index < elements.size(); index++) {
            triggers.add(this.readTrigger(JsonObjectReader.of(elements.get(index), map.getLocation("triggers") + "[" + index + "]"), locations));
        }

        TileCodeGrid tileCodes = new TileCodeGrid(map.getObject("terrain").getTextList("rows"));
        StandardMapData data = new StandardMapData(map.getText("tileset"), tileCodes, neutralSlot, locations, triggers);
        MapModel.Builder builder = new MapModel.Builder(map.getText("name"), terrain).setContentSettings(this.readContentSettings(map))
                                                                                     .set(StandardMapData.KEY, data);

        this.readStartLocations(map, topology, builder);
        this.readResources(map, topology, neutralSlot, builder);
        this.readUnits(map, topology, builder);

        return builder.build();
    }

    private @NotNull TerrainGrid readTerrain(@NotNull JsonObjectReader map) throws IOException {
        JsonObjectReader grid = map.getObject("grid");

        for (Object name : grid.getNames()) {
            if (!GRID_FIELDS.contains(String.valueOf(name))) {
                throw Exceptions.newIOException("{0}: unknown field.", grid.getLocation(String.valueOf(name)));
            }
        }

        int columns = grid.getInt("columns");
        int rows = grid.getInt("rows");
        int walkDivisions = grid.getInt("walkDivisions");
        GridTopology tileGrid = readGrid(grid, columns, rows);
        GridTopology walkGrid;

        try {
            walkGrid = tileGrid instanceof SquareGridTopology squares ? squares.subdivide(walkDivisions)
                                                                      : ((IsometricGridTopology) tileGrid).subdivide(walkDivisions);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid walk divisions {1}.", grid.getLocation("walkDivisions"), walkDivisions);
        }

        JsonObjectReader terrainObject = map.getObject("terrain");
        JsonObjectReader legend = terrainObject.getObject("legend");
        List<String> codeRows = terrainObject.getTextList("rows");
        TerrainGrid terrain = new TerrainGrid(tileGrid, walkGrid);

        if (codeRows.size() != rows) {
            throw Exceptions.newIOException("{0}: {1} rows for {2} grid rows.", terrainObject.getLocation("rows"), codeRows.size(), rows);
        }

        for (int row = 0; row < rows; row++) {
            String codeRow = codeRows.get(row);
            String rowLocation = terrainObject.getLocation("rows") + "[" + row + "]";

            if (codeRow.length() != columns) {
                throw Exceptions.newIOException("{0}: {1} tiles for {2} grid columns.", rowLocation, codeRow.length(), columns);
            }

            for (int column = 0; column < columns; column++) {
                String code = String.valueOf(codeRow.charAt(column));

                if (!legend.has(code)) {
                    throw Exceptions.newIOException("{0}: the tile code {1} is not in the legend.", rowLocation, code);
                }

                this.readTile(legend.getObject(code), terrain, column, row, walkDivisions);
            }
        }

        return terrain;
    }

    /**
     * Creates the map's topology of the shape and the cell size of the grid object.
     */
    private static @NotNull GridTopology readGrid(@NotNull JsonObjectReader grid, int columns, int rows) throws IOException {
        String shape = grid.getText("shape");
        int cellWidth = grid.getInt("cellWidth");
        int cellHeight = grid.getInt("cellHeight");

        if (SQUARE_SHAPE.equals(shape) && cellWidth != cellHeight) {
            throw Exceptions.newIOException("{0}: a square cell of {1}x{2}.", grid.getLocation(), cellWidth, cellHeight);
        }

        if (!SQUARE_SHAPE.equals(shape) && !ISOMETRIC_SHAPE.equals(shape)) {
            throw Exceptions.newIOException("{0}: unknown grid shape {1}.", grid.getLocation("shape"), shape);
        }

        try {
            return SQUARE_SHAPE.equals(shape) ? new SquareGridTopology(cellWidth, columns, rows)
                                              : new IsometricGridTopology(cellWidth, cellHeight, columns, rows);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid cell size {1}x{2} or size {3}x{4}.", grid.getLocation(), cellWidth, cellHeight,
                                            columns, rows);
        }
    }

    /**
     * Sets a tile and its walk cells to the values of a legend entry.
     */
    private void readTile(@NotNull JsonObjectReader tile, @NotNull TerrainGrid terrain, int column, int row, int walkDivisions) throws IOException {
        int elevation = tile.getInt("elevation", 0);
        List<?> passable = tile.findArray("passable");
        List<MovementLayer> layers = new ArrayList<>();

        if (elevation < 0 || elevation > TerrainLayer.MAXIMUM_VALUE) {
            throw Exceptions.newIOException("{0}: elevation {1} outside 0 to {2}.", tile.getLocation("elevation"), elevation, TerrainLayer.MAXIMUM_VALUE);
        }

        if (passable != null) {
            for (int index = 0; index < passable.size(); index++) {
                String layerLocation = JsonObjectReader.getElementLocation(tile.getLocation("passable"), index);

                layers.add(this.findType(MovementLayer.KIND, JsonObjectReader.toText(passable.get(index), layerLocation), layerLocation));
            }
        }

        terrain.setBuildable(column, row, tile.getBoolean("buildable", false));

        for (int walkRow = row * walkDivisions; walkRow < (row + 1) * walkDivisions; walkRow++) {
            for (int walkColumn = column * walkDivisions; walkColumn < (column + 1) * walkDivisions; walkColumn++) {
                terrain.setElevation(walkColumn, walkRow, elevation);

                for (MovementLayer layer : layers) {
                    terrain.setPassable(layer, walkColumn, walkRow, true);
                }
            }
        }
    }

    private void readStartLocations(@NotNull JsonObjectReader map, @NotNull GridTopology topology, MapModel.@NotNull Builder builder) throws IOException {
        List<?> elements = map.getArray("startLocations");

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("startLocations") + "[" + index + "]");
            int slot = requireSlot(element.getInt("slot"), element.getLocation("slot"));

            requireOnMap(element, topology);

            builder.addStartLocation(new StartLocation(slot, element.getInt("x"), element.getInt("y")));
        }
    }

    private void readUnits(@NotNull JsonObjectReader map, @NotNull GridTopology topology, MapModel.@NotNull Builder builder) throws IOException {
        List<?> elements = map.getArray("units");

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("units") + "[" + index + "]");
            UnitType type = this.findUnitType(element.getText("type"), element.getLocation("type"));
            int slot = requireSlot(element.getInt("slot"), element.getLocation("slot"));

            requireOnMap(element, topology);

            builder.addPreplacedUnit(new PreplacedUnit(type, slot, element.getInt("x"), element.getInt("y")));
        }
    }

    private void readResources(@NotNull JsonObjectReader map, @NotNull GridTopology topology, int neutralSlot,
                               MapModel.@NotNull Builder builder) throws IOException {
        List<?> elements = map.getArray("resources");

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("resources") + "[" + index + "]");
            UnitType type = this.findUnitType(element.getText("type"), element.getLocation("type"));
            ResourceKind kind = this.findResourceKind(element.getText("kind"), element.getLocation("kind"));
            int amount = element.getInt("amount");

            if (amount < 1) {
                throw Exceptions.newIOException("{0}: the amount {1} is below 1.", element.getLocation("amount"), amount);
            }

            requireOnMap(element, topology);

            builder.addPreplacedUnit(new PreplacedUnit(type, neutralSlot, element.getInt("x"), element.getInt("y"), kind, amount));
        }
    }

    private @NotNull List<@NotNull TriggerArea> readLocations(@NotNull JsonObjectReader map, @NotNull GridTopology topology) throws IOException {
        List<?> elements = map.getArray("locations");
        List<TriggerArea> locations = new ArrayList<>();
        int mapWidth = topology.getWorldWidth();
        int mapHeight = topology.getWorldHeight();

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("locations") + "[" + index + "]");
            String name = element.getText("name");
            int left = element.getInt("left");
            int top = element.getInt("top");
            int right = element.getInt("right");
            int bottom = element.getInt("bottom");

            if (left < 0 || top < 0 || right < left || bottom < top || right >= mapWidth || bottom >= mapHeight) {
                throw Exceptions.newIOException("{0}: the rectangle {1},{2} to {3},{4} does not lie on the map of {5}x{6} world units.",
                                                element.getLocation(), left, top, right, bottom, mapWidth, mapHeight);
            }

            for (TriggerArea location : locations) {
                if (location.getName().equals(name)) {
                    throw Exceptions.newIOException("{0}: the location name {1} is used twice.", element.getLocation("name"), name);
                }
            }

            locations.add(new TriggerArea(name, left, top, right, bottom));
        }

        return locations;
    }

    private @NotNull List<@NotNull TriggerDefinition> readVictory(@NotNull JsonObjectReader map) throws IOException {
        String victory = map.findText("victory");

        if (victory == null || victory.equals("none")) {
            return List.of();
        }

        return switch (victory) {
            case "annihilation" -> StandardTriggerUtils.createAnnihilation();
            case "elimination" -> StandardTriggerUtils.createElimination();
            default -> throw Exceptions.newIOException("{0}: unknown victory rule {1}.", map.getLocation("victory"), victory);
        };
    }

    private @NotNull TriggerDefinition readTrigger(@NotNull JsonObjectReader trigger, @NotNull List<@NotNull TriggerArea> locations) throws IOException {
        TriggerDefinition.Builder builder = new TriggerDefinition.Builder().setRepeating(trigger.getBoolean("repeating", false));
        Object players = trigger.get("players");

        if (ALL_PLAYERS.equals(players)) {
            builder.forAllPlayers();
        } else {
            List<?> slots = trigger.getArray("players");

            if (slots.isEmpty()) {
                throw Exceptions.newIOException("{0}: expected \"all\" or an array of player slots.", trigger.getLocation("players"));
            }

            for (int index = 0; index < slots.size(); index++) {
                String slotLocation = trigger.getLocation("players") + "[" + index + "]";

                builder.addPlayer(requireSlot(JsonObjectReader.toInt(slots.get(index), slotLocation), slotLocation));
            }
        }

        List<?> conditions = trigger.getArray("conditions");
        List<?> actions = trigger.getArray("actions");

        for (int index = 0; index < conditions.size(); index++) {
            builder.addCondition(this.readCondition(JsonObjectReader.of(conditions.get(index), trigger.getLocation("conditions") + "[" + index + "]"),
                                                    locations));
        }

        for (int index = 0; index < actions.size(); index++) {
            builder.addAction(this.readAction(JsonObjectReader.of(actions.get(index), trigger.getLocation("actions") + "[" + index + "]"), locations));
        }

        return builder.build();
    }

    private @NotNull ConditionRecord readCondition(@NotNull JsonObjectReader condition, @NotNull List<@NotNull TriggerArea> locations) throws IOException {
        int type = StandardTriggerConditionUtils.findType(condition.getText("type"));
        String unitType = condition.findText("unitType");
        String unitTagId = condition.findText("unitTag");
        UnitTag unitTag = unitTagId != null ? this.findType(UnitTag.KIND, unitTagId, condition.getLocation("unitTag")) : null;
        String resourceKind = condition.findText("resourceKind");
        String comparison = condition.findText("comparison");

        if (type == StandardTriggerConditionUtils.NO_TYPE) {
            throw Exceptions.newIOException("{0}: unknown condition type {1}.", condition.getLocation("type"), condition.getText("type"));
        }

        return new ConditionRecord.Builder(type).setPlayer(readPlayer(condition, "player"))
                                                .setUnitType(unitType != null ? this.findUnitType(unitType, condition.getLocation("unitType")) : null)
                                                .setUnitTag(unitTag)
                                                .setArea(findArea(condition, locations))
                                                .setResourceKind(resourceKind != null ? this.findResourceKind(resourceKind,
                                                                                                              condition.getLocation("resourceKind"))
                                                                                      : null)
                                                .setComparison(comparison != null ? readComparison(comparison, condition.getLocation("comparison"))
                                                                                  : Comparison.AT_LEAST)
                                                .setAmount(condition.getInt("amount", 0))
                                                .setTimer(readTimer(condition))
                                                .build();
    }

    private @NotNull ActionRecord readAction(@NotNull JsonObjectReader action, @NotNull List<@NotNull TriggerArea> locations) throws IOException {
        int type = StandardTriggerActionUtils.findType(action.getText("type"));
        String unitType = action.findText("unitType");
        String text = action.findText("text");

        if (type == StandardTriggerActionUtils.NO_TYPE) {
            throw Exceptions.newIOException("{0}: unknown action type {1}.", action.getLocation("type"), action.getText("type"));
        }

        return new ActionRecord.Builder(type).setPlayer(readPlayer(action, "player"))
                                             .setTargetPlayer(readPlayer(action, "targetPlayer"))
                                             .setUnitType(unitType != null ? this.findUnitType(unitType, action.getLocation("unitType")) : null)
                                             .setArea(findArea(action, locations))
                                             .setAmount(action.getInt("amount", ActionRecord.ALL_UNITS))
                                             .setTimer(readTimer(action))
                                             .setText(text != null ? text : "")
                                             .build();
    }

    private @NotNull UnitType findUnitType(@NotNull String name, @NotNull String location) throws IOException {
        return this.findType(UnitType.KIND, name, location);
    }

    private @NotNull ResourceKind findResourceKind(@NotNull String name, @NotNull String location) throws IOException {
        return this.findType(ResourceKind.KIND, name, location);
    }

    private <T extends ContentType> @NotNull T findType(@NotNull ContentKind<T> kind, @NotNull String name, @NotNull String location) throws IOException {
        ContentId id;
        T type;

        try {
            id = ContentId.parse(name);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid {1} id {2}.", location, kind, name);
        }

        try {
            type = this.schema.getTypes(kind).find(id);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: the content has no {1}.", location, kind);
        }

        if (type == null) {
            throw Exceptions.newIOException("{0}: unknown {1} {2}.", location, kind, name);
        }

        return type;
    }

    private @NotNull ContentSettings readContentSettings(@NotNull JsonObjectReader map) throws IOException {
        ContentSettings.Builder settings = new ContentSettings.Builder();
        JsonObjectReader content = map.findObject("content");
        List<?> players = map.findArray("playerContent");

        if (content != null) {
            this.readSettings(content, NO_SLOT, settings);
        }

        if (players != null) {
            for (int index = 0; index < players.size(); index++) {
                JsonObjectReader player = JsonObjectReader.of(players.get(index), JsonObjectReader.getElementLocation(map.getLocation("playerContent"),
                                                                                                                      index));
                int slot = requireSlot(player.getInt("slot"), player.getLocation("slot"));

                this.readSettings(player, slot, settings);
            }
        }

        return settings.build();
    }

    private void readSettings(@NotNull JsonObjectReader sections, int slot, ContentSettings.@NotNull Builder settings) throws IOException {
        PropertyReadContext context = this::findType;

        for (Object name : sections.getNames()) {
            String field = String.valueOf(name);

            if (slot != NO_SLOT && field.equals("slot")) {
                continue;
            }

            ContentKind<?> kind = this.schema.findKind(field);

            if (kind == null) {
                throw Exceptions.newIOException("{0}: unknown content kind.", sections.getLocation(field));
            }

            this.readKindSettings(kind, sections.getObject(field), slot, context, settings);
        }
    }

    private <T extends ContentType> void readKindSettings(@NotNull ContentKind<T> kind, @NotNull JsonObjectReader types, int slot,
                                                          @NotNull PropertyReadContext context, ContentSettings.@NotNull Builder settings) throws IOException {
        for (Object id : types.getNames()) {
            String text = String.valueOf(id);
            T type = this.findType(kind, text, types.getLocation(text));
            JsonObjectReader values = types.getObject(text);

            this.readTypeSettings(kind, type, values, slot, context, settings);
        }
    }

    private <T extends ContentType> void readTypeSettings(@NotNull ContentKind<T> kind, @NotNull T type, @NotNull JsonObjectReader values, int slot,
                                                          @NotNull PropertyReadContext context, ContentSettings.@NotNull Builder settings) throws IOException {
        for (Object name : values.getNames()) {
            String field = String.valueOf(name);
            TypeProperty<?> property = slot == NO_SLOT ? this.schema.findProperty(kind, field) : this.schema.findPlayerProperty(kind, field);

            if (property == null) {
                throw Exceptions.newIOException("{0}: unknown property.", values.getLocation(field));
            }

            readSetting(type, property, values.get(field), values.getLocation(field), slot, context, settings);
        }
    }

    private static <T extends ContentType, V> void readSetting(@NotNull T type, @NotNull TypeProperty<V> property, @Nullable Object value,
                                                               @NotNull String location, int slot, @NotNull PropertyReadContext context,
                                                               ContentSettings.@NotNull Builder settings) throws IOException {
        V read = null;

        if (value != null) {
            read = property.readJson(value, location, context);
        } else if (!property.isNullable()) {
            throw Exceptions.newIOException("{0}: expected a value, found null.", location);
        }

        if (slot == NO_SLOT) {
            settings.set(type, property, read);
        } else {
            settings.setPlayer(slot, type, property, read);
        }
    }

    private static @NotNull Comparison readComparison(@NotNull String name, @NotNull String location) throws IOException {
        Comparison comparison = Comparison.find(name);

        if (comparison == null) {
            throw Exceptions.newIOException("{0}: unknown comparison {1}.", location, name);
        }

        return comparison;
    }

    private static @Nullable TriggerArea findArea(@NotNull JsonObjectReader record, @NotNull List<@NotNull TriggerArea> locations) throws IOException {
        String name = record.findText("location");

        if (name == null) {
            return null;
        }

        for (TriggerArea location : locations) {
            if (location.getName().equals(name)) {
                return location;
            }
        }

        throw Exceptions.newIOException("{0}: unknown location {1}.", record.getLocation("location"), name);
    }

    private static @NotNull PlayerSelector readPlayer(@NotNull JsonObjectReader record, @NotNull String field) throws IOException {
        Object value = record.get(field);

        if (value == null || CURRENT_PLAYER.equals(value)) {
            return PlayerSelector.CURRENT;
        }

        return PlayerSelector.ofSlot(requireSlot(JsonObjectReader.toInt(value, record.getLocation(field)), record.getLocation(field)));
    }

    private static int readTimer(@NotNull JsonObjectReader record) throws IOException {
        int timer = record.getInt("timer", 0);

        if (timer < 0 || timer >= StandardTriggerSystem.TIMER_COUNT) {
            throw Exceptions.newIOException("{0}: no timer {1}.", record.getLocation("timer"), timer);
        }

        return timer;
    }

    /**
     * Checks that the position of an element lies in a cell of the map.
     */
    private static void requireOnMap(@NotNull JsonObjectReader element, @NotNull GridTopology topology) throws IOException {
        int x = element.getInt("x");
        int y = element.getInt("y");

        if (!topology.contains(topology.findColumn(x, y), topology.findRow(x, y))) {
            throw Exceptions.newIOException("{0}: the position {1},{2} lies in no cell of the map.", element.getLocation(), x, y);
        }
    }

    private static int requireSlot(int slot, @NotNull String location) throws IOException {
        if (slot < 0) {
            throw Exceptions.newIOException("{0}: invalid player slot {1}.", location, slot);
        }

        return slot;
    }
}
