package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.animation.AnimationEffects;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.Image;
import org.fogofwarlabs.sc4j.engine.content.definition.ImageProperties;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ImageType;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.pack.PackContentReader;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.random.RandomState;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Tests the engine-only animation smoke run: a standard pack written by the test, one sprite sheet, one animation set and one JSON animation
 * with waits, a random wait, a random jump loop and a call, played on one pooled image for a fixed number of frames
 * without any mod.
 */
final class StandardAnimationSystemTest {
    private static final long SEED = 0x5eed_0e4aL;
    private static final int FRAME_COUNT = 40;
    private static final int SNAPSHOT_FRAME = 14;
    private static final int IMAGE_LIMIT = 4;
    private static final int CALL_STACK_CAPACITY = 1;
    private static final int FRAME_SIZE = 2;
    private static final int FRAME_COLUMNS = 4;
    private static final int OPAQUE = 0xFF000000;
    private static final int RED_SHIFT = 16;
    private static final int LAST_FRAME = FRAME_COLUMNS - 1;

    private static final @NotNull String PACK_MANIFEST = """
                                                         {"format": 1, "namespace": "test", "spriteSheets": {"soldier": "units/soldier.json"}, "content": "content.json"}
                                                         """;
    private static final @NotNull String PACK_CONTENT = """
                                                        {"format": 1, "animationKinds": ["idle", "walk"], "animationSets": ["soldier"],
                                                         "images": {"soldier": {"animationSet": "soldier"}}}
                                                        """;
    private static final @NotNull String SOLDIER_DEFINITION = """
                                                              {
                                                                "image": "soldier.png", "frameWidth": 2, "frameHeight": 2, "columns": 4, "rows": 1, "anchor": {"x": 1, "y": 1},
                                                                "animations": {
                                                                  "idle": [{"frame": 0}, {"wait": 2}, {"frame": 1}, {"waitRandom": [1, 3]}, {"randomJump": "walk", "chance": 96},
                                                                           {"jump": "idle"}],
                                                                  "walk": [{"frame": 2}, {"call": "step"}, {"frame": 3}, {"attack": "primary"}, {"wait": 1}, {"jump": "idle"}],
                                                                  "step": [{"wait": 2}, {"return": true}]
                                                                }
                                                              }
                                                              """;

    private static final int @NotNull [] EXPECTED_FRAMES = {0, 0, 1, 0, 0, 1, 1, 1, 2, 2, 3, 0, 0, 1, 2, 2, 3, 0, 0, 1,
                                                            0, 0, 1, 0, 0, 1, 0, 0, 1, 1, 1, 0, 0, 1, 2, 2, 3, 0, 0, 1};
    private static final int @NotNull [] EXPECTED_POSITIONS = {2, 2, 4, 2, 2, 4, 4, 4, 13, 13, 11, 2, 2, 4, 13, 13, 11, 2, 2, 4,
                                                               2, 2, 4, 2, 2, 4, 2, 2, 4, 4, 4, 2, 2, 4, 13, 13, 11, 2, 2, 4};
    private static final int EXPECTED_DRAWS = 17;
    private static final @NotNull List<@NotNull String> EXPECTED_EFFECTS = List.of("11: weapon 1 0", "17: weapon 1 0", "37: weapon 1 0");

    /**
     * Records the effects an animation asks for.
     */
    private static final class RecordingEffects implements AnimationEffects {
        private final @NotNull List<@NotNull String> calls;
        private @Nullable Game game;

        private RecordingEffects() {
            this.calls = new ArrayList<>();
            this.game  = null;
        }

        @Override
        public void playSound(@NotNull Image image, @NotNull SoundType sound) {
            this.calls.add(this.getGameTime() + ": sound " + image.getIndex() + " " + sound.getId().getName());
        }

        @Override
        public void spawnOverlay(@NotNull Image image, @NotNull ImageType imageType, int offsetX, int offsetY) {
            this.calls.add(this.getGameTime() + ": overlay " + image.getIndex() + " " + imageType.getId().getName());
        }

