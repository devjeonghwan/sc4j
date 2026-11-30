package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandRecorder;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.controller.ControllerSource;
import org.fogofwarlabs.sc4j.engine.controller.PlayerController;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.frame.SyncHashListener;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Runs one machine's part of a frame-stamped engine network game over a {@link FrameInputTransport}: every participant sends one input per
 * game loop, stamped with the loop it runs on, in the engine format ({@link CommandFrame}: the commands and the sender's latest confirmed state
 * hash). Each machine chooses its own input delay and mode ({@link DelayPolicy}, within the room's {@link RollbackSettings}); every machine
 * runs every confirmed loop with the same inputs, whatever each one chose.
 * <p>
 * The client submits the local player's commands to {@link #getOutgoingSink()}; at each new game loop the session stamps them with the loop
 * plus its delay. A shorter delay never stamps an input before one already sent (the commands wait for the next loop that may carry them),
 * and the loops a longer delay skips get empty inputs. The client calls {@link #runFrame} at its game speed; the session's
 * {@link #getController()} hands over the inputs of the loop that runs.
 * <p>
 * A loop is confirmed once the input of every participant arrived (the transport's receive). In {@link InputMode#DELAY} the session runs only
 * confirmed loops and waits otherwise, as classic lockstep, with the transport's waiting state. In {@link InputMode#ROLLBACK} it runs up to
 * {@link RollbackSettings#getMaximumRollbackFrames()} loops past its confirmed ones: it captures a snapshot before each such loop (a ring of
 * reused {@link StateSnapshotBuffer}s) and predicts the missing remote inputs ({@link InputPrediction}); an input that arrives and differs
 * from its prediction restores the snapshot of its loop and runs the loops up to the present again, at most
 * {@link #getResimulationBudget()} loops per call. Beyond the depth it waits like delay mode.
 * <p>
 * Only confirmed loops count: the state hashes of the desync check (every {@link RollbackSettings#getHashInterval()} loops, carried by the
 * outgoing inputs and compared with every participant's), the replay recording ({@link #setRecorder}) and the confirmed hash listener
 * ({@link #setConfirmedHashListener}). The effects of loops that may run again go through the session's {@link FrameEffects} journal, which
 * its {@link FrameListener} feeds.
 * <p>
 * A machine that runs ahead of the others holds a game loop now and then (frame advantage balancing, {@link #getFrameAdvantage()}), so the
 * others' inputs do not arrive late all the time. The session measures the round trip times, its snapshot and simulation costs
 * ({@link #getCosts()}) for its policy, and logs its rollbacks, mispredictions and choices at debug level.
 * <p>
 * The departures of the transport are reported to the {@link PeerDepartureListener} at the loop they take effect, with the game in its state
 * before that loop: a departure of a loop that already ran rolls the game back to it.
 * <p>
 * Determinism contract: the game's command source asks only the session's controller (other controllers would run again in a rollback); the
 * game state must be complete in the game's snapshot, and a frame listener only reads.
 */
public final class RollbackSession implements NetworkSession {
    /**
     * The value of a game loop that names none.
     */
    private static final int NO_LOOP = Integer.MAX_VALUE;
    /**
     * The input delay of delay mode before the policy chose one.
     */
    private static final int INITIAL_DELAY = 2;
    /**
     * The input slots kept beyond the rollback depth: the loop about to run and the loop whose recording waits.
     */
    private static final int SLOT_MARGIN = 2;
    /**
     * The local state hashes kept beyond those of the delay and the rollback depth.
     */
    private static final int HASH_HISTORY_MARGIN = 4;
    /**
     * The frame advantage from which the session holds a game loop.
     */
    private static final int TIME_SYNC_THRESHOLD = 1;
    /**
     * The game loops between two held loops.
     */
    private static final int TIME_SYNC_SPACING = 4;

    private static final @NotNull Logger LOGGER = Logger.of(RollbackSession.class);

    /**
     * Holds the inputs of one game loop as the session runs them, with the state hash before the loop.
     */
    private static final class LoopInputs {
        private final @Nullable CommandFrame @NotNull [] inputs;
        private final boolean @NotNull [] predicted;

        private int loop;
        private long stateHash;
        private boolean hashed;

        private LoopInputs(int peerCount) {
            this.inputs    = new CommandFrame[peerCount];
            this.predicted = new boolean[peerCount];

            this.loop      = -1;
            this.stateHash = 0L;
            this.hashed    = false;
        }

        private void reset(int loop) {
            Arrays.fill(this.inputs, null);
            Arrays.fill(this.predicted, false);

            this.loop      = loop;
            this.stateHash = 0L;
            this.hashed    = false;
        }
    }

    /**
     * Holds a departure that the listener hears at the game loop it takes effect.
     */
    private static final class DepartureNotice {
        private final @NotNull PeerDeparture departure;
        private final int loop;

        private DepartureNotice(@NotNull PeerDeparture departure, int loop) {
            this.departure = departure;
            this.loop      = loop;
        }
    }

    /**
     * Holds a received input whose state hash waits for the local hash of its loop.
     */
    private static final class PendingHash {
        private final @NotNull PeerTurn turn;
        private final int hashFrame;

        private PendingHash(@NotNull PeerTurn turn, int hashFrame) {
            this.turn      = turn;
            this.hashFrame = hashFrame;
        }
    }

    /**
     * Hands over the inputs of the running game loop.
     */
    private final class InputController implements PlayerController {
        /**
         * @return where the commands of this controller come from: {@link ControllerSource#NETWORK}, the inputs of the session
         */
        @Override
        public @NotNull ControllerSource getSource() {
            return ControllerSource.NETWORK;
        }

        /**
         * Hands over the commands due at the frame about to run, in their order: every participant's input of the running loop in execution
         * order, confirmed or predicted. A loop that is confirmed as it runs is recorded at once.
         *
         * @param game the game
         * @param sink the sink of the commands
         * @throws IllegalStateException if the game runs a loop outside the session ({@link RollbackSession#runFrame})
         */
        @Override
        public void collectCommands(@NotNull Game game, @NotNull CommandSink sink) {
            RollbackSession session = RollbackSession.this;
            LoopInputs running = session.running;
            CommandRecorder recorder = session.liveRecorder;

            if (running == null) {
                throw Exceptions.newIllegalStateException("The game runs a loop outside its rollback session.");
            }

            CommandSink target = sink;

            if (recorder != null) {
                recorder.startLoop(game);
                target = new CommandSink() {
                    @Override
                    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
                        recorder.submit(player, type, command);
                        sink.submit(player, type, command);
                    }
                };
            }

            for (CommandFrame input : running.inputs) {
                if (input != null) {
                    input.submitTo(target);
                }
            }
        }
    }

    private final @NotNull FrameInputTransport transport;
    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;
    private final @NotNull LockstepPeer localPeer;
    private final @NotNull List<@NotNull LockstepPeer> peers;
    private final @NotNull List<@Nullable Player> peerPlayers;
    private final int localIndex;
    private final @NotNull RollbackSettings settings;
    private final @NotNull DelayPolicy policy;
    private final @NotNull InputPrediction prediction;
    private final @Nullable PeerDepartureListener departureListener;

    private final @NotNull CommandFrameWriter outgoing;
    private final byte @NotNull [] emptyInput;
    private final @NotNull CommandFrame @NotNull [] emptyFrames;
    private final @Nullable CommandFrame @NotNull [] latestInputs;
    private final int @NotNull [] latestLoops;
    private final @NotNull LoopInputs @NotNull [] slots;
    private final @NotNull StateSnapshotBuffer @NotNull [] snapshots;
    private final int @NotNull [] snapshotLoops;
    private final @NotNull StateHashCheck stateHashCheck;
    private final @NotNull DesyncMonitor desyncMonitor;
    private final @NotNull InputController controller;
    private final @NotNull FrameEffects effects;
    private final @NotNull RollbackCosts costs;
    private final @NotNull List<@NotNull PeerDeparture> departures;
    private final @NotNull List<@NotNull DepartureNotice> notices;
    private final @NotNull List<@NotNull PendingHash> pendingHashes;
    private final int @NotNull [] checkedInputs;
    private final int @NotNull [] checkedHashFrames;
    private final boolean @NotNull [] departed;

    private @Nullable Game game;
    private @Nullable CommandRecorder recorder;
    private @Nullable SyncHashListener confirmedHashListener;
    private @Nullable FrameListener frameListener;
    private @NotNull DelayChoice choice;
    private int resimulationBudget;
    private int step;
    private int frontier;
    private int confirmed;
    private int finalized;
    private int sentInputs;
    private int stampedLoop;
    private int firstWrongLoop;
    private int latestHashFrame;
    private int frameAdvantage;
    private int lastHeldLoop;
    private @Nullable LoopInputs running;
    private @Nullable CommandRecorder liveRecorder;
    private boolean left;
    private int rollbackCount;
    private int resimulatedFrames;
    private int mispredictionCount;
    private int timeSyncHolds;

    /**
     * Creates a {@link RollbackSession} instance before the first game loop, in rollback mode with the room's allowing it, otherwise in
     * delay mode; the policy adjusts the choice from the first loop on.
     *
     * @param transport         the transport of the session's participants
     * @param commands          the command types of the game by id, which decode the received inputs
     * @param localPeer         the local participant, whose player submits to the outgoing sink
     * @param peerPlayers       the player of this machine's game each participant plays, by peer number, {@code null} for an observer; copied
     * @param settings          the room's rules
     * @param policy            the choice of the local delay and mode
     * @param prediction        the prediction of the missing remote inputs
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them ({@link #getDepartures()})
     * @throws IllegalArgumentException if the local participant does not take part in the transport or has no entry in the players
     */
    public RollbackSession(@NotNull FrameInputTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull LockstepPeer localPeer, @NotNull List<@Nullable Player> peerPlayers,
                           @NotNull RollbackSettings settings, @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                           @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        List<LockstepPeer> participants = List.copyOf(transport.getPeers());
        int peerCount = participants.size();
        int depth = settings.getMaximumRollbackFrames();
        int initialRollbackDelay = Math.min(AdaptiveDelayPolicy.ROLLBACK_DELAY, settings.getMaximumDelay());
        int initialDelay = Math.min(INITIAL_DELAY, settings.getMaximumDelay());

        if (!participants.contains(localPeer) || localPeer.getNumber() >= peerPlayers.size()) {
            throw Exceptions.newIllegalArgumentException("{0} takes no part in the session of {1} participants and {2} peer players.", localPeer,
                                                         peerCount, peerPlayers.size());
        }

        this.transport         = transport;
        this.commands          = commands;
        this.localPeer         = localPeer;
        this.peers             = participants;
        this.peerPlayers       = Collections.unmodifiableList(new ArrayList<>(peerPlayers));
        this.localIndex        = participants.indexOf(localPeer);
        this.settings          = settings;
        this.policy            = policy;
        this.prediction        = prediction;
        this.departureListener = departureListener;

        this.outgoing          = new CommandFrameWriter(peerPlayers.get(localPeer.getNumber()));
        this.emptyInput        = new CommandFrameWriter(null).takeTurn();
        this.emptyFrames       = new CommandFrame[peerCount];
        this.latestInputs      = new CommandFrame[peerCount];
        this.latestLoops       = new int[peerCount];
        this.slots             = new LoopInputs[depth + SLOT_MARGIN];
        this.snapshots         = new StateSnapshotBuffer[depth + 1];
        this.snapshotLoops     = new int[depth + 1];
        this.stateHashCheck    = new StateHashCheck((settings.getMaximumDelay() + depth) / settings.getHashInterval() + HASH_HISTORY_MARGIN);
        this.desyncMonitor     = new DesyncMonitor(this.stateHashCheck, desyncListener);
        this.controller        = new InputController();
        this.effects           = new FrameEffects();
        this.costs             = new RollbackCosts();
        this.departures        = new ArrayList<>();
        this.notices           = new ArrayList<>();
        this.pendingHashes     = new ArrayList<>();
        this.checkedInputs     = new int[peerCount];
        this.checkedHashFrames = new int[peerCount];
        this.departed          = new boolean[peerCount];

        for (int index = 0; index < peerCount; index++) {
            this.emptyFrames[index] = CommandFrame.createEmpty(participants.get(index), this.getPlayer(participants.get(index)));
        }

        for (int index = 0; index < this.slots.length; index++) {
            this.slots[index] = new LoopInputs(peerCount);
        }

        for (int index = 0; index < this.snapshots.length; index++) {
            this.snapshots[index] = new StateSnapshotBuffer();
        }

        Arrays.fill(this.latestLoops, -1);
        Arrays.fill(this.snapshotLoops, -1);

        this.game                  = null;
        this.recorder              = null;
        this.confirmedHashListener = null;
        this.frameListener         = null;
        this.choice                = settings.isRollbackAllowed() ? new DelayChoice(initialRollbackDelay, InputMode.ROLLBACK)
                                                                  : new DelayChoice(initialDelay, InputMode.DELAY);
        this.resimulationBudget    = depth;
        this.step                  = 0;
        this.frontier              = 0;
        this.confirmed             = 0;
        this.finalized             = 0;
        this.sentInputs            = 0;
        this.stampedLoop           = -1;
        this.firstWrongLoop        = NO_LOOP;
        this.latestHashFrame       = 0;
        this.frameAdvantage        = 0;
        this.lastHeldLoop          = -TIME_SYNC_SPACING;
        this.running               = null;
        this.liveRecorder          = null;
        this.left                  = false;
        this.rollbackCount         = 0;
        this.resimulatedFrames     = 0;
        this.mispredictionCount    = 0;
        this.timeSyncHolds         = 0;
    }

    /**
     * @return the local participant
     */
    @Override
    public @NotNull LockstepPeer getLocalPeer() {
        return this.localPeer;
    }

    /**
     * Returns the player a participant plays.
     *
     * @param peer the participant
     * @return the player of this machine's game the participant plays, or {@code null} for an observer or a peer number without entry
     */
    @Override
    public @Nullable Player getPlayer(@NotNull LockstepPeer peer) {
        return peer.getNumber() < this.peerPlayers.size() ? this.peerPlayers.get(peer.getNumber()) : null;
    }

    /**
     * @return the room's rules
     */
    public @NotNull RollbackSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the sink of the local player's commands: they go out with the input of the next game loop plus the delay
     */
    @Override
    public @NotNull CommandSink getOutgoingSink() {
        return this.outgoing;
    }

    /**
     * @return the controller that hands over every participant's input of the running game loop, for the game's command source
     */
    @Override
    public @NotNull PlayerController getController() {
        return this.controller;
    }

    /**
     * @return the desync detection of the received confirmed state hashes
     */
    @Override
    public @NotNull DesyncMonitor getDesyncMonitor() {
        return this.desyncMonitor;
    }

    /**
     * @return the departures the session took from its transport so far, in their order
     */
    @Override
    public @NotNull List<@NotNull PeerDeparture> getDepartures() {
        return Collections.unmodifiableList(this.departures);
    }

    /**
     * @return the transport's waiting state of the confirmed loops, or {@code null} for a transport that never drops a participant
     */
    @Override
    public @Nullable WaitingPeers getWaitingPeers() {
        return this.transport.getWaitingPeers();
    }

    /**
     * @return the journal of the effects of the game loops that may run again
     */
    public @NotNull FrameEffects getEffects() {
        return this.effects;
    }

    /**
     * @return what the session measured, which its policy reads; the client sets the game loop time there
     */
    public @NotNull RollbackCosts getCosts() {
        return this.costs;
    }

    /**
     * @return the current input delay and mode of the local inputs
     */
    public @NotNull DelayChoice getChoice() {
        return this.choice;
    }

    /**
     * @return the most game loops the session runs again in one call of {@link #runFrame}
     */
    public int getResimulationBudget() {
        return this.resimulationBudget;
    }

    /**
     * Sets the most game loops the session runs again in one call of {@link #runFrame}; a longer rollback continues at the next calls.
     *
     * @param resimulationBudget the game loops, at least {@code 1}
     * @throws IllegalArgumentException if the budget is below {@code 1}
     */
    public void setResimulationBudget(int resimulationBudget) {
        if (resimulationBudget < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid re-simulation budget: {0}", resimulationBudget);
        }

        this.resimulationBudget = resimulationBudget;
    }

    /**
     * Sets the recorder of the confirmed game loops, for example a replay recorder, before the first loop. Each loop is recorded once, when it
     * is confirmed: at once if it runs confirmed ({@link CommandRecorder#startLoop}), otherwise once its inputs are confirmed
     * ({@link CommandRecorder#startConfirmedLoop} with its state hash).
     *
     * @param recorder the recorder, or {@code null} to record nothing
     */
    public void setRecorder(@Nullable CommandRecorder recorder) {
        this.recorder = recorder;
    }

    /**
     * Sets the listener of the confirmed state hashes: it hears the local state hash after every {@link RollbackSettings#getHashInterval()}-th
     * game loop once that loop and every earlier one is confirmed, with the count of loops that ran.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setConfirmedHashListener(@Nullable SyncHashListener listener) {
        this.confirmedHashListener = listener;
    }

    /**
     * Sets the listener of the game loops the session runs, including the runs again after a rollback.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setFrameListener(@Nullable FrameListener listener) {
        this.frameListener = listener;
    }

    /**
     * @return the game loops that ran in the current timeline: the loop {@link #runFrame} runs next
     */
    public int getFrame() {
        return this.step;
    }

    /**
     * @return the game loop at whose start the session stamps the local commands submitted now: they run at that loop plus the delay, or at the
     *         first loop without a sent input if that is later
     */
    public int getStampFrame() {
        return this.stampedLoop + 1;
    }

    /**
     * @return the game loops whose inputs are all confirmed
     */
    public int getConfirmedFrame() {
        return this.confirmed;
    }

    /**
     * @return the rollbacks so far
     */
    public int getRollbackCount() {
        return this.rollbackCount;
    }

    /**
     * @return the game loops run again after rollbacks so far
     */
    public int getResimulatedFrames() {
        return this.resimulatedFrames;
    }

    /**
     * @return the remote inputs so far that arrived different from their prediction
     */
    public int getMispredictionCount() {
        return this.mispredictionCount;
    }

    /**
     * @return the game loops the session held so far to let the other participants catch up
     */
    public int getTimeSyncHolds() {
        return this.timeSyncHolds;
    }

    /**
     * @return the game loops this machine ran ahead of the slowest other participant at the latest call of {@link #runFrame}, by the balanced
     *         estimate of both sides' reports; {@code 0} or less when it does not run ahead
     */
    public int getFrameAdvantage() {
        return this.frameAdvantage;
    }

    /**
     * Returns the measured round trip time to a participant.
     *
     * @param peer the participant
     * @return the round trip time in milliseconds, or {@link FrameInputTransport#UNKNOWN}
     */
    public long getRoundTripMillis(@NotNull LockstepPeer peer) {
        return this.transport.getRoundTripMillis(peer);
    }


    /**
     * Attaches the session to this machine's game before its first game loop: the session computes the state hashes of the confirmed loops
     * itself, so the game's sync hash point is turned off.
     *
     * @param game the game of this machine
     */
    @Override
    public void attach(@NotNull Game game) {
        this.game = game;
        game.getFrameRunner().setSyncHashListener(null, 1);
    }

    /**
     * Runs the next game loop of the game if it may run now. Each call first brings the game up to date ({@link #update}). Then it holds the
     * loop if this machine runs ahead of the others; otherwise it stamps the local commands and runs the next loop if it is confirmed, or, in
     * rollback mode within the rollback depth, with the missing inputs predicted.
     *
     * @param game the game of this machine
     * @return {@code true} if a new game loop ran, {@code false} otherwise (re-simulation continues, the loop is held, or the session waits)
     * @throws IllegalStateException if the game is not the attached one
     * @throws UncheckedIOException  if a received input is not an input of the engine format with commands of the game, or a snapshot does not
     *                               restore
     */
    @Override
    public boolean runFrame(@NotNull Game game) {
        if (!this.update(game) || this.isHeldByTimeSync()) {
            return false;
        }

        this.stampLocalInput();
        this.receiveConfirmedInputs();

        if (this.firstWrongLoop < this.step || this.transport.getLocalDeparture() != null) {
            return false;
        }

        if (this.confirmed > this.step ||
            this.choice.getMode() == InputMode.ROLLBACK && this.frontier - this.confirmed < this.settings.getMaximumRollbackFrames()) {
            this.runLoop(game);

            return true;
        }

        return false;
    }

    /**
     * Brings the game up to date without running a new game loop: takes the confirmed loops and the inputs that arrived, rolls the game back to
     * the first loop that ran with a wrong prediction and runs the loops up to the present again within the re-simulation budget. A client
     * that stops at a loop (the end of a game, a pause) calls it until the loops it ran are confirmed.
     *
     * @param game the game of this machine
     * @return {@code true} if the game reached the present, {@code false} if the session left, or the re-simulation continues at the next call
     * @throws IllegalStateException if the game is not the attached one
     * @throws UncheckedIOException  if a received input is not an input of the engine format with commands of the game, or a snapshot does not
     *                               restore
     */
    public boolean update(@NotNull Game game) {
        if (game != this.game) {
            throw Exceptions.newIllegalStateException("The rollback session runs the game it is attached to.");
        }

        if (this.left || this.transport.getLocalDeparture() != null) {
            return false;
        }

        this.transport.setLocalFrame(this.frontier);
        this.receiveConfirmedInputs();
        this.correctPredictions();

        if (this.firstWrongLoop < this.step) {
            this.rollBack(game);
        }

        if (!this.resimulate(game)) {
            return false;
        }

        this.finalizeLoops(this.step);
        this.updateRoundTrip();

        return true;
    }

    /**
     * Leaves the session through the transport ({@link LockstepTransport#leave}); the session runs no further loop.
     *
     * @param reason the departure reason, the session's own code
     */
    @Override
    public void leave(int reason) {
        if (!this.left) {
            this.left = true;
            this.transport.leave(reason);
        }
    }

    /**
     * Drops the overdue participants on a person's request, the waiting dialog's drop button ({@link LockstepTransport#dropWaitingPeers}).
     */
    @Override
    public void dropWaitingPeers() {
        this.transport.dropWaitingPeers();
    }

    /**
     * Takes every loop the transport confirmed up to the loop about to run: replaces the inputs the session ran with the confirmed ones and
     * marks a loop that ran with another input as the first wrong loop.
     */
    private void receiveConfirmedInputs() {
        while (this.confirmed <= this.step) {
            List<PeerTurn> turns = this.transport.receiveTurns();

            this.takeDepartures();

            if (turns == null) {
                return;
            }

            int loop = this.confirmed;
            LoopInputs slot = this.requireSlot(loop);
            boolean ran = loop < this.step;
            int turnIndex = 0;

            for (int index = 0; index < this.peers.size(); index++) {
                LockstepPeer peer = this.peers.get(index);
                CommandFrame actual;

                if (turnIndex < turns.size() && turns.get(turnIndex).getPeer() == peer) {
                    PeerTurn turn = turns.get(turnIndex++);

                    actual = this.decode(turn, index, loop);
                    this.queueHashCheck(turn, actual, index);
                } else {
                    actual = this.emptyFrames[index];
                }

                CommandFrame used = slot.inputs[index];

                if (ran && (used == null || !actual.hasSameCommands(used))) {
                    this.markWrong(loop, peer);
                }

                slot.inputs[index]    = actual;
                slot.predicted[index] = false;
            }

            this.confirmed++;
        }
    }

    /**
     * Replaces the predicted inputs of the loops that ran with the remote inputs that arrived since, before their loops are confirmed, and
     * marks a loop whose prediction was wrong.
     */
    private void correctPredictions() {
        for (int index = 0; index < this.peers.size(); index++) {
            LockstepPeer peer = this.peers.get(index);

            if (index == this.localIndex || this.departed[index]) {
                continue;
            }

            int end = Math.min(this.transport.getHeldTurns(peer), this.frontier);
            int loop = Math.max(this.checkedInputs[index], this.confirmed);

            for (; loop < end; loop++) {
                LoopInputs slot = this.requireSlot(loop);

                if (!slot.predicted[index]) {
                    continue;
                }

                byte[] bytes = this.transport.peekTurn(peer, loop);

                if (bytes == null) {
                    break;
                }

                CommandFrame actual = this.decode(new PeerTurn(peer, bytes), index, loop);
                CommandFrame used = slot.inputs[index];

                if (loop < this.step && (used == null || !actual.hasSameCommands(used))) {
                    this.markWrong(loop, peer);
                }

                slot.inputs[index]    = actual;
                slot.predicted[index] = false;
            }

            this.checkedInputs[index] = Math.max(this.checkedInputs[index], loop);
        }
    }

    private void markWrong(int loop, @NotNull LockstepPeer peer) {
        this.mispredictionCount++;
        this.firstWrongLoop = Math.min(this.firstWrongLoop, loop);
        LOGGER.debug("ROLLBACK: the input of {0} for loop {1} differs from its prediction.", peer, loop);
    }

    /**
     * Restores the snapshot of the first wrong loop; the loops from there up to the present run again.
     */
    private void rollBack(@NotNull Game game) {
        int loop = this.firstWrongLoop;
        int ringIndex = loop % this.snapshots.length;

        if (this.snapshotLoops[ringIndex] != loop) {
            throw Exceptions.newIllegalStateException("The rollback session holds no snapshot of loop {0}.", loop);
        }

        long start = System.nanoTime();

        try {
            this.snapshots[ringIndex].restore(game);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.costs.addRestore(System.nanoTime() - start);
        this.rollbackCount++;
        LOGGER.debug("ROLLBACK: back to loop {0}, {1} loops run again.", loop, this.frontier - loop);

        this.step           = loop;
        this.firstWrongLoop = NO_LOOP;

        this.effects.rollback(loop);

        FrameListener listener = this.frameListener;

        if (listener != null) {
            listener.onRestore(game, loop);
        }
    }

    /**
     * Runs the loops up to the present again, at most the re-simulation budget.
     *
     * @return {@code true} if the game reached the present, {@code false} if the re-simulation continues at the next call
     */
    private boolean resimulate(@NotNull Game game) {
        int budget = this.resimulationBudget;

        while (this.step < this.frontier) {
            if (budget == 0) {
                return false;
            }

            this.runLoop(game);
            this.resimulatedFrames++;
            budget--;
        }

        return true;
    }

    /**
     * Runs the loop {@link #step}: predicts its missing inputs, captures its snapshot if it is not confirmed yet, records it at once if it is,
     * and runs the game's frame.
     */
    private void runLoop(@NotNull Game game) {
        int loop = this.step;
        LoopInputs slot = this.requireSlot(loop);

        for (int index = 0; index < this.peers.size(); index++) {
            if (slot.inputs[index] != null && !slot.predicted[index]) {
                continue;
            }

            if (index == this.localIndex) {
                byte[] bytes = this.transport.peekTurn(this.localPeer, loop);

                if (bytes == null) {
                    throw Exceptions.newIllegalStateException("The local input of loop {0} was not sent.", loop);
                }

                slot.inputs[index]    = this.decode(new PeerTurn(this.localPeer, bytes), index, loop);
                slot.predicted[index] = false;
            } else {
                LockstepPeer peer = this.peers.get(index);

                slot.inputs[index]    = this.departed[index] ? this.emptyFrames[index]
                                                             : this.prediction.predict(peer, this.getPlayer(peer), loop, this.latestInputs[index]);
                slot.predicted[index] = true;
            }
        }

        this.notifyDepartures(game, loop);
        this.finalizeLoops(loop);

        boolean speculative = loop >= this.confirmed;
        boolean live = !speculative && loop == this.finalized;
        // The snapshot and the state hash are those of the loop's command point, where the random range is active.
        DeterministicRandom random = game.getRandom();
        boolean active = random.setActive(true);

        try {
            if (speculative) {
                int ringIndex = loop % this.snapshots.length;
                StateSnapshotBuffer snapshot = this.snapshots[ringIndex];
                long captureStart = System.nanoTime();

                snapshot.capture(game);
                this.costs.addCapture(System.nanoTime() - captureStart);
                this.snapshotLoops[ringIndex] = loop;

                slot.stateHash = snapshot.getStateHash();
                slot.hashed    = true;
            } else if (loop % this.settings.getHashInterval() == 0) {
                slot.stateHash = game.computeStateHash();
                slot.hashed    = true;
            } else {
                slot.hashed = false;
            }
        } finally {
            random.setActive(active);
        }

        if (live) {
            this.recordHashPoint(slot);
        }

        long start = System.nanoTime();

        this.running      = slot;
        this.liveRecorder = live ? this.recorder : null;

        try {
            game.getFrameRunner().runFrame();
        } finally {
            this.running      = null;
            this.liveRecorder = null;
        }

        this.costs.addSimulation(System.nanoTime() - start);

        this.step++;
        this.frontier = Math.max(this.frontier, this.step);

        FrameListener listener = this.frameListener;

        if (listener != null) {
            listener.onFrame(game, loop);
        }

        this.effects.endFrame(loop);

        if (live) {
            this.finalized = loop + 1;
            this.effects.confirm(this.finalized);
        }
    }

    /**
     * Finalizes the loops that ran before they were confirmed, up to a limit: their state hash points and their recording, in loop order.
     */
    private void finalizeLoops(int limit) {
        int end = Math.min(this.confirmed, limit);

        if (this.finalized >= end) {
            return;
        }

        while (this.finalized < end) {
            LoopInputs slot = this.requireSlot(this.finalized);
            CommandRecorder target = this.recorder;

            if (!slot.hashed) {
                throw Exceptions.newIllegalStateException("Loop {0} of the rollback session ran without its state hash.", this.finalized);
            }

            this.recordHashPoint(slot);

            if (target != null) {
                target.startConfirmedLoop(slot.stateHash);

                for (CommandFrame input : slot.inputs) {
                    if (input != null) {
                        input.submitTo(target);
                    }
                }
            }

            this.finalized++;
        }

        this.effects.confirm(this.finalized);
    }

    /**
     * Records the local state hash before a final loop at every hash interval: for the outgoing inputs, the confirmed hash listener and the
     * desync check of the received hashes that waited for it.
     */
    private void recordHashPoint(@NotNull LoopInputs slot) {
        int frame = slot.loop;

        if (frame == 0 || frame % this.settings.getHashInterval() != 0) {
            return;
        }

        this.stateHashCheck.record(frame, slot.stateHash);
        this.outgoing.setStateHash(frame, slot.stateHash);
        this.latestHashFrame = frame;

        SyncHashListener listener = this.confirmedHashListener;

        if (listener != null) {
            listener.onSyncHash(frame, slot.stateHash);
        }

        for (int index = 0; index < this.pendingHashes.size(); index++) {
            PendingHash pending = this.pendingHashes.get(index);

            if (pending.hashFrame <= frame) {
                this.desyncMonitor.check(pending.turn, frame + 1);
                this.pendingHashes.remove(index--);
            }
        }
    }

    /**
     * Queues the state hash of a confirmed input for the desync check, once per participant and hash frame.
     */
    private void queueHashCheck(@NotNull PeerTurn turn, @NotNull CommandFrame input, int index) {
        if (!input.hasStateHash() || input.getHashFrame() <= this.checkedHashFrames[index]) {
            return;
        }

        this.checkedHashFrames[index] = input.getHashFrame();

        if (input.getHashFrame() <= this.latestHashFrame) {
            this.desyncMonitor.check(turn, this.latestHashFrame + 1);
        } else {
            this.pendingHashes.add(new PendingHash(turn, input.getHashFrame()));
        }
    }

    /**
     * Takes the transport's departures: a departure takes effect at the loop being confirmed, and the listener hears it with the game in its
     * state before that loop; the local participant's own departure is heard at once.
     */
    private void takeDepartures() {
        for (PeerDeparture departure : this.transport.takeDepartures()) {
            int index = this.peers.indexOf(departure.getPeer());
            int loop = this.confirmed;
            PeerDepartureListener listener = this.departureListener;

            this.departures.add(departure);
            LOGGER.debug("ROLLBACK: {0} at loop {1}.", departure, loop);

            if (index >= 0) {
                this.departed[index] = true;
            }

            if (listener == null) {
                continue;
            }

            if (departure.getPeer() == this.localPeer) {
                listener.onDeparture(departure, loop + 1);

                continue;
            }

            this.notices.add(new DepartureNotice(departure, loop));

            if (loop < this.step) {
                this.firstWrongLoop = Math.min(this.firstWrongLoop, loop);
            }
        }
    }

    private void notifyDepartures(@NotNull Game game, int loop) {
        PeerDepartureListener listener = this.departureListener;

        for (int index = 0; index < this.notices.size(); index++) {
            DepartureNotice notice = this.notices.get(index);

            if (notice.loop == loop && listener != null) {
                this.notices.remove(index--);
                listener.onDeparture(notice.departure, loop + 1);
            }
        }
    }

    /**
     * Stamps the local commands at the next new loop plus the delay the policy chooses: never before an input already sent; the loops a longer
     * delay skips get empty inputs.
     */
    private void stampLocalInput() {
        if (this.stampedLoop >= this.step) {
            return;
        }

        this.stampedLoop = this.step;

        DelayChoice chosen = this.policy.choose(this.step, this.costs, this.settings, this.choice);
        int delay = Math.min(chosen.getDelay(), this.settings.getMaximumDelay());
        InputMode mode = this.settings.isRollbackAllowed() ? chosen.getMode() : InputMode.DELAY;

        if (delay != this.choice.getDelay() || mode != this.choice.getMode()) {
            DelayChoice previous = this.choice;

            this.choice = new DelayChoice(delay, mode);
            LOGGER.debug("ROLLBACK: {0} chose {1} from loop {2} on (was {3}).", this.localPeer, this.choice, this.step, previous);
        }

        int target = this.step + delay;

        if (target < this.sentInputs) {
            return;
        }

        while (this.sentInputs < target) {
            this.transport.sendTurn(this.emptyInput);
            this.sentInputs++;
        }

        this.transport.sendTurn(this.outgoing.takeTurn());
        this.sentInputs++;
    }

    /**
     * Tests whether the session holds the next loop: when this machine runs ahead of the slowest other participant by the time sync
     * threshold, at most every {@value #TIME_SYNC_SPACING} loops.
     */
    private boolean isHeldByTimeSync() {
        int advantage = Integer.MIN_VALUE;

        for (int index = 0; index < this.peers.size(); index++) {
            LockstepPeer peer = this.peers.get(index);
            int remoteFrame = this.transport.getRemoteFrame(peer);

            if (index == this.localIndex || this.departed[index] || remoteFrame == FrameInputTransport.UNKNOWN) {
                continue;
            }

            advantage = Math.max(advantage, (this.frontier - remoteFrame - this.transport.getRemoteAdvantage(peer)) / 2);
        }

        this.frameAdvantage = advantage == Integer.MIN_VALUE ? 0 : advantage;

        if (this.frameAdvantage < TIME_SYNC_THRESHOLD || this.frontier - this.lastHeldLoop < TIME_SYNC_SPACING) {
            return false;
        }

        this.lastHeldLoop = this.frontier;
        this.timeSyncHolds++;

        return true;
    }

    private void updateRoundTrip() {
        long worst = RollbackCosts.UNKNOWN;

        for (int index = 0; index < this.peers.size(); index++) {
            if (index != this.localIndex && !this.departed[index]) {
                worst = Math.max(worst, this.transport.getRoundTripMillis(this.peers.get(index)));
            }
        }

        this.costs.setRoundTripMillis(worst);
    }

    private @NotNull CommandFrame decode(@NotNull PeerTurn turn, int index, int loop) {
        CommandFrame input;

        try {
            input = CommandFrame.read(turn, this.getPlayer(turn.getPeer()), this.commands);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        if (loop > this.latestLoops[index]) {
            this.latestInputs[index] = input;
            this.latestLoops[index]  = loop;
        }

        return input;
    }

    /**
     * Returns the input slot of a loop that ran or is about to run; the slot of a new loop is cleared.
     */
    private @NotNull LoopInputs requireSlot(int loop) {
        LoopInputs slot = this.slots[loop % this.slots.length];

        if (slot.loop == loop) {
            return slot;
        }

        if (loop != this.step || slot.loop >= this.finalized) {
            throw Exceptions.newIllegalStateException("The rollback session holds no inputs of loop {0}.", loop);
        }

        slot.reset(loop);

        return slot;
    }
}
