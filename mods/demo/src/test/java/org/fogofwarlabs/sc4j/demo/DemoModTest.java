package org.fogofwarlabs.sc4j.demo;

import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.engine.mod.host.JarModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the demo booted by the engine's mod host: its jar plays a headless computer game to its end and writes its replay, a headless run of
 * that replay reproduces the state hash of every game loop, its tool lists its maps, and it refuses a headless run of an unknown map and of a
 * damaged replay. (A run with a window opens the demo's client; its scenes are tested offscreen.)
 */
final class DemoModTest {
    private static final @NotNull String SEED = "20261107";
    private static final @NotNull LaunchRequest HEADLESS = new LaunchRequest.Builder().setHeadless(true).build();

    @Test
    void a_headless_game_of_the_jar_writes_a_replay_that_reproduces_every_game_loop(@TempDir @NotNull Path directory) throws IOException, ModException,
                                                                                                                             SettingValuesException {
        Path liveHashes = directory.resolve("live-hashes.txt");
        Path replayHashes = directory.resolve("replay-hashes.txt");
        Path replay;

        try (ModHost host = openJar(directory, DemoHeadlessRunner.SEED_ARGUMENT, SEED, DemoHeadlessRunner.FRAME_HASHES_ARGUMENT, liveHashes.toString())) {
            host.launch(HEADLESS);
            replay = host.getRun().getContext().getFiles().resolve(DemoHeadlessRunner.REPLAY_PATH);
        }

        Assertions.assertTrue(Files.isRegularFile(replay));

        try (ModHost host = openJar(directory, DemoHeadlessRunner.FRAME_HASHES_ARGUMENT, replayHashes.toString())) {
            ReplayRequest request = ReplayRequest.find(replay, host.getRun().getReplayFormats());

            Assertions.assertNotNull(request, "the demo reads its own replay");
            host.launch(new LaunchRequest.Builder().setHeadless(true).setReplay(request).build());
        }

        List<String> live = Files.readAllLines(liveHashes);

        Assertions.assertFalse(live.isEmpty());
        Assertions.assertEquals(live, Files.readAllLines(replayHashes));
    }

    @Test
    void the_demo_refuses_an_unknown_map_and_a_damaged_replay(@TempDir @NotNull Path directory) throws IOException, ManifestException, ModException,
                                                                                                        SettingValuesException {
        Path damaged = Files.write(directory.resolve("damaged.sc4r"), new byte[]{'S', 'C', '4', 'R', 0, 1, 0, 0, 0, 0});

        try (ModHost host = TestModHost.open(TestModHost.readManifest(DemoMod.class), new DemoMod(), directory, DemoHeadlessRunner.MAP_ARGUMENT,
                                             "Nowhere")) {
            Assertions.assertThrows(ModException.class, () -> host.launch(HEADLESS));
        }

        try (ModHost host = TestModHost.open(TestModHost.readManifest(DemoMod.class), new DemoMod(), directory)) {
            ReplayRequest request = ReplayRequest.find(damaged, host.getRun().getReplayFormats());

            Assertions.assertNotNull(request, "the damaged replay starts like an engine replay");
            Assertions.assertThrows(ModException.class, () -> host.launch(new LaunchRequest.Builder().setHeadless(true).setReplay(request).build()));
            Assertions.assertEquals(0, host.runTool(DemoMod.MAPS_TOOL, List.of()));
        }
    }

    private static @NotNull ModHost openJar(@NotNull Path directory, @NotNull String @NotNull ... arguments) throws IOException, ModException,
                                                                                                                    SettingValuesException {
        return ModHost.open(JarModSource.read(DemoTestResources.getModJar()), TestModHost.createOptions(directory).setArguments(List.of(arguments)).build());
    }
}
