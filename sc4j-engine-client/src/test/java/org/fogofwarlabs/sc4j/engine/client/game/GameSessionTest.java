package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTranslator;
import org.fogofwarlabs.sc4j.engine.client.command.OrderAction;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests the headless game sessions under the client's commands on the skirmish map: the local player's commands reach the game at the next
 * tick through the local inputs, a replay session has no local player and no command sink, a network session over the engine lockstep session
 * runs the local player's commands after the latency, and a session of the mod's own command path applies its commands only through its
 * inputs.
 */
final class GameSessionTest {
    private static final int SCOUT_X = 400;
    private static final int SCOUT_Y = 144;
    private static final int TARGET_X = 600;
    private static final int TARGET_Y = 400;
    private static final int TICKS = 4;
    private static final int COMMAND_ID = 0;
    private static final int CAPACITY = 12;
    private static final int LATENCY_TURNS = 2;
    private static final int REPLAY_END_TICK = 10;

    @Test
    void local_session_applies_the_local_commands_at_the_next_tick() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Player local = session.getLocalPlayer();
        CommandSink sink = session.getCommandSink();

        skirmish.runTicks(TICKS);

        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertEquals(GameSession.Kind.LOCAL, session.getKind());
        Assertions.assertNotNull(local);
        Assertions.assertInstanceOf(LocalInputs.class, sink);
        Assertions.assertNotNull(scout);

        OrderedSelection selection = new OrderedSelection(CAPACITY);
        OrderAction move = new OrderAction(session.getGame(), new IssueOrderCommandType(COMMAND_ID, 0), skirmish.getScenario().getMove(), true);
        CommandTranslator translator = new CommandTranslator(local, sink, selection, new KeyBindingTable<>(),
                                                             (x, y) -> CommandTarget.at(TARGET_X, TARGET_Y));

        selection.select(scout);
        move.issue(translator, CommandTarget.at(TARGET_X, TARGET_Y), false);

        Assertions.assertEquals(1, ((LocalInputs) sink).getQueuedCount());
        Assertions.assertNotSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType(), "nothing changes before the tick");

        session.runTick();

        Assertions.assertEquals(0, ((LocalInputs) sink).getQueuedCount());
        Assertions.assertSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType());
    }

    @Test
    void replay_session_has_no_local_player_and_no_sink() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession replay = SessionFactory.createReplay(new ReplayPlayer(skirmish.getSession().getGame(), TickInputs.NONE, REPLAY_END_TICK));

        Assertions.assertEquals(GameSession.Kind.REPLAY, replay.getKind());
        Assertions.assertNull(replay.getLocalPlayer());
        Assertions.assertNull(replay.getCommandSink());

        replay.runTick();

        Assertions.assertEquals(1, skirmish.getView().getGameTime());
    }

    @Test
    void network_session_runs_the_local_commands_after_the_latency() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        Game game = skirmish.getSession().getGame();
        GameView view = skirmish.getView();
        IssueOrderCommandType orders = new IssueOrderCommandType(COMMAND_ID, 0);
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(1);
        LockstepPeer peer = new LockstepPeer(0);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(peer));
        Player local = game.getPlayer(SkirmishSessionScenario.LOCAL_SLOT);

        commands.register(orders);
        commands.freeze();

        LockstepSession lockstep = new LockstepSession(game, network.getTransport(peer), commands, SessionRoster.of(List.of(peer), List.of(local), peer),
                                                       new TurnSchedule(1, LATENCY_TURNS), null, null);
        GameSession session = SessionFactory.createNetwork(lockstep, local);
        CommandSink sink = session.getCommandSink();

        for (int tick = 0; tick < TICKS; tick++) {
            Assertions.assertTrue(session.runTick());
        }

        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        OrderAction move = new OrderAction(game, orders, skirmish.getScenario().getMove(), true);

        Assertions.assertEquals(GameSession.Kind.NETWORK, session.getKind());
        Assertions.assertSame(lockstep, session.getNetworkSession());
        Assertions.assertSame(lockstep.getOutgoingSink(), sink);
        Assertions.assertNotNull(sink);
        Assertions.assertNotNull(scout);

        selection.select(scout);
        move.issue(new CommandTranslator(local, sink, selection, new KeyBindingTable<>(), (x, y) -> CommandTarget.at(TARGET_X, TARGET_Y)),
                   CommandTarget.at(TARGET_X, TARGET_Y), false);

        for (int tick = 0; tick < LATENCY_TURNS; tick++) {
            session.runTick();
        }

        Assertions.assertNotSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType(), "the turn is in transit");

        session.runTick();

        Assertions.assertSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType());
    }

    @Test
    void a_session_of_the_mods_own_command_path_applies_its_commands_only_through_its_inputs() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Game game = skirmish.getSession().getGame();
        Player local = game.getPlayer(SkirmishSessionScenario.LOCAL_SLOT);
        LocalInputs turns = new LocalInputs();
        LocalInputs outgoing = new LocalInputs();
        GameSession session = SessionFactory.createLocal(game, local, outgoing, turns);
        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        OrderAction move = new OrderAction(game, new IssueOrderCommandType(COMMAND_ID, 0), skirmish.getScenario().getMove(), true);

        Assertions.assertEquals(GameSession.Kind.LOCAL, session.getKind());
        Assertions.assertSame(local, session.getLocalPlayer());
        Assertions.assertSame(outgoing, session.getCommandSink());
        Assertions.assertSame(turns, session.getSimulation().getInputs());
        Assertions.assertNotNull(scout);

        selection.select(scout);
        move.issue(new CommandTranslator(local, outgoing, selection, new KeyBindingTable<>(), (x, y) -> CommandTarget.at(TARGET_X, TARGET_Y)),
                   CommandTarget.at(TARGET_X, TARGET_Y), false);
        session.runTick();

        Assertions.assertEquals(1, outgoing.getQueuedCount(), "the simulation asks only the session's inputs");
        Assertions.assertNotSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType());

        move.issue(new CommandTranslator(local, turns, selection, new KeyBindingTable<>(), (x, y) -> CommandTarget.at(TARGET_X, TARGET_Y)),
                   CommandTarget.at(TARGET_X, TARGET_Y), false);
        session.runTick();

        Assertions.assertEquals(0, turns.getQueuedCount());
        Assertions.assertSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType());
    }
}