        @Override
        public void fireWeapon(@NotNull Image image, int weaponSlot, int instructionLimit) {
            this.calls.add(this.getGameTime() + ": weapon " + image.getIndex() + " " + weaponSlot);
        }

        @Override
        public void move(@NotNull Image image, int distance) {
            this.calls.add(this.getGameTime() + ": move " + image.getIndex() + " " + distance);
        }

        private long getGameTime() {
            Game running = this.game;

            return running != null ? running.getClock().getGameTime() : -1L;
        }
    }

    /**
     * Holds the observations of one run.
     */
    private static final class Run {
        private final int @NotNull [] frames;
        private final int @NotNull [] positions;
        private final long @NotNull [] hashes;
        private final @NotNull RandomState random;
        private final @NotNull List<@NotNull String> effects;

        private Run(int @NotNull [] frames, int @NotNull [] positions, long @NotNull [] hashes, @NotNull RandomState random,
                    @NotNull List<@NotNull String> effects) {
            this.frames    = frames;
            this.positions = positions;
            this.hashes    = hashes;
            this.random    = random;
            this.effects   = effects;
        }
    }

    @Test
    void standard_pack_animation_runs_with_fixed_frames_waits_and_hash(@TempDir Path packFolder) throws IOException {
        writePack(packFolder);

        try (PackAssets pack = PackAssets.open(packFolder)) {
            SpriteSheet sheet = pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("soldier"));
            Run first = run(pack);
            Run second = run(pack);

            Assertions.assertEquals(FRAME_COLUMNS, sheet.getFrameCount());
            Assertions.assertEquals(OPAQUE | LAST_FRAME << RED_SHIFT, sheet.getColor().getValue(sheet.getFrame(LAST_FRAME).getPixelOffset()));
            Assertions.assertArrayEquals(EXPECTED_FRAMES, first.frames, () -> "frames " + Arrays.toString(first.frames));
            Assertions.assertArrayEquals(EXPECTED_POSITIONS, first.positions, () -> "positions " + Arrays.toString(first.positions));
            Assertions.assertEquals(drawRandom(EXPECTED_DRAWS), first.random);
            Assertions.assertEquals(EXPECTED_EFFECTS, first.effects, () -> "effects " + first.effects);
            Assertions.assertArrayEquals(first.hashes, second.hashes);
            Assertions.assertArrayEquals(first.frames, second.frames);
        }
    }

    @Test
    void standard_pack_animation_restored_from_a_state_snapshot_continues_with_the_same_frames(@TempDir Path packFolder) throws IOException {
        writePack(packFolder);

        try (PackAssets pack = PackAssets.open(packFolder)) {
            Game captured = createGame(pack, new RecordingEffects());
            Simulation capturedSimulation = new Simulation(captured);
            long[] expected = new long[FRAME_COUNT - SNAPSHOT_FRAME];
            long[] restoredHashes = new long[FRAME_COUNT - SNAPSHOT_FRAME];

            for (int frame = 0; frame < SNAPSHOT_FRAME; frame++) {
                capturedSimulation.tick();
            }

            StateSnapshot snapshot = StateSnapshot.capture(captured);
            Game restored = createGame(pack, new RecordingEffects());
            Simulation restoredSimulation = new Simulation(restored);

            for (int frame = 0; frame < expected.length; frame++) {
                capturedSimulation.tick();
                expected[frame] = captured.computeStateHash();
            }

            snapshot.restore(restored);

            for (int frame = 0; frame < restoredHashes.length; frame++) {
                restoredSimulation.tick();
                restoredHashes[frame] = restored.computeStateHash();
            }

            Assertions.assertArrayEquals(expected, restoredHashes);
            Assertions.assertEquals(EXPECTED_POSITIONS[FRAME_COUNT - 1],
                                    restored.getSystem(AnimationSystem.KEY).getState().getPosition(restored.getPool(Image.KIND).getFirstUsed().getIndex()));
        }
    }

    private static @NotNull Run run(@NotNull PackAssets pack) throws IOException {
        RecordingEffects effects = new RecordingEffects();
        Game game = createGame(pack, effects);
        Simulation simulation = new Simulation(game);
        AnimationSystem animations = game.getSystem(AnimationSystem.KEY);
        Image image = game.getPool(Image.KIND).getFirstUsed();
        int[] frames = new int[FRAME_COUNT];
        int[] positions = new int[FRAME_COUNT];
        long[] hashes = new long[FRAME_COUNT];

        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            simulation.tick();

            frames[frame]    = image.getFrameIndex();
            positions[frame] = animations.getState().getPosition(image.getIndex());
            hashes[frame]    = game.computeStateHash();
        }

        return new Run(frames, positions, hashes, game.getRandom().saveState(), List.copyOf(effects.calls));
    }

    /**
     * Returns the state of the engine default generator of the runs' seed after a number of draws.
     */
    private static @NotNull RandomState drawRandom(int draws) {
        PcgRandom random = new PcgRandom(SEED, PcgRandom.DEFAULT_STREAM);

        random.setActive(true);

        for (int draw = 0; draw < draws; draw++) {
            random.next();
        }

        return random.saveState();
    }

    /**
     * Creates the game of one run: the pack's content with its animations, the animation system and one soldier image playing the idle
     * animation. Every game reads the pack's content again into its own content.
     */
    private static @NotNull Game createGame(@NotNull PackAssets pack, @NotNull RecordingEffects effects) throws IOException {
        GameDefinition.Builder builder = new GameDefinition.Builder().addEntityKind(Image.KIND)
                                                                     .setPoolCapacity(Image.KIND, IMAGE_LIMIT)
                                                                     .useSystem(AnimationSystem.KEY,
                                                                                setup -> new StandardAnimationSystem(effects, CALL_STACK_CAPACITY))
                                                                     .addTickPhase(AnimationSystem.KEY);

        PackContentReader.read(pack, builder.getContent()).register(builder.getContent());

        GameDefinition definition = builder.build();
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .setSeed(SEED)
                                                                                       .build();
        Game game = Game.create(definition, setup);
        AnimationSystem animations = game.getSystem(AnimationSystem.KEY);
        AnimationLibrary library = game.getContent().getDefinition().getAnimations();
        AnimationKind idle = library.getKinds().find(ContentId.of("test", "idle"));
        ImageType soldierType = game.getContent().getDefinition().getTypes(ImageType.KIND).get(ContentId.of("test", "soldier"));
        AnimationSet soldier = library.getSets().find(ContentId.of("test", "soldier"));
        Image image = game.getPool(Image.KIND).allocate();

        Assertions.assertNotNull(idle);
        Assertions.assertNotNull(soldier);
        Assertions.assertNotNull(image);

        effects.game = game;
        Assertions.assertSame(soldier, game.getContent().getTable(ImageType.KIND).get(ImageProperties.ANIMATION_SET, soldierType), "the image type names the soldier set");
        image.setType(soldierType);

        Assertions.assertTrue(animations.play(image, idle));

        return game;
    }

    private static void writePack(@NotNull Path packFolder) throws IOException {
        BufferedImage picture = new BufferedImage(FRAME_SIZE * FRAME_COLUMNS, FRAME_SIZE, BufferedImage.TYPE_INT_ARGB);

        for (int x = 0; x < picture.getWidth(); x++) {
            for (int y = 0; y < picture.getHeight(); y++) {
                picture.setRGB(x, y, OPAQUE | x / FRAME_SIZE << RED_SHIFT);
            }
        }

        Files.createDirectories(packFolder.resolve("units"));
        Files.writeString(packFolder.resolve("pack.json"), PACK_MANIFEST, StandardCharsets.UTF_8);
        Files.writeString(packFolder.resolve("content.json"), PACK_CONTENT, StandardCharsets.UTF_8);
        Files.writeString(packFolder.resolve("units/soldier.json"), SOLDIER_DEFINITION, StandardCharsets.UTF_8);
        ImageIO.write(picture, "png", packFolder.resolve("units/soldier.png").toFile());
    }
}
