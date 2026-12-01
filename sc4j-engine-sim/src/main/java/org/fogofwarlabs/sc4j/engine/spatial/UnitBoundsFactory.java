package org.fogofwarlabs.sc4j.engine.spatial;

import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the unit bounds of a new game ({@link org.fogofwarlabs.sc4j.engine.game.Game#getUnitBounds()}) over its content tables, before its
 * systems are created; a game definition sets it with {@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setUnitBounds}. The
 * engine default is {@code TableUnitBounds::new}.
 */
@FunctionalInterface
public interface UnitBoundsFactory {
    /**
     * Creates the unit bounds of a game.
     *
     * @param content the content tables of the game
     * @return the created unit bounds
     */
    @NotNull UnitBounds create(@NotNull GameContent content);
}
