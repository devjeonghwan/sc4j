package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.command.CommandRecorder;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests the rollback session over the in-memory transport: machines that predict while the others run behind roll back and reach the same
 * confirmed state hashes and replay as a reference run that waits for every input, also with mixed modes and delays; a delay change never
 * stamps an input before one already sent and fills the loops it skips with empty inputs; an altered game is reported as a desync by every
 * participant; a participant that leaves is reported at the same loop by every other one; the effects of loops that run again are skipped as
 * duplicates or cancelled.
 */
final class RollbackSessionTest {
    private static final int FRAME_COUNT = 600;
    private static final int FIRST_ORDER_LOOP = 40;
    private static final int SECOND_ORDER_LOOP = 300;
    private static final int THIRD_ORDER_LOOP = 420;
    private static final int ALTER_LOOP = 200;
    private static final int LEAVE_LOOP = 350;
    private static final int LEAVE_REASON = 7;
    private static final int SLOW_PERIOD = 3;
    private static final int ROLLBACK_DELAY = 1;
    private static final int DELAY = 3;
    private static final int SHORT_DELAY = 2;
    private static final int LONG_DELAY = 5;
    private static final int LONG_DELAY_LOOP = 50;
    private static final int SHORT_DELAY_LOOP = 100;
    private static final int LAST_ORDER_LOOP = 110;
    private static final int DELAY_CHANGE_FRAMES = 150;
    private static final int EFFECTS_PER_LOOP = 2;

    /**
     * Records the game loop of every command of the confirmed loops.
     */
    private static final class LoopRecorder implements CommandRecorder {
        private final @NotNull List<@NotNull Integer> commandLoops;
        private int loopCount;

        private LoopRecorder() {
            this.commandLoops = new ArrayList<>();
            this.loopCount    = 0;
        }

        @Override
        public void startLoop(@NotNull Game game) {
            this.loopCount++;
        }

        @Override
        public void startConfirmedLoop(long stateHash) {
            this.loopCount++;
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.commandLoops.add(this.loopCount - 1);
        }
    }

    /**
     * Submits two effects per loop: one whose kind is the game's state hash after the loop, which a loop that runs again with another input
     * changes, and one whose kind is the game's player count, which no input changes.
     */
    private static final class StateEffects implements FrameListener {
        private final @NotNull RollbackSession session;

        private StateEffects(@NotNull RollbackSession session) {
            this.session = session;
        }

        @Override
        public void onFrame(@NotNull Game game, int loop) {
            this.session.getEffects().submit(loop, "state", game.computeStateHash(), () -> {
            });
            this.session.getEffects().submit(loop, "players", game.getPlayerCount(), () -> {
            });
        }
    }

    private final @NotNull RollbackGameScenario scenario;

    RollbackSessionTest() {
        this.scenario = new RollbackGameScenario();
    }

