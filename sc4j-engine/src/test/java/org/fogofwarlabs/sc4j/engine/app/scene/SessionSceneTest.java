package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.engine.client.camera.StandardCameraDriver;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that the default session scenes follow the run's engine settings: a local game starts at the game speed, and the screen's camera
 * scrolls at the scroll speed while the screen is shown, also after the scene opens again.
 */
final class SessionSceneTest {
    private static final int MAP_SIZE = 16;
    private static final int PERSON_SLOT = 0;
    private static final int COMPUTER_SLOT = 1;
    private static final long SEED = 7L;

    private static final int GAME_SPEED = 4;
    private static final int FAST = 150;
    private static final int SLOW = 50;

    private static final float PERCENT = 100f;
    private static final float TOLERANCE = 0.001f;

    /**
     * Creates games of the skirmish content on an open map: the person plays the wardens against the raiders of a computer player.
     */
    private static final class OpenMapGames implements ModGames {
        private final @NotNull SkirmishScenario content;
        private final @NotNull MapReference map;

        private final @NotNull GameDefinition definition;
        private final @NotNull CommandRegistry<CommandType<?>> commands;

        private OpenMapGames() {
            SkirmishScenario skirmish = new SkirmishScenario();

            this.content = skirmish;
            this.map     = MapReference.create("open", "open".getBytes(StandardCharsets.UTF_8));

            this.definition = skirmish.createDefinition(SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE)).build();
            this.commands   = new StandardCommands.Builder().build().getRegistry();
        }

        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return List.of(this.map);
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            throw Exceptions.newUnsupportedOperationException("The test games have no lobby maps.");
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            throw Exceptions.newUnsupportedOperationException("The test games have no setup codec.");
        }

        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            return Game.create(this.definition, setup);
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            return this.commands;
        }

        @Override
        public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
            return new GameSetup.Builder(map)
                    .addPlayer(new PlayerSlot(PERSON_SLOT, ControllerKind.HUMAN, PERSON_SLOT, PERSON_SLOT, this.content.getWardens()))
                    .addPlayer(new PlayerSlot(COMPUTER_SLOT, ControllerKind.COMPUTER, COMPUTER_SLOT, COMPUTER_SLOT, this.content.getRaiders()))
                    .setSeed(seed)
                    .build();
        }
    }

    private static @NotNull StandardGameScene createGameScene(@NotNull StandardClientScenario scenario, @NotNull OpenMapGames games) {
        return new StandardGameScene(scenario.getStandard(), games.createSetup(games.getMaps().getFirst(), SEED));
    }

    private static @NotNull ContinuousScrollRate findScrollRate(@NotNull SessionScene scene) {
        StandardCameraDriver driver = Assertions.assertInstanceOf(StandardCameraDriver.class, scene.getScreen().getCameraDriver());

        return Assertions.assertInstanceOf(ContinuousScrollRate.class, driver.getScrollRate());
    }

    private static void assertScrollSpeed(int percent, @NotNull ContinuousScrollRate rate, @NotNull String message) {
        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_KEY_SPEED * percent / PERCENT, rate.getKeySpeed(), TOLERANCE, message);
        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_EDGE_SPEED * percent / PERCENT, rate.getEdgeSpeed(), TOLERANCE, message);
    }

    @Test
    void game_scene_starts_at_the_game_speed_of_the_settings(@TempDir @NotNull Path storage) throws IOException, ModException {
        OpenMapGames games = new OpenMapGames();

        try (StandardClientScenario scenario = new StandardClientScenario(storage, games)) {
            StandardGameScene scene = createGameScene(scenario, games);

            scenario.getSettings().set(EngineSettings.GAME_SPEED, GAME_SPEED);
            scenario.start(scene);

            Assertions.assertEquals(GAME_SPEED, scene.getPacer().getSpeed());
        }
    }

    @Test
    void camera_follows_the_scroll_speed_of_the_shown_screen_only(@TempDir @NotNull Path storage) throws IOException, ModException {
        OpenMapGames games = new OpenMapGames();

        try (StandardClientScenario scenario = new StandardClientScenario(storage, games)) {
            SettingValues settings = scenario.getSettings();
            StandardGameScene scene = createGameScene(scenario, games);

            settings.set(EngineSettings.SCROLL_SPEED, FAST);
            scenario.start(scene);

            ContinuousScrollRate first = findScrollRate(scene);

            assertScrollSpeed(FAST, first, "The opened screen scrolls at the scroll speed.");

            settings.set(EngineSettings.SCROLL_SPEED, SLOW);

            assertScrollSpeed(SLOW, first, "The shown screen takes a changed scroll speed at once.");

            scene.open(scenario.getClient());

            ContinuousScrollRate second = findScrollRate(scene);

            settings.set(EngineSettings.SCROLL_SPEED, FAST);

            Assertions.assertNotSame(first, second);
            assertScrollSpeed(FAST, second, "The screen of the scene opened again follows the scroll speed.");
            assertScrollSpeed(SLOW, first, "The replaced screen no longer follows the scroll speed.");
        }
    }
}
