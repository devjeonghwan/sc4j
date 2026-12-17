package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that the engine default game setup starts no game for a mod without maps.
 */
final class SkirmishSetupSceneTest {
    @Test
    void skirmish_setup_scene_starts_no_game_without_maps(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             BitmapFont font = ClientLaunchScenario.createFont(canvas);
             SceneClient client = ClientLaunchScenario.createClient(host, canvas);
             StandardClient standard = StandardClientScenario.createMapless(client, font)) {
            SkirmishSetupScene scene = new SkirmishSetupScene(standard);

            client.start(started -> scene);
            client.runFrame(0, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0));

            Assertions.assertNull(client.getScenes().getPendingScene());
            Assertions.assertSame(scene, client.getScenes().getScene());
        }
    }
}
