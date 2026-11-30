package org.fogofwarlabs.sc4j.engine.save;

import org.jetbrains.annotations.NotNull;

/**
 * Holds what a load list shows of one saved game ({@link SaveFormat#readSummary}): the map name, the tick it was saved at and the number
 * of players.
 */
public final class SaveSummary {
    private final @NotNull String mapName;
    private final int tick;
    private final int playerCount;

    /**
     * Creates a {@link SaveSummary} instance.
     *
     * @param mapName     the name of the saved game's map
     * @param tick        the tick the game was saved at
     * @param playerCount the number of players of the saved game
     */
    public SaveSummary(@NotNull String mapName, int tick, int playerCount) {
        this.mapName     = mapName;
        this.tick        = tick;
        this.playerCount = playerCount;
    }

    /**
     * @return the name of the saved game's map
     */
    public @NotNull String getMapName() {
        return this.mapName;
    }

    /**
     * @return the tick the game was saved at
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the number of players of the saved game
     */
    public int getPlayerCount() {
        return this.playerCount;
    }
}
