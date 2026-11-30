package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.command.CommandRecorder;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.controller.ControllerCommandSource;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.lockstep.FrameInputTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.manifest.version.ModVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Runs machines of a frame-stamped engine network game on the skirmish map of {@link LockstepGameScenario}: every machine has its own game and
 * {@link RollbackSession} over a {@link FrameInputTransport}, every participant plays the scout's player, and the person at each machine orders
 * the scout at the machine's order loops. A machine may leave at a loop, change its scout outside the commands at a loop, and record its
 * replay; it keeps the confirmed state hash after every game loop (the settings' hash interval is {@code 1}) and the departures its session
 * reported.
 */
public final class RollbackGameScenario {
    /**
     * The longest input delay of the scenario's room.
     */
    public static final int MAXIMUM_DELAY = 8;
    /**
     * The deepest rollback of the scenario's room.
     */
    public static final int MAXIMUM_ROLLBACK_FRAMES = 8;
    /**
     * The game loops between two state hashes of the scenario's room: every loop.
     */
    public static final int HASH_INTERVAL = 1;
    /**
     * The room's rules of the scenario: a delay up to {@value #MAXIMUM_DELAY}, rollback allowed up to {@value #MAXIMUM_ROLLBACK_FRAMES} loops
     * ahead, a state hash after every loop.
     */
    public static final @NotNull RollbackSettings SETTINGS = new RollbackSettings(MAXIMUM_DELAY, true, MAXIMUM_ROLLBACK_FRAMES, HASH_INTERVAL);

    /**
     * The game loops between two state hash checkpoints of a recorded replay.
     */
    public static final int CHECKPOINT_INTERVAL = 50;

    private static final @NotNull String REPLAY_MOD_ID = "rollback-scenario";
    private static final @NotNull String REPLAY_MOD_VERSION = "1.0.0";
    private static final int ROUND_LIMIT_PER_FRAME = 400;
    private static final int NO_LOOP = -1;

    /**
     * Decides which machines step in a round.
     */
    @FunctionalInterface
    public interface StepSchedule {
        /**
         * Tests whether a machine steps in a round.
         *
         * @param round   the round, {@code 0} for the first
         * @param machine the machine's index
         * @return {@code true} if the machine steps, {@code false} otherwise
         */
        boolean isStepping(int round, int machine);
    }

    /**
     * Records the first game loops into a replay recorder and drops the later ones.
     */
    private static final class LimitedRecorder implements CommandRecorder {
        private final @NotNull ReplayRecorder recorder;
        private final int loopLimit;

        private boolean recording;

        private LimitedRecorder(@NotNull ReplayRecorder recorder, int loopLimit) {
            this.recorder  = recorder;
            this.loopLimit = loopLimit;

            this.recording = true;
        }

        @Override
        public void startLoop(@NotNull Game game) {
            this.recording = this.recorder.getLoopCount() < this.loopLimit;

            if (this.recording) {
                this.recorder.startLoop(game);
            }
        }

        @Override
        public void startConfirmedLoop(long stateHash) {
            this.recording = this.recorder.getLoopCount() < this.loopLimit;

            if (this.recording) {
                this.recorder.startConfirmedLoop(stateHash);
            }
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            if (this.recording) {
                this.recorder.submit(player, type, command);
            }
        }
    }

    /**
     * One machine: its game, its session and the person's scout orders it submits.
     */
    public final class Machine {
        private final @NotNull Game game;
        private final @NotNull RollbackSession session;
        private final int @NotNull [] orderLoops;

        private final boolean @NotNull [] ordered;
        private final @NotNull List<@NotNull Long> confirmedHashes;
        private final @NotNull List<@NotNull String> departures;
        private int leaveLoop;
        private int leaveReason;
        private int alterLoop;
        private int silentLoop;
        private boolean left;

        private Machine(@NotNull Game game, @NotNull FrameInputTransport transport, @NotNull LockstepPeer peer, int peerCount,
                        @NotNull RollbackSettings settings, @NotNull DelayPolicy policy, int @NotNull [] orderLoops) {
            List<Player> peerPlayers = Collections.nCopies(peerCount, RollbackGameScenario.this.lockstep.getScoutPlayer(game));
            List<String> reported = new ArrayList<>();

            this.game       = game;
            this.session    = new RollbackSession(transport, RollbackGameScenario.this.lockstep.getCommands(), peer, peerPlayers, settings, policy,
                                                  InputPrediction.NO_COMMANDS, null, (departure, frame) -> reported.add(frame + " " + departure));
            this.orderLoops = orderLoops.clone();

            this.ordered         = new boolean[orderLoops.length];
            this.confirmedHashes = new ArrayList<>();
            this.departures      = reported;
            this.leaveLoop       = NO_LOOP;
            this.leaveReason     = PeerDeparture.NO_REASON;
            this.alterLoop       = NO_LOOP;
            this.silentLoop      = NO_LOOP;
            this.left            = false;

            this.session.setConfirmedHashListener((frame, hash) -> this.confirmedHashes.add(hash));
            this.session.attach(this.game);
            this.game.getFrameRunner().setCommandSource(new ControllerCommandSource(List.of(this.session.getController())));
        }

        /**
         * @return the machine's game
         */
        public @NotNull Game getGame() {
            return this.game;
        }

        /**
         * @return the machine's session
         */
        public @NotNull RollbackSession getSession() {
            return this.session;
        }

        /**
         * @return the confirmed state hash after every game loop so far, from the first loop on
         */
        public @NotNull List<@NotNull Long> getConfirmedHashes() {
            return this.confirmedHashes;
        }

        /**
         * @return the departures the session reported, each as the loop it took effect at (counted from {@code 1}) and the departure
         */
        public @NotNull List<@NotNull String> getDepartures() {
            return this.departures;
        }

        /**
         * @return {@code true} if the other machines dropped this one, {@code false} otherwise
         */
        public boolean isDropped() {
            for (PeerDeparture departure : this.session.getDepartures()) {
                if (departure.getPeer() == this.session.getLocalPeer()) {
                    return true;
                }
            }

            return false;
        }

        /**
         * Sets the recorder of the confirmed loops, before the first loop.
         *
         * @param recorder the recorder, or {@code null} to record nothing
         */
        public void setRecorder(@Nullable CommandRecorder recorder) {
            this.session.setRecorder(recorder);
        }

        /**
         * Makes the machine leave the session before it stamps a game loop: its last input is the one of that loop less one plus its delay.
         *
         * @param loop   the game loop it does not stamp any more
         * @param reason the departure reason
         */
        public void setLeave(int loop, int reason) {
            this.leaveLoop   = loop;
            this.leaveReason = reason;
        }

        /**
         * Makes the machine fall silent before it stamps a game loop: it neither runs nor answers any more, as if its connection broke.
         *
         * @param loop the game loop it does not stamp any more
         */
        public void setSilence(int loop) {
            this.silentLoop = loop;
        }

        /**
         * @return {@code true} if the machine fell silent, {@code false} otherwise
         */
        public boolean isSilent() {
            return this.silentLoop != NO_LOOP && this.session.getStampFrame() >= this.silentLoop;
        }

        /**
         * Makes the machine change its scout outside the commands once its game reached a game loop.
         *
         * @param loop the game loop
         */
        public void setAlteration(int loop) {
            this.alterLoop = loop;
        }


        /**
         * Runs the session once: the person orders the scout first when the session stamps one of the machine's order loops next, so that the
         * order runs at that loop plus the machine's delay.
         *
         * @return {@code true} if a new game loop ran, {@code false} otherwise
         */
        public boolean step() {
            if (this.left || this.isDropped() || this.isSilent()) {
                return false;
            }

            int stampLoop = this.session.getStampFrame();

            if (stampLoop == this.leaveLoop) {
                this.session.leave(this.leaveReason);
                this.left = true;

                return false;
            }

            if (this.session.getFrame() == this.alterLoop) {
                RollbackGameScenario.this.lockstep.alterScout(this.game);
                this.alterLoop = NO_LOOP;
            }

            for (int index = 0; index < this.orderLoops.length; index++) {
                if (!this.ordered[index] && stampLoop >= this.orderLoops[index]) {
                    this.ordered[index] = true;
                    RollbackGameScenario.this.lockstep.submitScoutOrder(this.game, this.session.getOutgoingSink());
                }
            }

            return this.session.runFrame(this.game);
        }

        private boolean isFinished(int frameCount) {
            return this.left || this.isDropped() || this.isSilent() || this.confirmedHashes.size() >= frameCount;
        }
    }

    /**
     * Runs machines until every one confirmed the state hashes of a number of game loops, left or was dropped.
     *
     * @param machines   the machines, stepped in their order
     * @param frameCount the game loops every machine confirms
     * @param schedule   the machines that step in each round
     * @param round      called after every round of steps, for example to advance a clock and deliver datagrams
     */
    public static void run(@NotNull List<@NotNull Machine> machines, int frameCount, @NotNull StepSchedule schedule, @NotNull Runnable round) {
        int rounds = 0;

        while (!machines.stream().allMatch(machine -> machine.isFinished(frameCount))) {
            for (int index = 0; index < machines.size(); index++) {
                Machine machine = machines.get(index);

                if (!machine.isFinished(frameCount) && schedule.isStepping(rounds, index)) {
                    machine.step();
                }
            }

            round.run();
            Assertions.assertTrue(++rounds < frameCount * ROUND_LIMIT_PER_FRAME, "The machines stopped advancing.");
        }
    }

    /**
     * Creates a delay policy that always chooses one delay and mode.
     *
     * @param delay the input delay
     * @param mode  the mode
     * @return the created policy
     */
    public static @NotNull DelayPolicy createFixedPolicy(int delay, @NotNull InputMode mode) {
        DelayChoice choice = new DelayChoice(delay, mode);

        return (loop, costs, settings, current) -> choice;
    }


    private final @NotNull LockstepGameScenario lockstep;
    private final @NotNull EngineReplayFormat replayFormat;

    /**
     * Creates a {@link RollbackGameScenario} instance with the skirmish content, its scout order command and a replay format of its games.
     */
    public RollbackGameScenario() {
        this.lockstep     = new LockstepGameScenario();
        this.replayFormat = new EngineReplayFormat(ModIdentity.createWithoutJar(EngineVersion.CURRENT, REPLAY_MOD_ID, ModVersion.parse(REPLAY_MOD_VERSION)),
                                                   this.lockstep.getCommands(),
                                                   new GameSetupCodec(List.of(this.lockstep.getScenario().getWardens(),
                                                                              this.lockstep.getScenario().getRaiders()), List.of()));
    }

    /**
     * @return the lockstep scenario whose game, commands and orders the machines use
     */
    public @NotNull LockstepGameScenario getLockstep() {
        return this.lockstep;
    }


    /**
     * Creates a replay recorder of a machine's game, which records the first game loops with a state hash checkpoint every
     * {@value #CHECKPOINT_INTERVAL} loops, so that the replays of machines that ran different numbers of loops compare.
     *
     * @param machine   the machine
     * @param loopLimit the game loops recorded
     * @return the created recorder, set on the machine's session behind the limit
     */
    public @NotNull ReplayRecorder record(@NotNull Machine machine, int loopLimit) {
        ReplayRecorder recorder = this.replayFormat.createRecorder(machine.getGame().getSetup(), CHECKPOINT_INTERVAL);

        machine.setRecorder(new LimitedRecorder(recorder, loopLimit));

        return recorder;
    }

    /**
     * Writes the replay a recorder recorded so far.
     *
     * @param recorder the recorder
     * @return the replay bytes
     */
    public byte @NotNull [] writeReplay(@NotNull ReplayRecorder recorder) {
        return this.replayFormat.write(recorder.createReplay());
    }

    /**
     * Creates a machine with a new game of the scenario's seed.
     *
     * @param peer       the machine's participant
     * @param transport  the machine's transport
     * @param peerCount  the participants of the session, all playing the scout's player
     * @param settings   the room's rules
     * @param policy     the machine's delay policy
     * @param orderLoops the game loops at which the person orders the scout
     * @return the created {@link Machine} instance
     * @throws IOException if the map cannot be read
     */
    public @NotNull Machine createMachine(@NotNull LockstepPeer peer, @NotNull FrameInputTransport transport, int peerCount,
                                          @NotNull RollbackSettings settings, @NotNull DelayPolicy policy, int @NotNull ... orderLoops) throws IOException {
        Game game = this.lockstep.createGame(this.lockstep.createSetup(LockstepGameScenario.SEED));

        return new Machine(game, transport, peer, peerCount, settings, policy, orderLoops);
    }
}
