package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the map a game setup names: the maps a game definition serves ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setMaps}).
 * The game resolves its map once, when it is created, before its systems; a {@link MapCatalog} is one.
 * <p>
 * Determinism contract: the same reference gives the same map on every machine, so the source answers by name and digest only.
 */
@FunctionalInterface
public interface MapSource {
    /**
     * Returns the map of a reference.
     *
     * @param reference the reference, for example of a game setup
     * @return the map of the same name and digest
     * @throws IllegalArgumentException if the source has no map of the reference's name and digest
     */
    @NotNull MapModel require(@NotNull MapReference reference);
}
