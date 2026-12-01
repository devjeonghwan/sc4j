package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.collection.FrozenSlotTable;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Defines the generic conditions of the standard trigger system: their type ids and their tests. A condition whose player selector names no
 * player of the game does not hold.
 * <ul>
 *     <li>{@link #ALWAYS} holds; {@link #NEVER} does not.</li>
 *     <li>{@link #ELAPSED_TICKS}: the game's tick counter compares with the amount.</li>
 *     <li>{@link #UNIT_COUNT}: the number of the player's units of the unit type and tag (any if absent) in the area (the whole map if absent)
 *     compares with the amount ({@link StandardTriggerContext#countUnits}).</li>
 *     <li>{@link #OPPONENTS_DEFEATED}: every opponent of the player lost ({@link StandardTriggerContext#isEveryOpponentDefeated}).</li>
 *     <li>{@link #TIMER}: the ticks the timer still counts down compare with the amount.</li>
 *     <li>{@link #RESOURCE_AMOUNT}: the player's amount of the resource kind ({@link EconomySystem#getAmount}) compares with the amount; it does
 *     not hold without resource kind or economy system.</li>
 * </ul>
 */
public final class StandardTriggerConditionUtils {
    /**
     * The type id of the condition that always holds.
     */
    public static final int ALWAYS = 0;
    /**
     * The type id of the condition that never holds.
     */
    public static final int NEVER = 1;
    /**
     * The type id of the condition on the elapsed ticks.
     */
    public static final int ELAPSED_TICKS = 2;
    /**
     * The type id of the condition on the number of a player's units.
     */
    public static final int UNIT_COUNT = 3;
    /**
     * The type id of the condition that every opponent of a player lost.
     */
    public static final int OPPONENTS_DEFEATED = 4;
    /**
     * The type id of the condition on a timer.
     */
    public static final int TIMER = 5;
    /**
     * The type id of the condition on a player's amount of a resource.
     */
    public static final int RESOURCE_AMOUNT = 6;
    /**
     * The number of standard condition type ids; a mod's own conditions take ids from here on.
     */
    public static final int TYPE_COUNT = 7;
    /**
     * The type id {@link #findType} gives a name of no standard condition.
     */
    public static final int NO_TYPE = -1;

    /**
     * The type ids of the standard conditions by the names a map names them by.
     */
    private static final @NotNull Map<@NotNull String, @NotNull Integer> TYPE_IDS = Map.of("always", ALWAYS, "never", NEVER,
                                                                                           "elapsed-ticks", ELAPSED_TICKS,
                                                                                           "unit-count", UNIT_COUNT,
                                                                                           "opponents-defeated", OPPONENTS_DEFEATED,
                                                                                           "timer", TIMER,
                                                                                           "resource-amount", RESOURCE_AMOUNT);

    /**
     * Finds the type id of a standard condition by the name a map names it by: {@code always}, {@code never}, {@code elapsed-ticks},
     * {@code unit-count}, {@code opponents-defeated}, {@code timer} or {@code resource-amount}.
     *
     * @param name the name
     * @return the type id, or {@link #NO_TYPE} if no standard condition has the name
     */
    public static int findType(@NotNull String name) {
        return TYPE_IDS.getOrDefault(name, NO_TYPE);
    }

    /**
     * Registers the standard conditions in a table of at least {@link #TYPE_COUNT} slots, at the slots of their type ids.
     *
     * @param table the table of the conditions by type id
     * @throws IllegalArgumentException if the table is smaller
     * @throws IllegalStateException    if the table is frozen
     */
    public static void register(@NotNull FrozenSlotTable<TriggerCondition<StandardTriggerContext, ConditionRecord>> table) {
        table.set(ALWAYS, (context, condition) -> true);
        table.set(NEVER, (context, condition) -> false);
        table.set(ELAPSED_TICKS, (context, condition) -> condition.getComparison().test(context.getGame().getClock().getGameTime(), condition.getAmount()));
        table.set(UNIT_COUNT, StandardTriggerConditionUtils::testUnitCount);
        table.set(OPPONENTS_DEFEATED, StandardTriggerConditionUtils::testOpponentsDefeated);
        table.set(TIMER, (context, condition) -> condition.getComparison().test(context.getTimer(condition.getTimer()), condition.getAmount()));
        table.set(RESOURCE_AMOUNT, StandardTriggerConditionUtils::testResourceAmount);
    }

    private static boolean testUnitCount(@NotNull StandardTriggerContext context, @NotNull ConditionRecord condition) {
        Player player = condition.getPlayer().resolve(context);

        return player != null &&
               condition.getComparison().test(context.countUnits(player, condition.getUnitType(), condition.getUnitTag(), condition.getArea()),
                                              condition.getAmount());
    }

    private static boolean testOpponentsDefeated(@NotNull StandardTriggerContext context, @NotNull ConditionRecord condition) {
        Player player = condition.getPlayer().resolve(context);

        return player != null && context.isEveryOpponentDefeated(player);
    }

    private static boolean testResourceAmount(@NotNull StandardTriggerContext context, @NotNull ConditionRecord condition) {
        Player player = condition.getPlayer().resolve(context);
        ResourceKind kind = condition.getResourceKind();
        Game game = context.getGame();

        return player != null && kind != null && game.hasSystem(EconomySystem.KEY) &&
               condition.getComparison().test(game.getSystem(EconomySystem.KEY).getAmount(player, kind), condition.getAmount());
    }

    private StandardTriggerConditionUtils() {
    }
}
