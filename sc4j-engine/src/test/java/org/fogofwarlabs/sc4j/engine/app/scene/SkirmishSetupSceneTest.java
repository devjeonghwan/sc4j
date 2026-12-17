package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Tests that the engine default game setup starts no game for a mod without maps.
 */
final class SkirmishSetupSceneTest {
    @Test
    void skirmish_setup_scene_starts_no_game_without_maps(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (StandardClientScenario scenario = new StandardClientScenario(storage)) {
            SceneClient client = scenario.getClient();
            SkirmishSetupScene scene = new SkirmishSetupScene(scenario.getStandard());

            scenario.start(scene);
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0));

            Assertions.assertNull(client.getScenes().getPendingScene());
            Assertions.assertSame(scene, client.getScenes().getScene());
        }
    }
}
