package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.trigger.action.*;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ConstantCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ElapsedTimeCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.TimerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the engine default trigger system in an engine-only game: annihilation defeats a player without units and makes the last player win,
 * elimination counts buildings only, timers, waits and messages run in order, repeating triggers run again, units are created, given away
 * and removed in an area, the mod's own conditions and actions run with their own fields, a game supplies its own timers, also timers in game
 * seconds that the elapsed-time condition reads, records the game changes take effect on the next run, and the engine actions run on the
 * execution state a game keeps in its own memory.
 */
final class StandardTriggerSystemTest {
    private static final int UNIT_LIMIT = 16;
    private static final int HOLDING_AMOUNT = 2;
    private static final int MOUNT_COUNT = 1;
    private static final int TICKS_PER_SECOND = 4;

    private static final int FLAGS_FIELD = 0;
    private static final int CURSOR_FIELD = 1;
    private static final int WAIT_FIELD = 2;
    private static final int FIELD_COUNT = 3;
    private static final int WAITING_FLAG = 1;
    private static final int REPEATING_FLAG = 2;
    private static final int DONE_FLAG = 4;
    private static final int MEMORY_PLAYERS = 2;

    /**
     * A condition of a mod with its own field: it holds when its amount is the holding amount.
     */
    private static final class HoldingCondition implements TriggerCondition {
        private final int amount;

        private HoldingCondition(int amount) {
            this.amount = amount;
        }

        @Override
        public boolean test(@NotNull TriggerContext context) {
            return this.amount == HOLDING_AMOUNT;
        }
    }

    /**
     * An action of a mod with its own field: it logs its text with the player of the running trigger.
     */
    private static final class EventAction implements TriggerAction {
        private final @NotNull List<@NotNull String> events;
        private final @NotNull String text;

        private EventAction(@NotNull List<@NotNull String> events, @NotNull String text) {
            this.events = events;
            this.text   = text;
        }

        @Override
        public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
            this.events.add("mod " + trigger.getPlayer().getIndex() + " " + this.text);

