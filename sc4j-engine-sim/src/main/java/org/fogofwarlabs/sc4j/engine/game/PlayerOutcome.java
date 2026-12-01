package org.fogofwarlabs.sc4j.engine.game;

/**
 * Names where a player stands in a game ({@link GameOutcome}): still playing, won or lost.
 */
public enum PlayerOutcome {
    /**
     * The player still plays; the game has not decided about the player.
     */
    PLAYING,
    /**
     * The player won.
     */
    VICTORY,
    /**
     * The player lost.
     */
    DEFEAT
}
