package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests that a {@link SimulationControl} holds the shown game and the client time, runs the ticks of an advance and tells how games end.
 */
final class SimulationControlTest {
    private static final long CLOCK_START = SimulationControl.CLOCK_START_MILLISECONDS;

    private static final int TICK_MILLISECONDS = 42;
    private static final int LONG_TICK_MILLISECONDS = 100;
    private static final int FILM_TICKS_PER_SECOND = 24;
    private static final long SECOND_MILLISECONDS = 1000L;
    private static final long FRAME_MILLISECONDS = 16L;
    private static final int FRAME_LIMIT = 1000;

    private static final int TICKS = 5;
    private static final int LOADING_FRAMES = 7;
    private static final int REPLAY_TICKS = 6;
    private static final int SEEK_TICK = 4;

    private static final @NotNull SystemKey<UnsavedSystem> KEY = SystemKey.of("unsaved", UnsavedSystem.class);

    /**
     * Runs the frames of a client: moves the host time, updates the pacer of the played session and notes which frames are drawn. It fails after
     * {@value #FRAME_LIMIT} frames, so a test that runs frames until something happens ends.
     */
    private static final class FrameLoop {
        private final @NotNull SimulationControl control;

        private @Nullable GameSession session;
        private @Nullable SimulationPacer pacer;

        private long hostTime;
        private long time;

        private int frames;
        private int drawnFrames;

        private FrameLoop(@NotNull SimulationControl control) {
            this.control = control;

            this.session = null;
            this.pacer   = null;

            this.hostTime = 0L;
            this.time     = 0L;

            this.frames      = 0;
            this.drawnFrames = 0;
        }

        /**
         * Plays a session from the next update on and shows it to the control.
         */
        private void play(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
            this.session = session;
            this.pacer   = pacer;

            this.control.show(session, pacer);
        }

        private void runFrame() {
            GameSession playing = this.session;

            this.runFrame(playing == null ? () -> {
            } : () -> this.update(playing));
        }

        /**
         * Runs one frame with an update of the caller.
         */
        private void runFrame(@NotNull Runnable update) {
            Assertions.assertTrue(this.frames < FRAME_LIMIT, "the loop ends in time");

            this.hostTime += FRAME_MILLISECONDS;

            this.control.beginFrame(this.hostTime);

            this.time = this.control.getTime(this.hostTime);

            update.run();

            this.control.endUpdate();

            this.frames++;

            if (this.control.isFrameDrawn()) {
                this.drawnFrames++;
            }

            this.control.endFrame();
        }

        /**
         * Updates the played session as its scene does.
         */
        private void update(@NotNull GameSession playing) {
            SimulationPacer current = this.pacer;

            if (playing.getDriver() instanceof ReplayPlayer player) {
                player.update(FRAME_MILLISECONDS);
            } else if (current != null) {
                current.update(FRAME_MILLISECONDS, playing::runTick);
            }
        }

        /**
         * Asks for an advance and runs frames until it is done.
         */
        private @NotNull SimulationAdvance advance(@NotNull SimulationAdvance advance) {
            this.control.advance(advance);

            while (!advance.isDone()) {
                this.runFrame();
            }

            return advance;
        }

        private @NotNull SimulationAdvance advance(int ticks) {
            return this.advance(new SimulationAdvance.Builder(ticks).build());
        }
    }

    /**
     * Notes the ticks and the ends a control tells.
     */
    private static final class ControlLog implements SimulationControlListener {
        private final @NotNull List<@NotNull Integer> ticks;
        private final @NotNull List<@NotNull String> ends;

        private ControlLog() {
            this.ticks = new ArrayList<>();
            this.ends  = new ArrayList<>();
        }

        @Override
        public void onTick(int tick) {
            this.ticks.add(tick);
        }

        @Override
        public void onEnded(@NotNull SimulationEnd end) {
            this.ends.add(end.getReason());
        }
    }

