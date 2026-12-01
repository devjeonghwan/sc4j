package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Carries what the standard trigger conditions and actions read besides their records: the game (its player relations and outcome), the player
 * whose triggers run, and the timers of the {@link StandardTriggerSystem}. The system keeps one context per game and sets the current player
 * while it walks the players.
 */
public final class StandardTriggerContext implements TriggerContext {
    private final @NotNull Game game;
    private final @NotNull StandardTriggerSystem system;

    private @Nullable Player currentPlayer;

    /**
     * Creates a {@link StandardTriggerContext} instance outside the triggers of a player.
     *
     * @param game   the game
     * @param system the trigger system whose timers the context reads and changes
     */
    StandardTriggerContext(@NotNull Game game, @NotNull StandardTriggerSystem system) {
        this.game   = game;
        this.system = system;

        this.currentPlayer = null;
    }

    /**
     * @return the game whose triggers run
     */
    @Override
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the player whose triggers run, or {@code null} outside the triggers of a player
     */
    @Override
    public @Nullable Player getCurrentPlayer() {
        return this.currentPlayer;
    }

    /**
     * Sets the player whose triggers run.
     *
     * @param currentPlayer the player, or {@code null} outside the triggers of a player
     */
    void setCurrentPlayer(@Nullable Player currentPlayer) {
        this.currentPlayer = currentPlayer;
    }

    /**
     * Returns the ticks a timer still counts down.
     *
     * @param timer the timer index, {@code 0} up to {@link StandardTriggerSystem#TIMER_COUNT} minus one
     * @return the remaining ticks, {@code 0} for a timer that ran out or was never set
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    public int getTimer(int timer) {
        return this.system.getTimer(timer);
    }

    /**
     * Sets a timer.
     *
     * @param timer the timer index, {@code 0} up to {@link StandardTriggerSystem#TIMER_COUNT} minus one
     * @param ticks the ticks the timer counts down from, at least {@code 0}
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    public void setTimer(int timer, int ticks) {
        this.system.setTimer(timer, ticks);
    }

    /**
     * Checks whether every opponent of a player lost: every player the player treats as an enemy ({@link PlayerRelations#isEnemy}) has the
     * outcome {@link PlayerOutcome#DEFEAT} ({@link GameOutcome}).
     *
     * @param player the player
     * @return {@code true} if the player has opponents and every one of them has the outcome {@link PlayerOutcome#DEFEAT}, {@code false} otherwise
     */
    public boolean isEveryOpponentDefeated(@NotNull Player player) {
        PlayerSet enemies = this.game.getRelations().getEnemies(player);
        GameOutcome outcome = this.game.getOutcome();

        for (int index = enemies.findNextIndex(0); index >= 0; index = enemies.findNextIndex(index + 1)) {
            if (outcome.getOutcome(this.game.getPlayer(index)) != PlayerOutcome.DEFEAT) {
                return false;
            }
        }

        return !enemies.isEmpty();
    }

    /**
     * Displays a message to a player: the {@link StandardTriggerSystem#MESSAGE} hooks receive it in registration order.
     *
     * @param player the player
     * @param text   the text
     */
    public void displayMessage(@NotNull Player player, @NotNull String text) {
        this.system.displayMessage(player, text);
    }

    /**
     * Counts the units of a player, in slot order.
     *
     * @param player   the owner
     * @param unitType the unit type, or {@code null} for any
     * @param unitTag  the tag of the unit type, or {@code null} for any
     * @param area     the area the unit position lies in, or {@code null} for the whole map
     * @return the number of units
     */
    public int countUnits(@NotNull Player player, @Nullable UnitType unitType, @Nullable UnitTag unitTag, @Nullable TriggerArea area) {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);
        int count = 0;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (this.matches(unit, player, unitType, unitTag, area)) {
                count++;
            }
        }

        return count;
    }

    /**
     * Checks whether a unit is one a unit condition or action counts or acts on.
     *
     * @param unit     the unit
     * @param player   the owner
     * @param unitType the unit type, or {@code null} for any
     * @param unitTag  the tag of the unit type, or {@code null} for any
     * @param area     the area the unit position lies in, or {@code null} for the whole map
     * @return {@code true} if the unit has a type, is owned by the player and matches the type, tag and area, {@code false} otherwise
     */
    public boolean matches(@NotNull Unit unit, @NotNull Player player,
                           @Nullable UnitType unitType, @Nullable UnitTag unitTag, @Nullable TriggerArea area) {
        UnitType type = unit.getType();
        TypeTable<UnitType> unitTypes = this.game.getContent().getTable(UnitType.KIND);

        return type != null && unit.getOwner() == player && (unitType == null || type == unitType) &&
               (unitTag == null || unitTypes.has(UnitProperties.TAGS, type, unitTag)) &&
               (area == null || area.contains(unit.getPositionX(), unit.getPositionY()));
    }
}
