package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Tests that a {@link SceneSession} measures the session it holds, shows it on the stage of the client and closes the sessions it owns, but not a
 * shared session.
 */
final class SceneSessionTest {
    private static final int TICK_MILLISECONDS = 10;

    private static final @NotNull LaunchRequest CONTROLLED = new LaunchRequest.Builder().setControlPort(0).build();

    private static @NotNull GameSession createSession(@NotNull WorkScope parent) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();
        Game game = Game.create(new GameDefinition.Builder().build(), setup);
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        return SessionFactory.createLocal(parent, game, commands, game.getPlayers().getFirst());
    }

    @Test
    void open_should_close_the_owned_session_it_replaces(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            SceneSession held = new SceneSession(client);
            GameSession first = createSession(client.getWork());
            GameSession second = createSession(client.getWork());

            held.open(first, pacer);
            held.open(first, pacer);

            Assertions.assertFalse(first.getWork().isClosed(), "a session opened again stays open");
            Assertions.assertTrue(held.getProfile().isMeasuring());
            Assertions.assertTrue(client.getProfile().isSessionRunning());

            held.open(second, pacer);

            Assertions.assertTrue(first.getWork().isClosed(), "the replaced owned session is closed");
            Assertions.assertSame(second, held.findSession());

            held.close();

            Assertions.assertTrue(second.getWork().isClosed());
            Assertions.assertFalse(held.getProfile().isMeasuring());
            Assertions.assertFalse(client.getProfile().isSessionRunning());
        }
    }

    @Test
    void open_shared_should_leave_the_shared_session_open(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas);
             GameSession shared = createSession(client.getWork())) {
            SceneSession held = new SceneSession(client);
            GameSession owned = createSession(client.getWork());

            held.open(owned, pacer);
            held.openShared(shared, pacer);

            Assertions.assertTrue(owned.getWork().isClosed(), "the owned session the shared one replaced is closed");
            Assertions.assertSame(shared, held.findSession());

            held.close();

            Assertions.assertFalse(shared.getWork().isClosed(), "the owner of the shared session closes it");
        }
    }

    @Test
    void open_should_show_the_session_without_a_change_of_its_pace(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            GameStage stage = client.getStage();
            SceneSession held = new SceneSession(client);
            GameSession session = createSession(client.getWork());

            held.open(session, pacer);

            Assertions.assertSame(session, stage.findSession());
            Assertions.assertFalse(pacer.isHeld());
            Assertions.assertFalse(client.isTimeHeld());

            session.getGame().getOutcome().decide(session.getGame().getPlayer(0), PlayerOutcome.VICTORY);
            client.runFrame(TICK_MILLISECONDS, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

            Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, Objects.requireNonNull(stage.findEnd()).getReason());
            Assertions.assertEquals(TICK_MILLISECONDS, client.getTime(), "the client time is the host time");
            Assertions.assertFalse(pacer.isHeld(), "the game is not held after its end");

            held.close();

            Assertions.assertNull(stage.findSession());
        }
    }

    @Test
    void open_should_hold_the_session_when_the_client_has_a_control(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, CONTROLLED, canvas)) {
            GameStage stage = client.getStage();
            SceneSession held = new SceneSession(client);
            GameSession session = createSession(client.getWork());

            held.open(session, pacer);

            Assertions.assertSame(session, stage.findSession());
            Assertions.assertTrue(pacer.isHeld(), "the game starts held");

            held.leave();

            Assertions.assertNull(stage.findSession());
            Assertions.assertFalse(pacer.isHeld(), "the pacer is not held after the game is left");
            Assertions.assertEquals(SimulationEnd.LEFT_REASON, Objects.requireNonNull(stage.findEnd()).getReason());

            held.close();
        }
    }

    @Test
    void end_should_end_the_shown_game(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        SimulationEnd end = new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).build();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            GameStage stage = client.getStage();
            SceneSession held = new SceneSession(client);
            GameSession session = createSession(client.getWork());

            held.end(end);

            Assertions.assertNull(stage.findEnd(), "no session is held");

            held.open(session, new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS)));
            held.end(end);

            Assertions.assertSame(end, stage.findEnd());
            Assertions.assertSame(session, stage.findSession());

            held.close();
        }
    }

    @Test
    void close_should_not_end_the_session_another_holder_shows(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            GameStage stage = client.getStage();
            SceneSession previous = new SceneSession(client);
            SceneSession next = new SceneSession(client);
            GameSession shown = createSession(client.getWork());

            previous.open(createSession(client.getWork()), new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS)));
            next.open(shown, new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS)));
            previous.end(new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).build());
            previous.close();

            Assertions.assertSame(shown, stage.findSession());
            Assertions.assertNull(stage.findEnd());

            next.close();

            Assertions.assertNull(stage.findSession());
        }
    }
}
