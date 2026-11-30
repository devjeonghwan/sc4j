package org.fogofwarlabs.sc4j.engine.rollback;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the effect journal: an effect plays once even when its loop runs again, an effect a loop that ran again no longer has is cancelled,
 * a confirmed loop's effects are forgotten, and an effect of a confirmed loop plays without being kept.
 */
final class FrameEffectsTest {
    private static final int FIRST_LOOP = 10;
    private static final int SECOND_LOOP = 11;
    private static final @NotNull String SOURCE = "unit";
    private static final @NotNull String READY = "ready";
    private static final @NotNull String ATTACKED = "attacked";

    /**
     * Logs when it plays and when it is cancelled.
     */
    private static final class LoggedEffect implements FrameEffect {
        private final @NotNull List<@NotNull String> log;
        private final @NotNull String name;

        private LoggedEffect(@NotNull List<@NotNull String> log, @NotNull String name) {
            this.log  = log;
            this.name = name;
        }

        @Override
        public void play() {
            this.log.add("play " + this.name);
        }

        @Override
        public void cancel() {
            this.log.add("cancel " + this.name);
        }
    }

    @Test
    void submit_should_skip_an_effect_that_a_loop_run_again_submits_again() {
        FrameEffects effects = new FrameEffects();
        List<String> log = new ArrayList<>();

        Assertions.assertTrue(effects.submit(FIRST_LOOP, SOURCE, READY, new LoggedEffect(log, "first")));
        effects.endFrame(FIRST_LOOP);
        effects.rollback(FIRST_LOOP);
        Assertions.assertFalse(effects.submit(FIRST_LOOP, SOURCE, READY, new LoggedEffect(log, "again")));
        effects.endFrame(FIRST_LOOP);

        Assertions.assertEquals(List.of("play first"), log);
        Assertions.assertEquals(1, effects.getSkippedCount());
        Assertions.assertEquals(1, effects.getPendingCount());
    }

    @Test
    void end_frame_should_cancel_the_effects_a_loop_run_again_no_longer_has() {
        FrameEffects effects = new FrameEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_LOOP, SOURCE, READY, new LoggedEffect(log, "ready"));
        effects.endFrame(FIRST_LOOP);
        effects.submit(SECOND_LOOP, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));
        effects.endFrame(SECOND_LOOP);
        effects.rollback(FIRST_LOOP);
        effects.submit(FIRST_LOOP, SOURCE, READY, new LoggedEffect(log, "ready again"));
        effects.endFrame(FIRST_LOOP);
        effects.endFrame(SECOND_LOOP);

        Assertions.assertEquals(List.of("play ready", "play attacked", "cancel attacked"), log);
        Assertions.assertEquals(1, effects.getCancelledCount());
        Assertions.assertEquals(1, effects.getPendingCount());
    }

    @Test
    void confirm_should_forget_the_effects_of_confirmed_loops() {
        FrameEffects effects = new FrameEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_LOOP, SOURCE, READY, new LoggedEffect(log, "ready"));
        effects.submit(SECOND_LOOP, SOURCE, READY, new LoggedEffect(log, "next"));
        effects.confirm(SECOND_LOOP);
        effects.submit(FIRST_LOOP, SOURCE, READY, new LoggedEffect(log, "late"));

        Assertions.assertEquals(List.of("play ready", "play next", "play late"), log);
        Assertions.assertEquals(1, effects.getPendingCount());
        Assertions.assertEquals(SECOND_LOOP, effects.getConfirmedLoops());
    }
}
