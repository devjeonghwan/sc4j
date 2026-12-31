package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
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
 * Tests which input of the person at the window reaches a client with a control.
 */
final class PersonInputFilterTest {
    private static final int TICK_MILLISECONDS = 10;

    private static @NotNull InputEvent createKey(InputEvent.@NotNull Type type, @NotNull Key key) {
        return InputEvent.createKey(type, key, 0);
    }

    private static @NotNull GameSession createSession(@NotNull SceneClient client) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();
        Game game = Game.create(new GameDefinition.Builder().build(), setup);
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        return SessionFactory.createLocal(client.getWork(), game, commands, game.getPlayers().getFirst());
    }

    @Test
    void only_input_that_starts_while_the_time_follows_the_host_should_pass(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        LaunchRequest request = new LaunchRequest.Builder().setControlPort(0).build();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, request, canvas);
             GameSession session = createSession(client)) {
            ClientControl control = Objects.requireNonNull(client.findControl());
            PersonInputFilter filter = new PersonInputFilter(control);

            Assertions.assertTrue(filter.accept(createKey(InputEvent.Type.KEY_PRESSED, Key.Q)), "no game is held");
            Assertions.assertTrue(filter.accept(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 1, 1, false)));

            control.getSimulation().show(session, new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS)));

            Assertions.assertFalse(filter.accept(createKey(InputEvent.Type.KEY_PRESSED, Key.W)));
            Assertions.assertFalse(filter.accept(InputEvent.createCharacterTyped('w')));
            Assertions.assertTrue(filter.accept(createKey(InputEvent.Type.KEY_RELEASED, Key.Q)), "its press passed");
            Assertions.assertTrue(filter.accept(InputEvent.createButtonReleased(PointerButton.LEFT, 0, 1, 1)), "its press passed");

            control.getSimulation().release();

            Assertions.assertFalse(filter.accept(createKey(InputEvent.Type.KEY_RELEASED, Key.W)), "its press was dropped");
            Assertions.assertTrue(filter.accept(InputEvent.createCharacterTyped('w')));

            control.getSimulation().leave();
        }
    }
}
