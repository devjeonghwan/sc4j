package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.collection.FrozenSlotTable;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Defines the generic actions of the standard trigger system: their type ids and their effects. An action whose player selector names no
 * player of the game does nothing and finishes.
 * <ul>
 *     <li>{@link #VICTORY} and {@link #DEFEAT} decide about the player in the outcome of the game ({@link GameOutcome#decide}).</li>
 *     <li>{@link #DISPLAY_MESSAGE} displays the text to the player ({@link StandardTriggerContext#displayMessage}).</li>
 *     <li>{@link #SET_TIMER} sets the timer to the amount.</li>
 *     <li>{@link #WAIT} waits the amount in ticks: the trigger stops at the action and the action finishes in the run after the wait.</li>
 *     <li>{@link #REPEAT_TRIGGER} makes the running trigger run again each time its conditions hold.</li>
 *     <li>{@link #CREATE_UNITS} spawns the amount of complete units of the unit type for the player at the free positions nearest to the center
 *     of the area that the collision system finds, or at the center without one ({@link UnitLifecycle#spawn}, {@link UnitLifecycle#complete});
 *     without unit type or area it does nothing.</li>
 *     <li>{@link #REMOVE_UNITS} removes the player's units of the unit type (any if absent) in the area (the whole map if absent) from the game
 *     ({@link UnitLifecycle#remove} with {@link RemovalCause#REMOVED}), in slot order, at most the amount of them ({@link ActionRecord#ALL_UNITS}
 *     for all).</li>
 *     <li>{@link #GIVE_UNITS} gives such units to the target player ({@link UnitLifecycle#transfer}).</li>
 * </ul>
 */
public final class StandardTriggerActionUtils {
    /**
     * The type id of the action that makes the player win.
     */
    public static final int VICTORY = 0;
    /**
     * The type id of the action that makes the player lose.
     */
    public static final int DEFEAT = 1;
    /**
     * The type id of the action that displays a message.
     */
    public static final int DISPLAY_MESSAGE = 2;
    /**
     * The type id of the action that sets a timer.
     */
    public static final int SET_TIMER = 3;
    /**
     * The type id of the action that waits.
     */
    public static final int WAIT = 4;
    /**
     * The type id of the action that makes the running trigger repeat.
     */
    public static final int REPEAT_TRIGGER = 5;
    /**
     * The type id of the action that creates units.
     */
    public static final int CREATE_UNITS = 6;
    /**
     * The type id of the action that takes units out of the game.
     */
    public static final int REMOVE_UNITS = 7;
    /**
     * The type id of the action that gives units to another player.
     */
    public static final int GIVE_UNITS = 8;
    /**
     * The number of standard action type ids; a mod's own actions take ids from here on.
     */
    public static final int TYPE_COUNT = 9;

    /**
     * The type id {@link #findType} gives a name of no standard action.
     */
    public static final int NO_TYPE = -1;

    /**
     * The type ids of the standard actions by the names a map names them by.
     */
    private static final @NotNull Map<@NotNull String, @NotNull Integer> TYPE_IDS = Map.of("victory", VICTORY, "defeat", DEFEAT,
                                                                                           "display-message", DISPLAY_MESSAGE,
                                                                                           "set-timer", SET_TIMER,
                                                                                           "wait", WAIT,
                                                                                           "repeat-trigger", REPEAT_TRIGGER,
                                                                                           "create-units", CREATE_UNITS,
                                                                                           "remove-units", REMOVE_UNITS,
                                                                                           "give-units", GIVE_UNITS);

    /**
     * Finds the type id of a standard action by the name a map names it by: {@code victory}, {@code defeat}, {@code display-message},
     * {@code set-timer}, {@code wait}, {@code repeat-trigger}, {@code create-units}, {@code remove-units} or {@code give-units}.
     *
     * @param name the name
     * @return the type id, or {@link #NO_TYPE} if no standard action has the name
     */
    public static int findType(@NotNull String name) {
        return TYPE_IDS.getOrDefault(name, NO_TYPE);
    }

    /**
     * Registers the standard actions in a table of at least {@link #TYPE_COUNT} slots, at the slots of their type ids.
     *
     * @param table the table of the actions by type id
     * @throws IllegalArgumentException if the table is smaller
     * @throws IllegalStateException    if the table is frozen
     */
    public static void register(@NotNull FrozenSlotTable<TriggerAction<StandardTriggerContext, RunningTrigger, ActionRecord>> table) {
        table.set(VICTORY, (context, trigger, action) -> decide(context, action, PlayerOutcome.VICTORY));
        table.set(DEFEAT, (context, trigger, action) -> decide(context, action, PlayerOutcome.DEFEAT));
        table.set(DISPLAY_MESSAGE, StandardTriggerActionUtils::displayMessage);
        table.set(SET_TIMER, (context, trigger, action) -> {
            context.setTimer(action.getTimer(), action.getAmount());

            return true;
        });
        table.set(WAIT, StandardTriggerActionUtils::waitTicks);
        table.set(REPEAT_TRIGGER, (context, trigger, action) -> {
            trigger.setRepeating(true);

            return true;
        });
        table.set(CREATE_UNITS, StandardTriggerActionUtils::createUnits);
        table.set(REMOVE_UNITS, (context, trigger, action) -> changeUnits(context, action, false));
        table.set(GIVE_UNITS, (context, trigger, action) -> changeUnits(context, action, true));
    }

    private static boolean decide(@NotNull StandardTriggerContext context, @NotNull ActionRecord action, @NotNull PlayerOutcome outcome) {
        Player player = action.getPlayer().resolve(context);

        if (player != null) {
            context.getGame().getOutcome().decide(player, outcome);
        }

        return true;
    }

    private static boolean displayMessage(@NotNull StandardTriggerContext context, @NotNull RunningTrigger trigger, @NotNull ActionRecord action) {
        Player player = action.getPlayer().resolve(context);

        if (player != null) {
            context.displayMessage(player, action.getText());
        }

        return true;
    }

    private static boolean waitTicks(@NotNull StandardTriggerContext context, @NotNull RunningTrigger trigger, @NotNull ActionRecord action) {
        if (!trigger.isWaiting()) {
            trigger.setWait(true, action.getAmount());
        }

        if (trigger.getWaitRemaining() > 0) {
            return false;
        }

        trigger.setWait(false, 0);

        return true;
    }

    private static boolean createUnits(@NotNull StandardTriggerContext context, @NotNull RunningTrigger trigger, @NotNull ActionRecord action) {
        Player player = action.getPlayer().resolve(context);
        UnitType type = action.getUnitType();
        TriggerArea area = action.getArea();

        if (player == null || type == null || area == null) {
            return true;
        }

        Game game = context.getGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        UnitPlacement placement = game.findSystem(CollisionSystem.KEY);

        for (int count = 0; count < action.getAmount(); count++) {
            Unit unit = lifecycle.spawn(player, type, area.getCenterX(), area.getCenterY(), placement);

            if (unit != null) {
                lifecycle.complete(unit);
            }
        }

        return true;
    }

    /**
     * Removes or gives away the matching units of the action's player, in slot order, at most the amount of them.
     */
    private static boolean changeUnits(@NotNull StandardTriggerContext context, @NotNull ActionRecord action, boolean give) {
        Player player = action.getPlayer().resolve(context);
        Player targetPlayer = give ? action.getTargetPlayer().resolve(context) : null;

        if (player == null || give && targetPlayer == null) {
            return true;
        }

        Game game = context.getGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        int limit = action.getAmount();
        int changed = 0;
        Unit unit = units.getFirstUsed();

        while (unit != null && (limit == ActionRecord.ALL_UNITS || changed < limit)) {
            Unit next = units.getNextUsed(unit);

            if (context.matches(unit, player, action.getUnitType(), null, action.getArea())) {
                if (targetPlayer != null) {
                    game.getUnitLifecycle().transfer(unit, targetPlayer);
                } else {
                    game.getUnitLifecycle().remove(unit, RemovalCause.REMOVED);
                }

                changed++;
            }

            unit = next;
        }

        return true;
    }

    private StandardTriggerActionUtils() {
    }
}
