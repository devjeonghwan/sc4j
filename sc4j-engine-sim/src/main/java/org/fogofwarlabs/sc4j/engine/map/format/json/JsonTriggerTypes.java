package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelation;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.action.*;
import org.fogofwarlabs.sc4j.engine.trigger.condition.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Holds the readers and writers of the condition and action types of the engine map format by type name ({@link JsonConditionReader} with
 * {@link JsonConditionWriter}, {@link JsonActionReader} with {@link JsonActionWriter}). A mod adds or replaces types on a builder of the engine
 * default types and passes the result to its {@link JsonMapLoader} and {@link JsonMapWriter}.
 * {@snippet :
 * JsonTriggerTypes types = JsonTriggerTypes.createStandardBuilder()
 *                                          .addCondition("switch", fields -> new SwitchCondition(fields.getInt("switch", 0)),
 *                                                        (condition, fields) -> {
 *                                                            if (!(condition instanceof SwitchCondition switchCondition)) {
 *                                                                return false;
 *                                                            }
 *
 *                                                            fields.setInt("switch", switchCondition.getSwitchIndex());
 *
 *                                                            return true;
 *                                                        })
 *                                          .build();
 * MapModel map = new JsonMapLoader(schema, types, JsonMapSections.STANDARD).load(file);
 *}
 * <p>
 * A condition or action is written with the type of the first writer in registration order that writes it; a replaced type keeps its place.
 * <p>
 * The engine default types and their fields (see {@link JsonTriggerFields} for the forms; {@code player} defaults to the current player):
 * <ul>
 *     <li>Conditions: {@code always}, {@code never}; {@code elapsed-ticks} ({@code comparison}, {@code amount}); {@code unit-count} (the unit
 *     filter {@code player}, {@code unitType}, {@code unitTag}, {@code location}; {@code comparison}, {@code amount}); {@code opponents-defeated}
 *     ({@code player}); {@code timer} ({@code timer}, {@code comparison}, {@code amount}); {@code resource-amount} ({@code player},
 *     {@code resourceKind}, {@code comparison}, {@code amount}).</li>
 *     <li>Actions: {@code victory}, {@code defeat}, {@code draw} ({@code player}); {@code display-message} ({@code player}, {@code text});
 *     {@code set-timer} ({@code timer}, {@code amount}); {@code wait} ({@code amount}); {@code repeat-trigger}; {@code create-units} ({@code player},
 *     {@code unitType}, {@code location}, {@code amount}, default {@code 1}); {@code remove-units} (the unit filter; {@code amount}, default all);
 *     {@code give-units} (the unit filter, {@code targetPlayer}; {@code amount}, default all); {@code move-location} (the unit filter,
 *     {@code destination}: the location it centers on the filter's first unit); {@code set-relation} ({@code player}, {@code otherPlayer},
 *     {@code relation}: {@code "ally"}, {@code "neutral"} or {@code "enemy"}).</li>
 * </ul>
 */
public final class JsonTriggerTypes {
    /**
     * The engine default condition and action types.
     */
    public static final @NotNull JsonTriggerTypes STANDARD = createStandardBuilder().build();

    /**
     * Builds {@link JsonTriggerTypes} instances.
     */
    public static final class Builder {
        private final @NotNull Map<@NotNull String, @NotNull JsonConditionReader> conditionReaders;
        private final @NotNull Map<@NotNull String, @NotNull JsonConditionWriter> conditionWriters;

        private final @NotNull Map<@NotNull String, @NotNull JsonActionReader> actionReaders;
        private final @NotNull Map<@NotNull String, @NotNull JsonActionWriter> actionWriters;

        /**
         * Creates a {@link Builder} instance without types.
         */
        public Builder() {
            this.conditionReaders = new LinkedHashMap<>();
            this.conditionWriters = new LinkedHashMap<>();

            this.actionReaders = new LinkedHashMap<>();
            this.actionWriters = new LinkedHashMap<>();
        }

