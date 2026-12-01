package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.AnimationScenario;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Jump;
import org.fogofwarlabs.sc4j.engine.animation.instruction.PlaySound;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the standard sound effects: the sounds the animations of the current tick play, each with its source entity and the source's position.
 */
final class StandardSoundEffectsTest {
    private static final int CALL_STACK_CAPACITY = 1;
    private static final int FIRST_X = 10;
    private static final int FIRST_Y = 20;
    private static final int SECOND_X = 30;
    private static final int SECOND_Y = 40;
    private static final @NotNull SoundType CLICK = new SoundType(ContentId.of("test", "click"));
    private static final @NotNull SoundType BELL = new SoundType(ContentId.of("test", "bell"));

    @Test
    void play_sound_should_keep_the_sounds_of_the_current_tick_with_source_and_position() {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationServices services = new AnimationServices.Builder().add(SoundEffects.class, sounds).build();
        AnimationScenario scenario = new AnimationScenario(AnimationScenario.createProgram(List.of(new PlaySound(CLICK), new PlaySound(BELL),
                                                                                                   new Wait(1), new Jump(0))),
                                                           services, CALL_STACK_CAPACITY);
        Simulation simulation = new Simulation(scenario.getGame());
        Unit first = scenario.spawnUnit(FIRST_X, FIRST_Y);
        Unit second = scenario.spawnUnit(SECOND_X, SECOND_Y);

        simulation.tick();

        Assertions.assertEquals(0, sounds.getTick());
        Assertions.assertEquals(4, sounds.getCount());
        Assertions.assertSame(first, sounds.getSource(0));
        Assertions.assertSame(CLICK, sounds.getSound(0));
        Assertions.assertEquals(FIRST_X, sounds.getX(0));
        Assertions.assertEquals(FIRST_Y, sounds.getY(0));
        Assertions.assertSame(BELL, sounds.getSound(1));
        Assertions.assertSame(second, sounds.getSource(2));
        Assertions.assertEquals(SECOND_X, sounds.getX(3));
        Assertions.assertEquals(SECOND_Y, sounds.getY(3));

        simulation.tick();

        Assertions.assertEquals(1, sounds.getTick());
        Assertions.assertEquals(4, sounds.getCount());

        sounds.clear();

        Assertions.assertEquals(0, sounds.getCount());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> sounds.getSource(0));
    }
}