            return true;
        }
    }

    /**
     * Timers that live in the game's own state, outside the trigger system.
     */
    private static final class MemoryTimers implements TriggerTimers {
        private final int @NotNull [] memory;

        private MemoryTimers(int count) {
            this.memory = new int[count];
        }

        @Override
        public int getCount() {
            return this.memory.length;
        }

        @Override
        public int get(int timer) {
            return this.memory[timer];
        }

        @Override
        public void set(int timer, int time) {
            this.memory[timer] = Math.max(0, time);
        }


        @Override
        public void countDown(int ticks) {
            for (int timer = 0; timer < this.memory.length; timer++) {
                this.memory[timer] = Math.max(0, this.memory[timer] - ticks);
            }
        }
    }

    /**
     * Timers in game seconds of {@value #TICKS_PER_SECOND} ticks, keeping the ticks of the running second.
     */
    private static final class SecondTimers implements TriggerTimers {
        private final int @NotNull [] seconds;
        private int secondTicks;

        private SecondTimers(int count) {
            this.seconds     = new int[count];
            this.secondTicks = 0;
        }

        @Override
        public int getCount() {
            return this.seconds.length;
        }

        @Override
        public int get(int timer) {
            return this.seconds[timer];
        }

        @Override
        public void set(int timer, int time) {
            this.seconds[timer] = Math.max(0, time);
        }

        @Override
        public int getElapsedTime(@NotNull Game game) {
            return game.getClock().getGameTime() / TICKS_PER_SECOND;
        }


        @Override
        public void countDown(int ticks) {
            this.secondTicks += ticks;

            int passed = this.secondTicks / TICKS_PER_SECOND;

            this.secondTicks %= TICKS_PER_SECOND;

            for (int timer = 0; timer < this.seconds.length; timer++) {
                this.seconds[timer] = Math.max(0, this.seconds[timer] - passed);
            }
        }
    }

    /**
     * The execution state of one trigger for one player in the game's own memory: flags, action cursor and wait in three consecutive values.
     */
    private static final class MemoryRunningTrigger implements RunningTrigger {
        private final @NotNull Trigger trigger;
        private final @NotNull Player player;

        private final int @NotNull [] memory;
        private final int offset;

        private MemoryRunningTrigger(@NotNull Trigger trigger, @NotNull Player player, int @NotNull [] memory, int offset) {
            this.trigger = trigger;
            this.player  = player;

            this.memory = memory;
            this.offset = offset;
        }

        @Override
        public @NotNull Trigger getTrigger() {
            return this.trigger;
        }

        @Override
        public @NotNull Player getPlayer() {
            return this.player;
        }

        @Override
        public int getActionIndex() {
            return this.memory[this.offset + CURSOR_FIELD];
        }

        @Override
        public void setActionIndex(int actionIndex) {
            this.memory[this.offset + CURSOR_FIELD] = actionIndex;
        }

        @Override
        public boolean isWaiting() {
            return this.hasFlag(WAITING_FLAG);
        }

        @Override
        public int getWaitRemaining() {
            return this.memory[this.offset + WAIT_FIELD];
        }

        @Override
        public void setWait(boolean waiting, int waitRemaining) {
            this.setFlag(WAITING_FLAG, waiting);

            this.memory[this.offset + WAIT_FIELD] = waitRemaining;
        }

        @Override
        public boolean isRepeating() {
            return this.hasFlag(REPEATING_FLAG);
        }

        @Override
        public void setRepeating(boolean repeating) {
            this.setFlag(REPEATING_FLAG, repeating);
        }

        @Override
        public boolean isDone() {
            return this.hasFlag(DONE_FLAG);
        }

        @Override
        public void setDone(boolean done) {
            this.setFlag(DONE_FLAG, done);
        }

        private boolean hasFlag(int flag) {
            return (this.memory[this.offset + FLAGS_FIELD] & flag) != 0;
        }

        private void setFlag(int flag, boolean set) {
            int flags = this.memory[this.offset + FLAGS_FIELD];

            this.memory[this.offset + FLAGS_FIELD] = set ? flags | flag : flags & ~flag;
        }
    }

    /**
     * One condition and one action that the game rewrites while it runs.
     */
    private static final class GameRecords implements TriggerRecords {
        private @NotNull TriggerCondition condition;
        private @NotNull TriggerAction action;

        private GameRecords(@NotNull TriggerCondition condition, @NotNull TriggerAction action) {
            this.condition = condition;
            this.action    = action;
        }

        @Override
        public int getConditionCount() {
            return 1;
        }

        @Override
        public @NotNull TriggerCondition getCondition(int index) {
            return this.condition;
        }

        @Override
        public int getActionCount() {
            return 1;
        }

        @Override
        public @NotNull TriggerAction getAction(int index) {
            return this.action;
        }
    }

    private final @NotNull UnitType tower;
    private final @NotNull UnitType soldier;
    private final @NotNull List<@NotNull String> events;

    StandardTriggerSystemTest() {
        this.tower   = new UnitType(ContentId.of("test", "tower"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));
        this.events  = new ArrayList<>();
    }

    @Test
    void annihilated_players_lose_and_the_last_player_wins() {
        Game game = this.createGame(StandardTriggerUtils.createAnnihilation());
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);
        GameOutcome outcome = game.getOutcome();
        Unit soldier = this.createUnit(game, 1, this.soldier, 50, 50);

        this.createUnit(game, 0, this.tower, 10, 10);
        this.runTicks(game, 3);

        Assertions.assertEquals(PlayerOutcome.PLAYING, outcome.getOutcome(game.getPlayer(0)));
        Assertions.assertFalse(outcome.isGameOver());
        Assertions.assertEquals(4, triggers.getRunningTriggers().size());

        game.getSystem(CombatSystem.KEY).dealDamage(soldier, Integer.MAX_VALUE, null);
        this.runTicks(game, 2);

        Assertions.assertEquals(PlayerOutcome.DEFEAT, outcome.getOutcome(game.getPlayer(1)));
        Assertions.assertEquals(PlayerOutcome.VICTORY, outcome.getOutcome(game.getPlayer(0)));
        Assertions.assertEquals(PlayerOutcome.PLAYING, outcome.getOutcome(game.getPlayer(2)));
        Assertions.assertTrue(outcome.isGameOver());
        Assertions.assertEquals(List.of("outcome 1 DEFEAT", "outcome 0 VICTORY"), this.events);
    }

    @Test
    void eliminated_players_lose_without_buildings() {
        Game game = this.createGame(StandardTriggerUtils.createElimination());

        this.createUnit(game, 0, this.tower, 10, 10);
        this.createUnit(game, 1, this.soldier, 50, 50);
        this.runTicks(game, 1);

        Assertions.assertEquals(PlayerOutcome.DEFEAT, game.getOutcome().getOutcome(game.getPlayer(1)));
    }

    @Test
    void timers_waits_and_messages_run_in_order() {
        Trigger timed = new Trigger.Builder().addPlayer(0)
                                             .addCondition(new ElapsedTimeCondition(Comparison.AT_LEAST, 2))
                                             .addAction(new SetTimerAction(1, 5))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "started"))
                                             .addAction(new WaitAction(3))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "waited"))
                                             .build();
        Trigger onTimer = new Trigger.Builder().addPlayer(0)
                                               .setRepeating(true)
                                               .addCondition(new ElapsedTimeCondition(Comparison.AT_LEAST, 3))
                                               .addCondition(new TimerCondition(1, Comparison.EXACTLY, 0))
                                               .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "timer"))
                                               .build();
        Game game = this.createGame(List.of(timed, onTimer));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of("message 0 started"), this.events);
        Assertions.assertEquals(5, triggers.getTimers().get(1));

        this.runTicks(game, 3);

        Assertions.assertEquals(List.of("message 0 started", "message 0 waited"), this.events);

        this.runTicks(game, 4);

        Assertions.assertEquals(List.of("message 0 started", "message 0 waited", "message 0 timer", "message 0 timer", "message 0 timer"),
                                this.events);
        Assertions.assertTrue(triggers.getRunningTriggers().get(0).isDone());
        Assertions.assertFalse(triggers.getRunningTriggers().get(1).isDone());
        Assertions.assertEquals(StandardTriggerSystem.DEFAULT_TIMER_COUNT, triggers.getTimers().getCount());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> triggers.getTimers().get(StandardTriggerSystem.DEFAULT_TIMER_COUNT));
    }

    @Test
    void repeat_trigger_action_makes_a_trigger_fire_again() {
        Trigger once = new Trigger.Builder().addPlayer(0).addAction(new DisplayTextAction(PlayerSelector.CURRENT, "once")).build();
        Trigger repeated = new Trigger.Builder().addPlayer(1)
                                                .addAction(RepeatTriggerAction.INSTANCE)
                                                .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "again"))
                                                .build();
        Game game = this.createGame(List.of(once, repeated));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);

        this.runTicks(game, 3);

        Assertions.assertEquals(List.of("message 0 once", "message 1 again", "message 1 again", "message 1 again"), this.events);
        Assertions.assertTrue(triggers.getRunningTriggers().get(0).isDone());
        Assertions.assertTrue(triggers.getRunningTriggers().get(1).isRepeating());
        Assertions.assertFalse(triggers.getRunningTriggers().get(1).isDone());
    }

    @Test
    void unit_actions_create_give_and_remove_units_in_an_area() {
        RectangleRegion area = new RectangleRegion("camp", 0, 0, 99, 99);
        TriggerUnitFilter soldiers = new TriggerUnitFilter(PlayerSelector.CURRENT, this.soldier, null, area);
        Trigger create = new Trigger.Builder().addPlayer(0)
                                              .addAction(new CreateUnitsAction(PlayerSelector.CURRENT, this.soldier, area, 3))
                                              .addAction(new GiveUnitsAction(soldiers, PlayerSelector.ofSlot(1), 1))
                                              .addAction(new RemoveUnitsAction(soldiers, RemoveUnitsAction.ALL_UNITS))
                                              .build();
        Trigger count = new Trigger.Builder().addPlayer(1)
                                             .addCondition(new UnitCountCondition(soldiers, Comparison.EXACTLY, 1))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "given"))
                                             .build();
        Game game = this.createGame(List.of(create, count));
        Player first = game.getPlayer(0);
        Player second = game.getPlayer(1);

        this.runTicks(game, 1);

        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, first, this.soldier));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, second, this.soldier));
        Assertions.assertEquals(List.of("message 1 given"), this.events);
        Assertions.assertTrue(area.contains(50, 50));
        Assertions.assertFalse(area.contains(100, 50));
    }

    @Test
    void mod_conditions_and_actions_run_with_their_own_fields() {
        Trigger holding = new Trigger.Builder().addPlayer(0)
                                               .addCondition(new HoldingCondition(HOLDING_AMOUNT))
                                               .addAction(new EventAction(this.events, "held"))
                                               .build();
        Trigger failing = new Trigger.Builder().addPlayer(1)
                                               .addCondition(new HoldingCondition(HOLDING_AMOUNT + 1))
                                               .addAction(new EventAction(this.events, "failed"))
                                               .build();
        Game game = this.createGame(List.of(holding, failing));

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of("mod 0 held"), this.events);
    }

    @Test
    void a_game_supplies_its_own_timers() {
        MemoryTimers timers = new MemoryTimers(2);
        Trigger timed = new Trigger.Builder().addPlayer(0).addAction(new SetTimerAction(1, 5)).build();
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTrigger(timed).setTimers(timers));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);

        this.runTicks(game, 1);

        Assertions.assertSame(timers, triggers.getTimers());
        Assertions.assertEquals(5, timers.get(1));

        this.runTicks(game, 2);

        Assertions.assertEquals(3, timers.get(1));
    }

    @Test
    void timers_in_game_seconds_count_seconds_and_give_the_elapsed_time_in_seconds() {
        SecondTimers timers = new SecondTimers(1);
        Trigger timed = new Trigger.Builder().addPlayer(0).addAction(new SetTimerAction(0, 2)).build();
        Trigger late = new Trigger.Builder().addPlayer(0)
                                            .addCondition(new ElapsedTimeCondition(Comparison.AT_LEAST, 2))
                                            .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "two seconds"))
                                            .build();
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTrigger(timed).addTrigger(late).setTimers(timers));

        this.runTicks(game, TICKS_PER_SECOND + 1);

        Assertions.assertEquals(1, timers.get(0), "a second of ticks counts the timer down by one");
        Assertions.assertEquals(List.of(), this.events);

        this.runTicks(game, TICKS_PER_SECOND);

        Assertions.assertEquals(0, timers.get(0));
        Assertions.assertEquals(List.of("message 0 two seconds"), this.events);
    }

    @Test
    void records_the_game_changes_take_effect_on_the_next_run() {
        GameRecords records = new GameRecords(ConstantCondition.NEVER, new DisplayTextAction(PlayerSelector.CURRENT, "fired"));
        Trigger rewritten = new Trigger.Builder().addPlayer(0).setRepeating(true).setRecords(records).build();
        Game game = this.createGame(List.of(rewritten));

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of(), this.events);

        records.condition = ConstantCondition.ALWAYS;
        this.runTicks(game, 1);
        records.action = new DisplayTextAction(PlayerSelector.CURRENT, "changed");
        this.runTicks(game, 1);

        Assertions.assertEquals(List.of("message 0 fired", "message 0 changed"), this.events);
        Assertions.assertThrows(IllegalStateException.class,
                                () -> new Trigger.Builder().setRecords(records).addCondition(ConstantCondition.ALWAYS).build());
    }

    @Test
    void a_game_keeps_the_execution_state_of_its_triggers_in_its_own_memory() {
        Trigger waiting = new Trigger.Builder().addPlayer(0)
                                               .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "first"))
                                               .addAction(new WaitAction(2))
                                               .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "second"))
                                               .build();
        Trigger repeated = new Trigger.Builder().addPlayer(1)
                                                .addAction(RepeatTriggerAction.INSTANCE)
                                                .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "again"))
                                                .build();
        int[] memory = new int[2 * MEMORY_PLAYERS * FIELD_COUNT];
        int repeatedOffset = (MEMORY_PLAYERS + 1) * FIELD_COUNT;
        RunningTriggerFactory factory = (trigger, triggerIndex, player) -> {
            int offset = (triggerIndex * MEMORY_PLAYERS + player.getIndex()) * FIELD_COUNT;

            memory[offset + FLAGS_FIELD] = trigger.isRepeating() ? REPEATING_FLAG : 0;

            return new MemoryRunningTrigger(trigger, player, memory, offset);
        };
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTrigger(waiting).addTrigger(repeated).setRunningTriggerFactory(factory));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);

        this.runTicks(game, 1);

        Assertions.assertInstanceOf(MemoryRunningTrigger.class, triggers.getRunningTriggers().get(0));
        Assertions.assertEquals(WAITING_FLAG, memory[FLAGS_FIELD], "the wait action waits in the game's memory");
        Assertions.assertEquals(1, memory[CURSOR_FIELD]);
        Assertions.assertEquals(2, memory[WAIT_FIELD]);
        Assertions.assertEquals(REPEATING_FLAG, memory[repeatedOffset + FLAGS_FIELD], "the repeat action sets the game's flag");

        this.runTicks(game, 2);

        Assertions.assertEquals(DONE_FLAG, memory[FLAGS_FIELD]);
        Assertions.assertEquals(0, memory[CURSOR_FIELD]);
        Assertions.assertEquals(List.of("message 0 first", "message 1 again", "message 1 again", "message 0 second", "message 1 again"), this.events);

        long hash = game.computeStateHash();

        memory[FLAGS_FIELD]  = 0;
        memory[CURSOR_FIELD] = 2;

        Assertions.assertEquals(hash, game.computeStateHash(), "the game's own state covers its running triggers");

        this.events.clear();
        this.runTicks(game, 1);

        Assertions.assertEquals(List.of("message 0 second", "message 1 again"), this.events, "the run resumes at the cursor the game wrote");
        Assertions.assertEquals(DONE_FLAG, memory[FLAGS_FIELD]);
    }

    private void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private @NotNull Unit createUnit(@NotNull Game game, int player, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(player), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame(@NotNull List<@NotNull Trigger> triggers) {
        return this.createGame(new StandardTriggerSystem.Builder().addTriggers(triggers));
    }

    private @NotNull Game createGame(StandardTriggerSystem.@NotNull Builder triggers) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(TriggerSystem.KEY, context -> triggers.build())
                .addHook(StandardTriggerSystem.MESSAGE, context -> (player, text) -> this.events.add("message " + player.getIndex() + " " + text))
                .addHook(GameOutcome.PLAYER_DECIDED, context -> (player, outcome) -> this.events.add("outcome " + player.getIndex() + " " + outcome))
                .addTickPhase(TriggerSystem.KEY);

        builder.getContent().register(this.tower, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 100)
                                                                                             .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                             .build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 10).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, 0, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