    @Test
    void a_machine_that_predicts_rolls_back_and_reaches_the_confirmed_hashes_of_the_reference_run() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(new int[]{ROLLBACK_DELAY, ROLLBACK_DELAY},
                                                                          new InputMode[]{InputMode.ROLLBACK, InputMode.ROLLBACK});
        List<ReplayRecorder> recorders = List.of(this.scenario.record(machines.get(0), FRAME_COUNT), this.scenario.record(machines.get(1), FRAME_COUNT));

        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine == 0 || round % SLOW_PERIOD == 0, () -> {
        });

        List<Long> reference = this.runReference(new int[]{ROLLBACK_DELAY, ROLLBACK_DELAY});

        Assertions.assertEquals(reference, machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(reference, machines.get(1).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertTrue(machines.get(0).getSession().getRollbackCount() > 0);
        Assertions.assertTrue(machines.get(0).getSession().getResimulatedFrames() > 0);
        Assertions.assertTrue(machines.get(0).getSession().getTimeSyncHolds() > 0);
        Assertions.assertEquals(0, machines.get(0).getSession().getDesyncMonitor().getMismatchCount());
        Assertions.assertEquals(0, machines.get(1).getSession().getDesyncMonitor().getMismatchCount());
        this.assertSameReplays(recorders);
    }

    @Test
    void mixed_modes_and_delays_reach_the_confirmed_hashes_of_the_reference_run() throws IOException {
        int[] delays = {ROLLBACK_DELAY, DELAY, 0};
        List<RollbackGameScenario.Machine> machines = this.createMachines(delays, new InputMode[]{InputMode.ROLLBACK, InputMode.DELAY,
                                                                                                  InputMode.ROLLBACK});
        List<ReplayRecorder> recorders = List.of(this.scenario.record(machines.get(0), FRAME_COUNT), this.scenario.record(machines.get(1), FRAME_COUNT),
                                                 this.scenario.record(machines.get(2), FRAME_COUNT));

        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine != 1 || round % SLOW_PERIOD == 0, () -> {
        });

        List<Long> reference = this.runReference(delays);

        for (RollbackGameScenario.Machine machine : machines) {
            Assertions.assertEquals(reference, machine.getConfirmedHashes().subList(0, FRAME_COUNT));
            Assertions.assertEquals(0, machine.getSession().getDesyncMonitor().getMismatchCount());
        }

        Assertions.assertTrue(machines.get(0).getSession().getRollbackCount() + machines.get(2).getSession().getRollbackCount() > 0);
        Assertions.assertEquals(0, machines.get(1).getSession().getRollbackCount());
        this.assertSameReplays(recorders);
    }

    @Test
    void a_delay_change_never_stamps_before_a_sent_input_and_sends_the_skipped_loops_empty() throws IOException {
        LockstepPeer peer = new LockstepPeer(0);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(peer));
        DelayPolicy policy = (loop, costs, settings, current) -> {
            int delay = loop < LONG_DELAY_LOOP ? SHORT_DELAY : loop < SHORT_DELAY_LOOP ? LONG_DELAY : ROLLBACK_DELAY;

            return new DelayChoice(delay, InputMode.DELAY);
        };
        RollbackGameScenario.Machine machine = this.scenario.createMachine(peer, network.getTransport(peer), 1, RollbackGameScenario.SETTINGS,
                                                                           policy, LONG_DELAY_LOOP - 1, LONG_DELAY_LOOP, SHORT_DELAY_LOOP,
                                                                           LAST_ORDER_LOOP);
        LoopRecorder recorder = new LoopRecorder();

        machine.setRecorder(recorder);
        RollbackGameScenario.run(List.of(machine), DELAY_CHANGE_FRAMES, (round, index) -> true, () -> {
        });

        // The order of loop 49 runs 2 later; at 50 the delay of 5 skips 52 to 54; at 100 the delay of 1 waits for the first unsent loop 105.
        Assertions.assertEquals(List.of(LONG_DELAY_LOOP - 1 + SHORT_DELAY, LONG_DELAY_LOOP + LONG_DELAY, SHORT_DELAY_LOOP + LONG_DELAY,
                                        LAST_ORDER_LOOP + ROLLBACK_DELAY), recorder.commandLoops);
        Assertions.assertEquals(machine.getSession().getStampFrame() - 1 + ROLLBACK_DELAY + 1, network.getTransport(peer).getHeldTurns(peer));
    }

    @Test
    void an_altered_game_is_reported_as_a_desync_by_every_participant() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(new int[]{DELAY, DELAY}, new InputMode[]{InputMode.DELAY, InputMode.DELAY});

        machines.get(1).setAlteration(ALTER_LOOP);
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> true, () -> {
        });

        Assertions.assertTrue(machines.get(0).getSession().getDesyncMonitor().getMismatchCount() > 0);
        Assertions.assertTrue(machines.get(1).getSession().getDesyncMonitor().getMismatchCount() > 0);
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, ALTER_LOOP - 1),
                                machines.get(1).getConfirmedHashes().subList(0, ALTER_LOOP - 1));
    }

    @Test
    void a_participant_that_leaves_a_rollback_game_is_reported_at_the_same_loop_by_every_other_one() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(new int[]{ROLLBACK_DELAY, DELAY, ROLLBACK_DELAY},
                                                                          new InputMode[]{InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK});

        machines.get(1).setLeave(LEAVE_LOOP, LEAVE_REASON);
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine != 2 || round % SLOW_PERIOD == 0, () -> {
        });

        // The leaver's last input is the one of the loop before the leave plus its delay; loops count from 1.
        Assertions.assertEquals(List.of((LEAVE_LOOP + DELAY + 1) + " Peer 1 LEFT (" + LEAVE_REASON + ")"), machines.get(0).getDepartures());
        Assertions.assertEquals(machines.get(0).getDepartures(), machines.get(2).getDepartures());
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT), machines.get(2).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(0, machines.get(0).getSession().getDesyncMonitor().getMismatchCount());
    }

    @Test
    void the_effects_of_loops_that_run_again_are_skipped_as_duplicates_or_cancelled() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(new int[]{ROLLBACK_DELAY, ROLLBACK_DELAY},
                                                                          new InputMode[]{InputMode.ROLLBACK, InputMode.ROLLBACK});
        RollbackSession session = machines.get(0).getSession();

        session.setFrameListener(new StateEffects(session));
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine == 0 || round % SLOW_PERIOD == 0, () -> {
        });

        FrameEffects effects = session.getEffects();

        Assertions.assertTrue(session.getRollbackCount() > 0);
        Assertions.assertTrue(effects.getSkippedCount() > 0);
        Assertions.assertTrue(effects.getCancelledCount() > 0);
        Assertions.assertEquals(effects.getPlayedCount() - effects.getCancelledCount(), EFFECTS_PER_LOOP * session.getFrame());
        Assertions.assertTrue(effects.getPendingCount() <= EFFECTS_PER_LOOP * RollbackGameScenario.MAXIMUM_ROLLBACK_FRAMES);
    }

    private @NotNull List<RollbackGameScenario.@NotNull Machine> createMachines(int @NotNull [] delays, @NotNull InputMode @NotNull [] modes) throws IOException {
        List<LockstepPeer> peers = new ArrayList<>();

        for (int index = 0; index < delays.length; index++) {
            peers.add(new LockstepPeer(index));
        }

        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
        int[] orderLoops = {FIRST_ORDER_LOOP, SECOND_ORDER_LOOP, THIRD_ORDER_LOOP};
        List<RollbackGameScenario.Machine> machines = new ArrayList<>();

        for (int index = 0; index < peers.size(); index++) {
            LockstepPeer peer = peers.get(index);

            machines.add(this.scenario.createMachine(peer, network.getTransport(peer), peers.size(), RollbackGameScenario.SETTINGS,
                                                     RollbackGameScenario.createFixedPolicy(delays[index], modes[index]),
                                                     orderLoops[index % orderLoops.length]));
        }

        return machines;
    }

    /**
     * Runs the reference of a game: the same machines in delay mode, stepped together, so that no machine predicts.
     */
    private @NotNull List<@NotNull Long> runReference(int @NotNull [] delays) throws IOException {
        InputMode[] modes = new InputMode[delays.length];

        Arrays.fill(modes, InputMode.DELAY);

        List<RollbackGameScenario.Machine> machines = this.createMachines(delays, modes);

        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> true, () -> {
        });

        for (RollbackGameScenario.Machine machine : machines) {
            Assertions.assertEquals(0, machine.getSession().getRollbackCount());
        }

        return machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT);
    }

    private void assertSameReplays(@NotNull List<@NotNull ReplayRecorder> recorders) {
        byte[] first = this.scenario.writeReplay(recorders.getFirst());

        for (ReplayRecorder recorder : recorders) {
            Assertions.assertArrayEquals(first, this.scenario.writeReplay(recorder));
        }
    }
}
