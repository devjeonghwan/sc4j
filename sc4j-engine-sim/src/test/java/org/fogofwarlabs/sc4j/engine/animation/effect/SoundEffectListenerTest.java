package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationScenario;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.animation.instruction.PlaySound;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.PositionedEntity;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the sound effect listener: it submits each sound of a tick with its source entity and its occurrence to the simulation's effect journal,
 * which plays it once also when a restore runs the tick again and plays equal sounds of one source in one tick each, hands the player the values
 * taken when the sound was raised, submits the sounds of a setup tick for the next play step, and clears the sounds after each tick and on a
 * restore.
 */
final class SoundEffectListenerTest {
    private static final int CALL_STACK_CAPACITY = 1;
    private static final int UNIT_X = 10;
    private static final int UNIT_Y = 20;
    private static final int MOVED_X = 30;
    private static final int WAIT_TICKS = 5;
    private static final @NotNull SoundType CLICK = new SoundType(ContentId.of("test", "click"));
    private static final @NotNull String CLICK_AT_UNIT = "click " + UNIT_X + " " + UNIT_Y;

    @Test
    void on_tick_should_submit_each_sound_once_when_a_restore_runs_the_tick_again() throws IOException {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        TickEffects journal = simulation.getEffects();
        List<String> played = new ArrayList<>();
        List<Entity> sources = new ArrayList<>();
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        Unit unit = scenario.spawnUnit(UNIT_X, UNIT_Y);

        simulation.addTickListener(new SoundEffectListener(journal, effect -> {
            sources.add(effect.getSource());
            played.add(describe(effect));
        }));
        snapshot.capture(scenario.getGame());
        simulation.tick();

        Assertions.assertEquals(List.of(), played, "the sound waits for the play step");

        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT), played);
        Assertions.assertEquals(List.of(unit), sources, "the player gets the entity whose animation made the sound");
        Assertions.assertEquals(0, sounds.getCount());

        simulation.restore(snapshot);
        simulation.tick();
        simulation.tick();
        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT), played);
        Assertions.assertEquals(1, journal.getPlayedCount());
        Assertions.assertEquals(1, journal.getSkippedCount());
        Assertions.assertEquals(0, journal.getCancelledCount());
        Assertions.assertEquals(0, sounds.getCount());
    }

    @Test
    void on_tick_should_play_equal_sounds_of_one_source_in_one_tick_once_each_across_a_restore() throws IOException {
        StandardSoundEffects sounds = new StandardSoundEffects();
        List<AnimationInstruction> instructions = List.of(new PlaySound(CLICK), new PlaySound(CLICK), new Wait(WAIT_TICKS), End.INSTANCE);
        AnimationScenario scenario = createScenario(sounds, instructions, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        TickEffects journal = simulation.getEffects();
        List<String> played = new ArrayList<>();
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        scenario.spawnUnit(UNIT_X, UNIT_Y);
        simulation.addTickListener(new SoundEffectListener(journal, effect -> played.add(describe(effect))));
        snapshot.capture(scenario.getGame());
        simulation.tick();
        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT, CLICK_AT_UNIT), played, "both sounds of the tick play");

        simulation.restore(snapshot);
        simulation.tick();
        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT, CLICK_AT_UNIT), played, "the tick that runs again plays neither sound twice");
        Assertions.assertEquals(2, journal.getPlayedCount());
        Assertions.assertEquals(2, journal.getSkippedCount());
        Assertions.assertEquals(0, journal.getCancelledCount());
    }

    @Test
    void on_tick_should_hand_the_player_the_values_taken_when_the_sound_was_raised() {
        SoundValueTaker taker = (game, animated, sound) -> sound.getId().getName() + " voice " +
                                                           ((PositionedEntity) animated.getEntity()).getPositionX();
        StandardSoundEffects sounds = new StandardSoundEffects(taker);
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        List<String> voices = new ArrayList<>();
        Unit unit = scenario.spawnUnit(UNIT_X, UNIT_Y);

        simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), effect -> voices.add(effect.requireValues(String.class))));
        simulation.tick();
        unit.setPosition(MOVED_X, UNIT_Y);
        simulation.getEffects().play();

        Assertions.assertEquals(List.of("click voice " + UNIT_X), voices, "the values are those of the sound's tick");
    }

    @Test
    void on_setup_tick_should_submit_the_sounds_of_the_setup_tick_for_the_next_play_step() {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING_AND_SETUP);
        Simulation simulation = new Simulation(scenario.getGame());
        TickEffects journal = simulation.getEffects();
        List<String> played = new ArrayList<>();
        List<Entity> sources = new ArrayList<>();
        Unit unit = scenario.spawnUnit(UNIT_X, UNIT_Y);

        simulation.addTickListener(new SoundEffectListener(journal, effect -> {
            sources.add(effect.getSource());
            played.add(describe(effect));
        }));
        simulation.setupTick();

        Assertions.assertEquals(List.of(), played, "the sound waits for the play step");
        Assertions.assertEquals(0, sounds.getCount());
        Assertions.assertEquals(0, journal.getPendingCount(), "the sound of a setup tick is final");
        Assertions.assertEquals(1, journal.play());
        Assertions.assertEquals(List.of(CLICK_AT_UNIT), played);
        Assertions.assertEquals(List.of(unit), sources);

        simulation.tick();

        Assertions.assertEquals(0, journal.play(), "the animation waits in the first tick");
        Assertions.assertEquals(0, journal.getSkippedCount());
    }

    @Test
    void on_restore_should_clear_the_sounds_of_the_rolled_back_tick() {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        SoundEffectListener listener = new SoundEffectListener(simulation.getEffects(), effect -> Assertions.fail("played " + effect));

        scenario.spawnUnit(UNIT_X, UNIT_Y);
        simulation.tick();

        Assertions.assertEquals(1, sounds.getCount());

        listener.onRestore(scenario.getGame(), 0);

        Assertions.assertEquals(0, sounds.getCount());
    }

    private static @NotNull AnimationScenario createScenario(@NotNull StandardSoundEffects sounds, @NotNull PhaseSchedule schedule) {
        return createScenario(sounds, List.of(new PlaySound(CLICK), new Wait(WAIT_TICKS), End.INSTANCE), schedule);
    }

    private static @NotNull AnimationScenario createScenario(@NotNull StandardSoundEffects sounds,
                                                             @NotNull List<@NotNull AnimationInstruction> instructions,
                                                             @NotNull PhaseSchedule schedule) {
        AnimationProgram program = AnimationScenario.createProgram(instructions);
        AnimationServices services = new AnimationServices.Builder().add(SoundEffects.class, sounds).build();
        StandardAnimationSystem.Builder animations = new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding())
                                                                                          .setServices(services)
                                                                                          .setCallStackCapacity(CALL_STACK_CAPACITY);

        return new AnimationScenario(program, animations, schedule);
    }

    private static @NotNull String describe(@NotNull SoundEffect effect) {
        return effect.getSound().getId().getName() + " " + effect.getX() + " " + effect.getY();
    }
}
