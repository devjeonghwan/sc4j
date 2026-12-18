package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the engine default loading scene: it draws the look's picture of the local player's faction and hands over to the game scene, which
 * creates the game, only after a frame of it is drawn, it closes a scene it never handed over to, also when the client closes while the switch
 * to it still waits, and it closes a game scene that fails to open and shows the main menu again.
 */
final class StandardLoadingSceneTest {
    private static final int FAILED_FRAMES = 4;

    /**
     * Counts how often it is closed, fails to open if asked to and shows nothing.
     */
    private static final class ClosedScene implements ClientScene {
        private final boolean failing;

        private int closeCount;

        private ClosedScene(boolean failing) {
            this.failing = failing;
        }

        @Override
        public void open(@NotNull SceneClient context) throws IOException {
            if (this.failing) {
                throw new IOException("The scene fails to open.");
            }
        }

        @Override
        public void update(long time) {
        }

        @Override
        public void draw(@NotNull Canvas surface) {
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            return false;
        }

        @Override
        public void close() {
            this.closeCount++;
        }
    }


    @Test
    void loading_scene_hands_over_to_the_game_after_its_first_drawn_frame(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardClient standard = scenario.getStandard();
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            StandardGameScene game = new StandardGameScene(standard, setup);
            StandardLoadingScene loading = new StandardLoadingScene(standard, setup, game);

            scenario.getClient().start(started -> loading);
            scenario.runFrame(0);

            Assertions.assertSame(loading, scenario.getScene());
            Assertions.assertNull(game.getGame(), "the game is not created before a loading frame is drawn");
            Assertions.assertEquals(List.of(scenario.getContent().getWardens()), scenario.getLook().getLoadingPictures(),
                                    "the loading scene draws the picture of the person's faction");

            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);
            scenario.runFrame(2 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertSame(game, scenario.getScene(), "the loading scene hands over to the game");
            Assertions.assertNotNull(game.getGame(), "the game scene creates the game when it opens");
        }
    }

    @Test
    void loading_scene_closes_the_scene_it_never_handed_over_to(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            ClosedScene next = new ClosedScene(false);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);

            scenario.getClient().start(started -> loading);
            scenario.runFrame(0);
            loading.close();
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertEquals(1, next.closeCount, "the loading scene closes the next scene once");
            Assertions.assertNull(scenario.getClient().getScenes().getPendingScene(), "a closed loading scene hands over to nothing");
        }
    }

    @Test
    void loading_scene_closes_the_scene_whose_switch_still_waits_when_the_client_closes(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                               ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            ClosedScene next = new ClosedScene(false);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);

            scenario.getClient().start(started -> loading);
            scenario.runFrame(0);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertSame(next, scenario.getClient().getScenes().getPendingScene(), "the switch to the next scene waits");

            scenario.getClient().getScenes().close();

            Assertions.assertEquals(1, next.closeCount, "the loading scene closes the waiting scene once");
        }
    }

    @Test
    void loading_scene_leaves_the_scene_it_handed_over_to_open(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            ClosedScene next = new ClosedScene(false);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);

            scenario.getClient().start(started -> loading);

            for (int frame = 0; frame < FAILED_FRAMES; frame++) {
                scenario.runFrame(frame * GameSceneScenario.TICK_MILLISECONDS);
            }

            Assertions.assertSame(next, scenario.getScene(), "the loading scene hands over to the next scene");
            Assertions.assertEquals(0, next.closeCount, "the loading scene leaves the scene it handed over to open");

            scenario.getClient().getScenes().close();

            Assertions.assertEquals(1, next.closeCount, "the switcher closes the current scene once");
        }
    }

    @Test
    void loading_scene_closes_a_scene_that_fails_to_open_and_shows_the_main_menu(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                        ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardMenuScene menu = scenario.addMenu();
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            ClosedScene next = new ClosedScene(true);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);

            scenario.getClient().start(started -> loading);

            for (int frame = 0; frame < FAILED_FRAMES; frame++) {
                scenario.runFrame(frame * GameSceneScenario.TICK_MILLISECONDS);
            }

            Assertions.assertSame(menu, scenario.getScene(), "a scene that fails to open returns to the main menu");
            Assertions.assertEquals(1, next.closeCount, "the loading scene closes the scene that failed to open once");
        }
    }

    @Test
    void loading_an_unreadable_saved_game_shows_the_main_menu_again(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardClient standard = scenario.getStandard();
            StandardMenuScene menu = scenario.addMenu();
            Path save = Files.writeString(storage.resolve("unreadable.save"), "not a saved game");
            StandardGameScene game = new StandardGameScene(standard, save);
            StandardLoadingScene loading = new StandardLoadingScene(standard, "Unreadable", List.of(), game);

            scenario.getClient().start(started -> loading);

            for (int frame = 0; frame < FAILED_FRAMES; frame++) {
                scenario.runFrame(frame * GameSceneScenario.TICK_MILLISECONDS);
            }

            Assertions.assertSame(menu, scenario.getScene(), "a saved game that cannot be loaded returns to the main menu");
            Assertions.assertNull(game.getGame(), "the unreadable saved game creates no game");
        }
    }
}
