package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.FactionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Puts the content settings and the units of a map into a new game through its unit lifecycle ({@link UnitLifecycle#spawn},
 * {@link UnitLifecycle#complete}): the start units of every player, the preplaced units and the resource containers of the engine map format.
 */
public final class MapPlacementUtils {
    /**
     * Places the units of a map, before the first tick, in this order: for a map of the engine format, its content settings
     * ({@link StandardMapData#getContentSettings()}), then the resource containers in map order for
     * the neutral player, filled through the harvest system if the game has one; the preplaced units in map order for the players of their slots;
     * then, for every player slot of the setup in ascending order that has a faction and a start location on the map, the faction's town hall at the
     * start location and each start unit of the faction at the free position nearest to it ({@link FactionProperties#TOWN_HALL},
     * {@link FactionProperties#START_UNITS}). Every unit is spawned complete at the free position nearest to its map position that the collision
     * system finds (at its map position if the game has none). A unit whose slot the game does not have, or that finds no free position, is not
     * placed.
     *
     * @param game the game
     * @param map  the map
     */
    public static void placeUnits(@NotNull Game game, @NotNull MapModel map) {
        UnitPlacement placement = game.findSystem(CollisionSystem.KEY);
        StandardMapData data = map.getModData() instanceof StandardMapData standard ? standard : null;

        if (data != null) {
            data.getContentSettings().apply(game.getContent());
        }

        if (data != null && data.getNeutralSlotIndex() < game.getPlayerCount()) {
            HarvestSystem harvest = game.findSystem(HarvestSystem.KEY);
            Player neutral = game.getPlayer(data.getNeutralSlotIndex());

            for (MapResource resource : data.getResources()) {
                Unit container = spawnUnit(game, neutral, resource.getType(), resource.getX(), resource.getY(), placement);

                if (container != null && harvest != null) {
                    harvest.setResources(container, resource.getKind(), resource.getAmount());
                }
            }
        }

        for (PreplacedUnit unit : map.getPreplacedUnits()) {
            if (unit.getOwnerSlotIndex() < game.getPlayerCount()) {
                spawnUnit(game, game.getPlayer(unit.getOwnerSlotIndex()), unit.getType(), unit.getX(), unit.getY(), placement);
            }
        }

        for (PlayerSlot slot : game.getPlayers()) {
            Faction faction = slot.getFaction();
            StartLocation start = findStartLocation(map, slot.getSlotIndex());

            if (faction == null || start == null || slot.getSlotIndex() >= game.getPlayerCount()) {
                continue;
            }

            TypeDefinition<Faction> definition = game.getContent().getDefinition().getDefinition(faction);
            UnitType townHall = definition.get(FactionProperties.TOWN_HALL);

            if (townHall != null) {
                spawnUnit(game, game.getPlayer(slot.getSlotIndex()), townHall, start.getX(), start.getY(), placement);
            }

            for (UnitType startUnit : definition.get(FactionProperties.START_UNITS)) {
                spawnUnit(game, game.getPlayer(slot.getSlotIndex()), startUnit, start.getX(), start.getY(), placement);
            }
        }
    }

    /**
     * Spawns a complete unit at the free position the placement finds near a point.
     */
    private static @Nullable Unit spawnUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type, int x, int y,
                                            @Nullable UnitPlacement placement) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, type, x, y, placement);

        if (unit != null) {
            lifecycle.complete(unit);
        }

        return unit;
    }

    private static @Nullable StartLocation findStartLocation(@NotNull MapModel map, int slotIndex) {
        for (StartLocation location : map.getStartLocations()) {
            if (location.getSlotIndex() == slotIndex) {
                return location;
            }
        }

        return null;
    }

    private MapPlacementUtils() {
    }
}