        /**
         * Registers a condition type, replacing a type of the same name.
         *
         * @param name   the type name a map names it by
         * @param reader builds the condition from its fields
         * @param writer writes the fields of a condition of the type
         * @return this instance for chaining
         */
        public @NotNull Builder addCondition(@NotNull String name, @NotNull JsonConditionReader reader, @NotNull JsonConditionWriter writer) {
            this.conditionReaders.put(name, reader);
            this.conditionWriters.put(name, writer);

            return this;
        }

        /**
         * Registers an action type, replacing a type of the same name.
         *
         * @param name   the type name a map names it by
         * @param reader builds the action from its fields
         * @param writer writes the fields of an action of the type
         * @return this instance for chaining
         */
        public @NotNull Builder addAction(@NotNull String name, @NotNull JsonActionReader reader, @NotNull JsonActionWriter writer) {
            this.actionReaders.put(name, reader);
            this.actionWriters.put(name, writer);

            return this;
        }

        /**
         * Builds a {@link JsonTriggerTypes} instance with these types.
         *
         * @return the built {@link JsonTriggerTypes} instance
         */
        public @NotNull JsonTriggerTypes build() {
            return new JsonTriggerTypes(this);
        }
    }

    /**
     * Creates a builder with the engine default condition and action types registered.
     *
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder createStandardBuilder() {
        Builder builder = new Builder();

        builder.addCondition("always", fields -> ConstantCondition.ALWAYS, (condition, fields) -> condition == ConstantCondition.ALWAYS);
        builder.addCondition("never", fields -> ConstantCondition.NEVER, (condition, fields) -> condition == ConstantCondition.NEVER);
        builder.addCondition("elapsed-ticks", fields -> new ElapsedTimeCondition(fields.getComparison("comparison"), fields.getInt("amount", 0)),
                             JsonTriggerTypes::writeElapsedTicks);
        builder.addCondition("unit-count", fields -> new UnitCountCondition(fields.getUnitFilter(), fields.getComparison("comparison"),
                                                                            fields.getInt("amount", 0)),
                             JsonTriggerTypes::writeUnitCount);
        builder.addCondition("opponents-defeated", fields -> new OpponentsDefeatedCondition(fields.getPlayer("player")),
                             JsonTriggerTypes::writeOpponentsDefeated);
        builder.addCondition("timer", fields -> new TimerCondition(readTimer(fields), fields.getComparison("comparison"),
                                                                   fields.getInt("amount", 0)),
                             JsonTriggerTypes::writeTimer);
        builder.addCondition("resource-amount", fields -> new ResourceAmountCondition(fields.getPlayer("player"),
                                                                                      fields.requireType(ResourceKind.KIND, "resourceKind"),
                                                                                      fields.getComparison("comparison"),
                                                                                      fields.getInt("amount", 0)),
                             JsonTriggerTypes::writeResourceAmount);

        builder.addAction("victory", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.VICTORY),
                          (action, fields) -> writeOutcome(action, PlayerOutcome.VICTORY, fields));
        builder.addAction("defeat", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.DEFEAT),
                          (action, fields) -> writeOutcome(action, PlayerOutcome.DEFEAT, fields));
        builder.addAction("draw", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.DRAW),
                          (action, fields) -> writeOutcome(action, PlayerOutcome.DRAW, fields));
        builder.addAction("display-message", fields -> new DisplayTextAction(fields.getPlayer("player"), fields.getText("text", "")),
                          JsonTriggerTypes::writeDisplayMessage);
        builder.addAction("set-timer", fields -> new SetTimerAction(readTimer(fields), fields.getInt("amount", 0)), JsonTriggerTypes::writeSetTimer);
        builder.addAction("wait", fields -> new WaitAction(fields.getInt("amount", 0)), JsonTriggerTypes::writeWait);
        builder.addAction("repeat-trigger", fields -> RepeatTriggerAction.INSTANCE, (action, fields) -> action == RepeatTriggerAction.INSTANCE);
        builder.addAction("create-units", fields -> new CreateUnitsAction(fields.getPlayer("player"), fields.requireType(UnitType.KIND, "unitType"),
                                                                          fields.requireRegion("location"), fields.getInt("amount", 1)),
                          JsonTriggerTypes::writeCreateUnits);
        builder.addAction("remove-units", fields -> new RemoveUnitsAction(fields.getUnitFilter(),
                                                                          fields.getInt("amount", RemoveUnitsAction.ALL_UNITS)),
                          JsonTriggerTypes::writeRemoveUnits);
        builder.addAction("give-units", fields -> new GiveUnitsAction(fields.getUnitFilter(), fields.getPlayer("targetPlayer"),
                                                                      fields.getInt("amount", RemoveUnitsAction.ALL_UNITS)),
                          JsonTriggerTypes::writeGiveUnits);
        builder.addAction("move-location", fields -> new MoveRegionAction(fields.requireRegion("destination"), fields.getUnitFilter()),
                          JsonTriggerTypes::writeMoveLocation);
        builder.addAction("set-relation", fields -> new SetRelationAction(fields.getPlayer("player"), fields.getPlayer("otherPlayer"),
                                                                          readRelation(fields)),
                          JsonTriggerTypes::writeSetRelation);

        return builder;
    }

    private static int readTimer(@NotNull JsonTriggerFields fields) throws IOException {
        int timer = fields.getInt("timer", 0);

        if (timer < 0) {
            throw Exceptions.newIOException("{0}: no timer {1}.", fields.getObject().getLocation("timer"), timer);
        }

        return timer;
    }

    private static @NotNull PlayerRelation readRelation(@NotNull JsonTriggerFields fields) throws IOException {
        String name = fields.getObject().getText("relation");

        for (PlayerRelation relation : PlayerRelation.values()) {
            if (relation.name().equalsIgnoreCase(name)) {
                return relation;
            }
        }

        throw Exceptions.newIOException("{0}: unknown relation {1}.", fields.getObject().getLocation("relation"), name);
    }


    private static boolean writeElapsedTicks(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) {
        if (!(condition instanceof ElapsedTimeCondition elapsed)) {
            return false;
        }

        fields.setComparison("comparison", elapsed.getComparison());
        fields.setInt("amount", elapsed.getTime());

        return true;
    }

    private static boolean writeUnitCount(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(condition instanceof UnitCountCondition count)) {
            return false;
        }

        fields.setUnitFilter(count.getUnits());
        fields.setComparison("comparison", count.getComparison());
        fields.setInt("amount", count.getAmount());

        return true;
    }

    private static boolean writeOpponentsDefeated(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) {
        if (!(condition instanceof OpponentsDefeatedCondition defeated)) {
            return false;
        }

        fields.setPlayer("player", defeated.getPlayer());

        return true;
    }

    private static boolean writeTimer(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) {
        if (!(condition instanceof TimerCondition timer)) {
            return false;
        }

        fields.setInt("timer", timer.getTimer());
        fields.setComparison("comparison", timer.getComparison());
        fields.setInt("amount", timer.getTime());

        return true;
    }

    private static boolean writeResourceAmount(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) {
        if (!(condition instanceof ResourceAmountCondition amount)) {
            return false;
        }

        fields.setPlayer("player", amount.getPlayer());
        fields.setType("resourceKind", amount.getResourceKind());
        fields.setComparison("comparison", amount.getComparison());
        fields.setInt("amount", amount.getAmount());

        return true;
    }

    private static boolean writeOutcome(@NotNull TriggerAction action, @NotNull PlayerOutcome outcome, @NotNull JsonTriggerFieldWriter fields) {
        if (!(action instanceof OutcomeAction outcomeAction) || outcomeAction.getOutcome() != outcome) {
            return false;
        }

        fields.setPlayer("player", outcomeAction.getPlayer());

        return true;
    }

    private static boolean writeDisplayMessage(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) {
        if (!(action instanceof DisplayTextAction display)) {
            return false;
        }

        fields.setPlayer("player", display.getPlayer());
        fields.setText("text", display.getText());

        return true;
    }

    private static boolean writeSetTimer(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) {
        if (!(action instanceof SetTimerAction timer)) {
            return false;
        }

        fields.setInt("timer", timer.getTimer());
        fields.setInt("amount", timer.getTime());

        return true;
    }

    private static boolean writeWait(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) {
        if (!(action instanceof WaitAction wait)) {
            return false;
        }

        fields.setInt("amount", wait.getTime());

        return true;
    }

    private static boolean writeCreateUnits(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof CreateUnitsAction create)) {
            return false;
        }

        fields.setPlayer("player", create.getPlayer());
        fields.setType("unitType", create.getUnitType());
        fields.setRegion("location", create.getRegion());
        fields.setInt("amount", create.getCount());

        return true;
    }

    private static boolean writeRemoveUnits(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof RemoveUnitsAction remove)) {
            return false;
        }

        fields.setUnitFilter(remove.getUnits());
        fields.setInt("amount", remove.getLimit());

        return true;
    }

    private static boolean writeGiveUnits(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof GiveUnitsAction give)) {
            return false;
        }

        fields.setUnitFilter(give.getUnits());
        fields.setPlayer("targetPlayer", give.getTargetPlayer());
        fields.setInt("amount", give.getLimit());

        return true;
    }

    private static boolean writeMoveLocation(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof MoveRegionAction move)) {
            return false;
        }

        fields.setRegion("destination", move.getRegion());
        fields.setUnitFilter(move.getUnits());

        return true;
    }

    private static boolean writeSetRelation(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) {
        if (!(action instanceof SetRelationAction relation)) {
            return false;
        }

        fields.setPlayer("player", relation.getPlayer());
        fields.setPlayer("otherPlayer", relation.getOtherPlayer());
        fields.setText("relation", relation.getRelation().name().toLowerCase(Locale.ROOT));

        return true;
    }


    private final @NotNull Map<@NotNull String, @NotNull JsonConditionReader> conditionReaders;
    private final @NotNull Map<@NotNull String, @NotNull JsonConditionWriter> conditionWriters;

    private final @NotNull Map<@NotNull String, @NotNull JsonActionReader> actionReaders;
    private final @NotNull Map<@NotNull String, @NotNull JsonActionWriter> actionWriters;

    private JsonTriggerTypes(@NotNull Builder builder) {
        this.conditionReaders = Collections.unmodifiableMap(new LinkedHashMap<>(builder.conditionReaders));
        this.conditionWriters = Collections.unmodifiableMap(new LinkedHashMap<>(builder.conditionWriters));

        this.actionReaders = Collections.unmodifiableMap(new LinkedHashMap<>(builder.actionReaders));
        this.actionWriters = Collections.unmodifiableMap(new LinkedHashMap<>(builder.actionWriters));
    }

    /**
     * @return the names of the condition types in registration order, unmodifiable
     */
    public @NotNull Set<@NotNull String> getConditionNames() {
        return this.conditionReaders.keySet();
    }

    /**
     * @return the names of the action types in registration order, unmodifiable
     */
    public @NotNull Set<@NotNull String> getActionNames() {
        return this.actionReaders.keySet();
    }


    /**
     * Finds the reader of a condition type.
     *
     * @param name the type name
     * @return the reader, or {@code null} if no condition type has the name
     */
    public @Nullable JsonConditionReader findCondition(@NotNull String name) {
        return this.conditionReaders.get(name);
    }

    /**
     * Finds the writer of a condition type.
     *
     * @param name the type name
     * @return the writer, or {@code null} if no condition type has the name
     */
    public @Nullable JsonConditionWriter findConditionWriter(@NotNull String name) {
        return this.conditionWriters.get(name);
    }

    /**
     * Finds the reader of an action type.
     *
     * @param name the type name
     * @return the reader, or {@code null} if no action type has the name
     */
    public @Nullable JsonActionReader findAction(@NotNull String name) {
        return this.actionReaders.get(name);
    }

    /**
     * Finds the writer of an action type.
     *
     * @param name the type name
     * @return the writer, or {@code null} if no action type has the name
     */
    public @Nullable JsonActionWriter findActionWriter(@NotNull String name) {
        return this.actionWriters.get(name);
    }
}
