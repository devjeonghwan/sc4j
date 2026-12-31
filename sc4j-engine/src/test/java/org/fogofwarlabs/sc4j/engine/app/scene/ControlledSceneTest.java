package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Tests the engine default game and replay scenes in a client with a control.
 */
final class ControlledSceneTest {
    private static final int TICKS = 40;
    private static final int FRAME_LIMIT = 1000;
    private static final @NotNull String BACK_TIME = "0:01";
    private static final @NotNull LaunchRequest CONTROLLED = new LaunchRequest.Builder().setControlPort(0).build();

    private static @NotNull SimulationControl getSimulation(@NotNull GameSceneScenario scenario) {
        return Objects.requireNonNull(scenario.getClient().findControl()).getSimulation();
    }

    private static @NotNull SimulationAdvance advance(@NotNull GameSceneScenario scenario, int ticks) throws IOException {
        SimulationAdvance advance = new SimulationAdvance.Builder(ticks).build();

        getSimulation(scenario).advance(advance);

        for (int frame = 0; frame < FRAME_LIMIT && !advance.isDone(); frame++) {
            scenario.runFrame(0);
        }

        Assertions.assertTrue(advance.isDone(), "the advance ends");

        return advance;
    }

    @Test
    void a_decided_local_game_ends_as_outcome(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage, CONTROLLED)) {
            StandardGameScene scene = scenario.startGame();
            Game game = Objects.requireNonNull(scene.findGame());

            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance(scenario, 1).findStop());

            game.getOutcome().decide(game.getPlayer(GameSceneScenario.PERSON_SLOT), PlayerOutcome.VICTORY);
            game.getOutcome().decide(game.getPlayer(GameSceneScenario.RAIDER_SLOT), PlayerOutcome.DEFEAT);

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance(scenario, TICKS).findStop());
            Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, Objects.requireNonNull(getSimulation(scenario).findEnd()).getReason());
        }
    }

    @Test
    void a_game_scene_that_fails_behind_the_loading_scene_ends_with_an_error(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage, CONTROLLED)) {
            StandardClient standard = scenario.getStandard();
            StandardMenuScene menu = scenario.addMenu();
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            SimulationControl simulation = getSimulation(scenario);

            scenario.getLook().setCommandCardFailing(true);
            scenario.getClient().start(started -> new StandardLoadingScene(standard, setup, new StandardGameScene(standard, setup)));

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance(scenario, 1).findStop());

            for (int frame = 0; frame < FRAME_LIMIT && scenario.getScene() != menu; frame++) {
                scenario.runFrame(0);
            }

            Assertions.assertSame(menu, scenario.getScene());
            Assertions.assertEquals(SimulationControl.State.ENDED, simulation.getState());
            Assertions.assertEquals(SimulationEnd.ERROR_REASON, Objects.requireNonNull(simulation.findEnd()).getReason());
            Assertions.assertFalse(simulation.isClockHeld());
        }
    }

    @Test
    void a_seek_back_keeps_the_replay_without_an_end(@TempDir @NotNull Path storage) throws IOException, ModException {
        Path replay;

        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();

            for (int tick = 2; tick <= TICKS * 2; tick++) {
                scenario.runFrame(tick * GameSceneScenario.TICK_MILLISECONDS);
            }

            scene.leave();

            try (Stream<Path> files = Files.list(scenario.getReplaysDirectory())) {
                List<Path> replays = files.toList();

                replay = replays.getFirst();
            }
        }

        try (GameSceneScenario scenario = new GameSceneScenario(storage, CONTROLLED)) {
            StandardReplayScene scene = scenario.startReplay(replay);
            ReplayPlayer player = scene.getPlayer();
            SimulationControl simulation = getSimulation(scenario);

            Assertions.assertEquals(TICKS, advance(scenario, TICKS).getTicksRun());

            scenario.typeLine("/seek " + BACK_TIME);

            for (int frame = 0; frame < FRAME_LIMIT && player.isSeeking(); frame++) {
                scenario.runFrame(0);
            }

            Assertions.assertTrue(player.getTick() < TICKS);
            Assertions.assertNull(simulation.findEnd());
            Assertions.assertEquals(SimulationControl.State.HELD, simulation.getState());

            int before = player.getTick();

            Assertions.assertEquals(1, advance(scenario, 1).getTicksRun());
            Assertions.assertEquals(before + 1, player.getTick());
        }
    }
}