    /**
     * Contributes to the state hash but writes no snapshot, so its game cannot snapshot.
     */
    private static final class UnsavedSystem implements GameSystem, StateHashContributor {
        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(1);
        }
    }

    /**
     * Runs every tick of a simulation it is asked for.
     */
    private static final class OpenDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        private OpenDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }

        @Override
        public boolean runTick() {
            this.simulation.tick();

            return true;
        }
    }

    private static @NotNull Game createGame() {
        return createGame(new GameDefinition.Builder().build());
    }

    private static @NotNull Game createGame(@NotNull GameDefinition definition) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(definition, setup);
    }

    private static @NotNull CommandRegistry<CommandType<?>> createCommands() {
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        return commands;
    }

    private static @NotNull GameSession createLocal() {
        Game game = createGame();

        return SessionFactory.createLocal(new DirectWorkService().getRoot(), game, createCommands(), game.getPlayer(0));
    }

    private static @NotNull GameSession createNetwork(@NotNull SimulationDriver driver) {
        Game game = driver.getSimulation().getGame();

        return SessionFactory.createNetwork(new DirectWorkService().getRoot(), driver, createCommands(), game.getPlayer(0), new LocalInputs(), null);
    }

    /**
     * Creates a replay session of a game without commands that seeks back by a restart.
     */
    private static @NotNull GameSession createReplay() throws IOException {
        GameDefinition definition = new GameDefinition.Builder().useSystem(KEY, context -> new UnsavedSystem()).build();
        ReplayStart.Factory starts = () -> new ReplayStart(new Simulation(createGame(definition)), TickInputs.NONE, ReplayEnd.atTick(REPLAY_TICKS));
        ReplayPlayer player = new ReplayPlayer(starts, ReplayPlayer.PauseMode.NO_TICKS, REPLAY_TICKS);

        return SessionFactory.createReplay(new DirectWorkService().getRoot(), player, createCommands());
    }

    private static @NotNull SimulationPacer createPacer() {
        return new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));
    }

    /**
     * Creates a frame loop that plays a new local game, held and asked for its first tick.
     */
    private static @NotNull FrameLoop startLocal(@NotNull SimulationPacer pacer) {
        FrameLoop loop = new FrameLoop(new SimulationControl(true));

        loop.play(createLocal(), pacer);
        loop.runFrame();

        return loop;
    }

    private static void decide(@NotNull GameSession session, @NotNull PlayerOutcome outcome) {
        session.getGame().getOutcome().decide(session.getGame().getPlayer(0), outcome);
    }

    @Test
    void advance_should_run_the_ticks_and_leave_the_game_held() {
        FrameLoop loop = startLocal(createPacer());
        ControlLog log = new ControlLog();

        loop.control.addListener(log);

        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertEquals(0, loop.control.getTick());

        int drawnBefore = loop.drawnFrames;
        int framesBefore = loop.frames;
        SimulationAdvance advance = loop.advance(TICKS);

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(TICKS, advance.getTicksRun());
        Assertions.assertEquals(TICKS, loop.control.getTick());
        Assertions.assertEquals(List.of(1, 2, 3, 4, 5), log.ticks);
        Assertions.assertEquals(TICKS, loop.frames - framesBefore, "one frame runs one tick");
        Assertions.assertEquals(1, loop.drawnFrames - drawnBefore, "only the last frame of the advance is drawn");
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertNull(loop.control.findAdvance());

        loop.runFrame();

        Assertions.assertEquals(TICKS, loop.control.getTick());
        Assertions.assertEquals(CLOCK_START + TICKS * TICK_MILLISECONDS, loop.time, "the client time stands while the game is held");
        Assertions.assertThrows(IllegalStateException.class, () -> loop.control.advance(advance), "an advance serves one request");
    }

    @Test
    void advance_should_move_the_clock_by_the_tick_length_in_slices() {
        FrameLoop loop = startLocal(new SimulationPacer(TickRate.ofMilliseconds(LONG_TICK_MILLISECONDS)));
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();
        List<Long> times = new ArrayList<>();
        List<Integer> ticks = new ArrayList<>();

        loop.control.advance(advance);

        while (!advance.isDone()) {
            loop.runFrame();
            times.add(loop.time - CLOCK_START);
            ticks.add(loop.control.getTick());
        }

        Assertions.assertEquals(List.of(42L, 84L, 100L), times);
        Assertions.assertEquals(List.of(0, 0, 1), ticks, "the tick runs with the last slice");
    }

    @Test
    void advance_should_keep_the_fractions_of_the_tick_lengths() {
        FrameLoop loop = startLocal(new SimulationPacer(TickRate.ofTicksPerSecond(FILM_TICKS_PER_SECOND)));
        int framesBefore = loop.frames;

        loop.advance(FILM_TICKS_PER_SECOND);

        Assertions.assertEquals(CLOCK_START + SECOND_MILLISECONDS, loop.time);
        Assertions.assertEquals(FILM_TICKS_PER_SECOND, loop.frames - framesBefore);
    }

    @Test
    void advance_should_stop_when_until_is_true() {
        FrameLoop loop = startLocal(createPacer());
        SimulationAdvance advance = loop.advance(new SimulationAdvance.Builder(TICKS).setUntil(() -> loop.control.getTick() == 2).build());

        Assertions.assertEquals(SimulationAdvance.Stop.UNTIL, advance.findStop());
        Assertions.assertEquals(2, advance.getTicksRun());
    }

    @Test
    void advance_should_stop_with_the_failure_when_until_throws() {
        FrameLoop loop = startLocal(createPacer());
        RuntimeException failure = Exceptions.newIllegalStateException("The condition fails.");
        SimulationAdvance advance = loop.advance(new SimulationAdvance.Builder(TICKS).setUntil(() -> {
            throw failure;
        }).build());

        Assertions.assertEquals(SimulationAdvance.Stop.ERROR, advance.findStop());
        Assertions.assertSame(failure, advance.findFailure());
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
    }

    @Test
    void advance_should_stop_as_blocked_without_more_time_when_the_tick_is_refused() {
        SimulationPacer pacer = createPacer();
        FrameLoop loop = startLocal(pacer);

        pacer.setPaused(true);

        SimulationAdvance paused = loop.advance(TICKS);

        Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, paused.findStop());
        Assertions.assertEquals(0, paused.getTicksRun());
        Assertions.assertEquals(CLOCK_START + TICK_MILLISECONDS, loop.time);

        SimulationAdvance unasked = new SimulationAdvance.Builder(1).build();

        loop.control.advance(unasked);
        loop.runFrame(() -> {
        });

        Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, unasked.findStop(), "the scene did not ask the pacer");
        Assertions.assertEquals(CLOCK_START + 2 * TICK_MILLISECONDS, loop.time, "a new advance moves the time again");

        pacer.setPaused(false);
        loop.runFrame();

        Assertions.assertEquals(0, loop.control.getTick(), "the granted tick was taken back");
        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, loop.advance(1).findStop());
    }

    @Test
    void a_tick_that_ran_should_count_whatever_the_tick_returned() {
        SimulationPacer pacer = createPacer();
        FrameLoop loop = startLocal(pacer);
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.control.advance(advance);
        loop.runFrame(() -> pacer.update(0, () -> {
            GameSession session = loop.control.findSession();

            return session != null && !session.runTick();
        }));

        Assertions.assertEquals(HeldTick.REFUSED, pacer.getHeldTick());
        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun());
    }

    @Test
    void advance_should_stop_at_the_time_limit() {
        FrameLoop loop = startLocal(createPacer());
        SimulationAdvance advance = loop.advance(new SimulationAdvance.Builder(Integer.MAX_VALUE).setTimeLimit(3 * FRAME_MILLISECONDS).build());

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, advance.findStop());
        Assertions.assertEquals(3, advance.getTicksRun());

        FrameLoop loading = new FrameLoop(new SimulationControl(true));
        SimulationAdvance waiting = loading.advance(new SimulationAdvance.Builder(1).setTimeLimit(FRAME_MILLISECONDS).build());

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, waiting.findStop(), "the time limit counts while no game is shown");
    }

    @Test
    void a_tick_whose_time_began_should_run_before_the_time_limit_stops_the_advance() {
        FrameLoop loop = startLocal(new SimulationPacer(TickRate.ofMilliseconds(LONG_TICK_MILLISECONDS)));
        SimulationAdvance advance = loop.advance(new SimulationAdvance.Builder(TICKS).setTimeLimit(1).build());

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(CLOCK_START + LONG_TICK_MILLISECONDS, loop.time);
    }

    @Test
    void hold_should_cancel_the_advance() {
        FrameLoop loop = startLocal(createPacer());
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

        loop.control.advance(advance);
        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.ADVANCING, loop.control.getState());
        Assertions.assertThrows(IllegalStateException.class, () -> loop.control.advance(new SimulationAdvance.Builder(1).build()));

        loop.control.hold();

        Assertions.assertEquals(SimulationAdvance.Stop.CANCELED, advance.findStop());
        Assertions.assertFalse(advance.isDone(), "the advance is done with the next drawn frame");

        int drawnBefore = loop.drawnFrames;

        loop.runFrame();

        Assertions.assertTrue(advance.isDone());
        Assertions.assertEquals(1, loop.drawnFrames - drawnBefore);
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(1, loop.control.getTick());
    }

    @Test
    void advance_should_wait_for_the_game_and_start_at_the_same_time_whatever_the_loading_took() {
        for (int loadingFrames : new int[]{1, LOADING_FRAMES}) {
            FrameLoop loop = new FrameLoop(new SimulationControl(true));
            SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

            loop.control.advance(advance);

            for (int frame = 0; frame < loadingFrames; frame++) {
                loop.runFrame();
            }

            Assertions.assertEquals(SimulationControl.State.LOADING, loop.control.getState());
            Assertions.assertEquals(loop.hostTime, loop.time, "the menu time runs");
            Assertions.assertEquals(loadingFrames, loop.drawnFrames);

            loop.play(createLocal(), createPacer());

            for (int frame = 0; frame < loadingFrames; frame++) {
                loop.runFrame(() -> {
                });
            }

            Assertions.assertEquals(CLOCK_START, loop.time, "the time stands until the scene asks the pacer");
            Assertions.assertEquals(2 * loadingFrames, loop.drawnFrames);
            Assertions.assertNull(advance.findStop());

            loop.runFrame();

            Assertions.assertEquals(CLOCK_START, loop.time);
            Assertions.assertEquals(2 * loadingFrames + 1, loop.drawnFrames);

            loop.runFrame();

            Assertions.assertTrue(advance.isDone());
            Assertions.assertEquals(CLOCK_START + TICK_MILLISECONDS, loop.time);
        }
    }

    @Test
    void release_should_keep_the_client_time_continuous() {
        SimulationPacer pacer = createPacer();
        FrameLoop loop = startLocal(pacer);
        long heldTime = loop.time;

        for (int frame = 0; frame < LOADING_FRAMES; frame++) {
            loop.runFrame();
        }

        loop.control.release();

        Assertions.assertEquals(SimulationControl.State.RUNNING, loop.control.getState());
        Assertions.assertFalse(loop.control.isClockHeld());
        Assertions.assertThrows(IllegalStateException.class, () -> loop.control.advance(new SimulationAdvance.Builder(1).build()));

        for (int frame = 1; frame <= LOADING_FRAMES; frame++) {
            loop.runFrame();

            Assertions.assertEquals(heldTime + frame * FRAME_MILLISECONDS, loop.time);
        }

        int ran = loop.control.getTick();
        long runningTime = loop.time;

        Assertions.assertEquals(LOADING_FRAMES * FRAME_MILLISECONDS / TICK_MILLISECONDS, ran);

        loop.control.hold();
        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertEquals(runningTime, loop.time);
        Assertions.assertEquals(ran, loop.control.getTick());

        loop.control.release();
        loop.runFrame();
        loop.control.hold();
        pacer.setPaused(true);

        SimulationAdvance blocked = new SimulationAdvance.Builder(1).build();

        loop.control.advance(blocked);
        loop.runFrame(() -> {
        });

        Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, blocked.findStop(), "a pacer that ran freely was asked before");
    }

    @Test
    void release_before_the_first_game_should_let_it_run() {
        FrameLoop loop = new FrameLoop(new SimulationControl(true));

        loop.control.release();
        loop.play(createLocal(), createPacer());
        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.RUNNING, loop.control.getState());
        Assertions.assertEquals(loop.hostTime, loop.time);
    }

    @Test
    void a_network_game_should_not_be_held() {
        FrameLoop loop = new FrameLoop(new SimulationControl(true));
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();
        SimulationPacer pacer = createPacer();
        GameSession session = createNetwork(new OpenDriver(new Simulation(createGame())));

        loop.control.advance(advance);
        loop.runFrame();
        loop.play(session, pacer);
        loop.runFrame();

        Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, advance.findStop());
        Assertions.assertTrue(advance.isDone());
        Assertions.assertFalse(pacer.isHeld());
        Assertions.assertEquals(SimulationControl.State.RUNNING, loop.control.getState());
        Assertions.assertEquals(loop.hostTime, loop.time);
        Assertions.assertThrows(IllegalStateException.class, loop.control::hold);

        decide(session, PlayerOutcome.DEFEAT);
        loop.runFrame();

        Assertions.assertNull(loop.control.findEnd(), "the outcome of a network game counts when it is left");

        loop.control.leave();

        SimulationEnd end = loop.control.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, end.getReason());
        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());
        Assertions.assertFalse(loop.control.isClockHeld());
    }

    @Test
    void the_end_of_a_decided_game_should_stop_the_advance_and_the_time() {
        FrameLoop loop = startLocal(createPacer());
        ControlLog log = new ControlLog();
        GameSession session = loop.control.findSession();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).setUntil(() -> true).build();

        Assertions.assertNotNull(session);

        loop.control.addListener(log);
        loop.control.advance(advance);
        loop.runFrame(() -> {
            loop.update(session);
            decide(session, PlayerOutcome.DRAW);
        });

        SimulationEnd end = loop.control.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, end.getReason());
        Assertions.assertEquals(Map.of(SimulationEnd.RESULT_DETAIL, "draw"), end.getDetails());
        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop(), "the end comes before the condition");
        Assertions.assertEquals(1, advance.getTicksRun());

        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());
        Assertions.assertEquals(CLOCK_START + TICK_MILLISECONDS, loop.time);

        SimulationAdvance late = loop.advance(1);

        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, late.findStop());
        Assertions.assertEquals(0, late.getTicksRun());

        loop.control.release();
        loop.runFrame();

        Assertions.assertEquals(CLOCK_START + TICK_MILLISECONDS + FRAME_MILLISECONDS, loop.time, "a release lets the time run");
        Assertions.assertEquals(1, loop.control.getTick(), "but not the game");
        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());

        loop.control.leave();

        Assertions.assertSame(end, loop.control.findEnd());
        Assertions.assertFalse(loop.control.isClockHeld());
        Assertions.assertEquals(1, loop.control.getTick());
        Assertions.assertEquals(List.of(SimulationEnd.OUTCOME_REASON), log.ends);
    }

    @Test
    void leave_should_find_the_end_and_count_the_tick_of_the_update_it_is_called_in() {
        for (boolean decided : new boolean[]{true, false}) {
            FrameLoop loop = startLocal(createPacer());
            GameSession session = loop.control.findSession();
            SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

            Assertions.assertNotNull(session);

            loop.control.advance(advance);
            loop.runFrame(() -> {
                loop.update(session);

                if (decided) {
                    decide(session, PlayerOutcome.VICTORY);
                }

                loop.control.leave();
            });

            SimulationEnd end = loop.control.findEnd();

            Assertions.assertNotNull(end);
            Assertions.assertEquals(decided ? SimulationEnd.OUTCOME_REASON : SimulationEnd.LEFT_REASON, end.getReason());
            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
            Assertions.assertEquals(1, advance.getTicksRun());
            Assertions.assertTrue(advance.isDone());
            Assertions.assertNull(loop.control.findSession());
            Assertions.assertEquals(1, loop.control.getTick());
            Assertions.assertEquals(decided ? SimulationControl.State.ENDED : SimulationControl.State.LOADING, loop.control.getState());

            long leftTime = loop.time;

            loop.session = null;
            loop.runFrame();

            Assertions.assertEquals(leftTime + FRAME_MILLISECONDS, loop.time, "the time runs on once the game is left");
        }
    }

    @Test
    void an_advance_after_a_left_game_should_wait_for_the_next_one() {
        FrameLoop loop = startLocal(createPacer());
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.control.leave();
        loop.session = null;
        loop.control.advance(advance);
        loop.runFrame();

        SimulationEnd end = loop.control.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.LEFT_REASON, end.getReason());
        Assertions.assertNull(advance.findStop());
        Assertions.assertEquals(SimulationControl.State.LOADING, loop.control.getState());

        loop.play(createLocal(), createPacer());

        while (!advance.isDone()) {
            loop.runFrame();
        }

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertNull(loop.control.findEnd());
        Assertions.assertEquals(2 * CLOCK_START + TICK_MILLISECONDS, loop.time);
    }

    @Test
    void release_after_a_left_game_should_let_the_next_one_run() {
        FrameLoop loop = startLocal(createPacer());

        loop.control.leave();
        loop.control.release();
        loop.play(createLocal(), createPacer());

        Assertions.assertEquals(SimulationControl.State.RUNNING, loop.control.getState());

        loop.control.leave();
        loop.play(createLocal(), createPacer());

        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState(), "a release counts for one game");
    }

    @Test
    void an_advance_after_an_ended_game_was_left_should_end_without_a_tick() {
        FrameLoop loop = startLocal(createPacer());
        GameSession session = loop.control.findSession();

        Assertions.assertNotNull(session);

        decide(session, PlayerOutcome.VICTORY);
        loop.control.leave();
        loop.session = null;
        loop.control.release();

        SimulationAdvance advance = loop.advance(TICKS);

        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
        Assertions.assertEquals(0, advance.getTicksRun());

        loop.play(createLocal(), createPacer());

        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
    }

    @Test
    void the_first_end_of_a_shown_game_should_be_kept() {
        FrameLoop loop = startLocal(createPacer());
        ControlLog log = new ControlLog();
        SimulationEnd own = new SimulationEnd.Builder("own").setMessage("The game ends itself.").addDetail("code", 1).build();
        SimulationEnd unloadable = new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).build();
        GameSession session = loop.control.findSession();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

        Assertions.assertNotNull(session);

        session.getSimulation().addTickListener((game, tick) -> loop.control.end(own));
        loop.control.addListener(log);
        loop.advance(advance);

        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun(), "the tick that tells the end counts");

        decide(session, PlayerOutcome.VICTORY);
        loop.runFrame();
        loop.control.end(unloadable);
        loop.control.leave();

        Assertions.assertSame(own, loop.control.findEnd());

        loop.control.end(unloadable);

        Assertions.assertSame(unloadable, loop.control.findEnd(), "without a shown game an end replaces the kept one");
        Assertions.assertEquals(0, loop.control.getTick());
        Assertions.assertEquals(List.of("own", SimulationEnd.ERROR_REASON), log.ends);
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SimulationEnd.Builder("own").addDetail("list", List.of()));
    }

    @Test
    void an_end_without_a_game_should_stop_the_advance_that_waits() {
        FrameLoop loop = new FrameLoop(new SimulationControl(true));
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.control.advance(advance);
        loop.runFrame();
        loop.control.end(new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).build());
        loop.runFrame();

        Assertions.assertTrue(advance.isDone());
        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());
        Assertions.assertEquals(loop.hostTime, loop.time, "the time runs while no game is shown");
    }

    @Test
    void a_failed_tick_should_end_the_game_with_an_error() {
        Game game = createGame();
        TickInputs failing = (inputGame, tick, sink) -> {
            throw Exceptions.newIllegalStateException("The commands of tick {0} fail.", tick);
        };
        GameSession session = SessionFactory.createLocal(new DirectWorkService().getRoot(), new OpenDriver(new Simulation(game, failing)),
                                                         createCommands(), game.getPlayer(0), new LocalInputs());
        FrameLoop loop = new FrameLoop(new SimulationControl(true));
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.play(session, createPacer());
        loop.runFrame();
        loop.control.advance(advance);
        loop.runFrame(() -> Assertions.assertThrows(IllegalStateException.class, () -> loop.update(session)));

        SimulationEnd end = loop.control.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.ERROR_REASON, end.getReason());
        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
    }

    @Test
    void the_next_game_should_be_held_again_from_the_next_start_time() {
        SimulationPacer firstPacer = createPacer();
        SimulationPacer secondPacer = createPacer();
        FrameLoop loop = startLocal(firstPacer);
        ControlLog log = new ControlLog();

        loop.control.addListener(log);
        loop.control.release();
        loop.runFrame();
        loop.play(createLocal(), secondPacer);

        Assertions.assertEquals(List.of(SimulationEnd.LEFT_REASON), log.ends, "a game shown over another one leaves it");
        Assertions.assertNull(loop.control.findEnd());
        Assertions.assertFalse(firstPacer.isHeld());
        Assertions.assertTrue(secondPacer.isHeld());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());

        loop.runFrame();

        Assertions.assertEquals(2 * CLOCK_START, loop.time);
    }

    @Test
    void show_over_the_same_driver_should_only_replace_the_session_and_the_pacer() {
        OpenDriver driver = new OpenDriver(new Simulation(createGame()));
        CommandRegistry<CommandType<?>> commands = createCommands();
        SimulationPacer firstPacer = createPacer();
        SimulationPacer secondPacer = createPacer();
        FrameLoop loop = new FrameLoop(new SimulationControl(true));
        ControlLog log = new ControlLog();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

        loop.control.addListener(log);
        loop.play(SessionFactory.createReplay(new DirectWorkService().getRoot(), driver, commands), firstPacer);
        loop.runFrame();
        loop.control.advance(advance);
        loop.runFrame();
        loop.play(SessionFactory.createReplay(new DirectWorkService().getRoot(), driver, commands), secondPacer);

        Assertions.assertFalse(firstPacer.isHeld());
        Assertions.assertTrue(secondPacer.isHeld());

        while (!advance.isDone()) {
            loop.runFrame();
        }

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(TICKS, loop.control.getTick());
        Assertions.assertEquals(CLOCK_START + TICKS * TICK_MILLISECONDS, loop.time);
        Assertions.assertEquals(List.of(1, 2, 3, 4, 5), log.ticks, "the simulation is heard once");
        Assertions.assertEquals(List.of(), log.ends);
    }

    @Test
    void the_control_should_follow_a_replay_that_seeks_and_restarts() throws IOException {
        GameSession session = createReplay();
        ReplayPlayer player = (ReplayPlayer) session.getDriver();
        FrameLoop loop = new FrameLoop(new SimulationControl(true));
        ControlLog log = new ControlLog();

        player.setSeekBudget(0);
        loop.play(session, player.getPacer());
        loop.runFrame();
        player.requestSeek(SEEK_TICK);

        long heldTime = loop.time;
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.control.advance(advance);

        while (player.isSeeking()) {
            loop.runFrame();

            Assertions.assertEquals(heldTime, loop.time, "the time stands while the replay seeks");
            Assertions.assertNull(advance.findStop());
        }

        while (!advance.isDone()) {
            loop.runFrame();
        }

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun(), "the ticks of the seek do not count");
        Assertions.assertEquals(SEEK_TICK + 1, loop.control.getTick());

        Simulation previous = session.getSimulation();

        player.seek(0);
        loop.control.addListener(log);

        Assertions.assertNotSame(previous, session.getSimulation());

        SimulationAdvance rest = loop.advance(REPLAY_TICKS + 1);
        SimulationEnd end = loop.control.findEnd();

        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, rest.findStop());
        Assertions.assertEquals(REPLAY_TICKS, rest.getTicksRun());
        Assertions.assertEquals(List.of(1, 2, 3, 4, 5, 6), log.ticks, "the control hears the simulation of the restart");
        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.FINISHED_REASON, end.getReason());
    }

    @Test
    void advance_should_wait_while_a_driver_moves_the_game_without_the_pacer() {
        OpenDriver driver = new OpenDriver(new Simulation(createGame()));
        FrameLoop loop = new FrameLoop(new SimulationControl(true));
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.play(SessionFactory.createReplay(new DirectWorkService().getRoot(), driver, createCommands()), createPacer());
        loop.runFrame();
        loop.control.advance(advance);

        for (int frame = 0; frame < TICKS; frame++) {
            loop.runFrame(driver::runTick);
        }

        Assertions.assertNull(advance.findStop());
        Assertions.assertEquals(CLOCK_START + TICK_MILLISECONDS, loop.time, "the time of the waiting tick passes once");

        loop.runFrame();

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(CLOCK_START + TICK_MILLISECONDS, loop.time);
    }
}
