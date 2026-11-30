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
import org.fogofwarlabs.sc4j.engine.game.tick.SyncHashListener;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Runs one machine's part of a tick-stamped engine network game over a {@link TickInputTransport}: every participant sends one input per
 * tick, stamped with the tick it runs on, in the engine format ({@link CommandTurn}: the commands and the sender's latest confirmed state
 * hash). Each machine chooses its own input delay and mode ({@link DelayPolicy}, within the room's {@link RollbackSettings}); every machine
 * runs every confirmed tick with the same inputs, whatever each one chose.
 * <p>
 * The client submits the local player's commands to {@link #getOutgoingSink()}; at each new tick the session stamps them with the tick
 * plus its delay. A shorter delay never stamps an input before one already sent (the commands wait for the next tick that may carry them),
 * and the ticks a longer delay skips get empty inputs. The client calls {@link #runTick} at its game speed; the session's
 * {@link #getController()} hands over the inputs of the tick that runs.
 * <p>
 * A tick is confirmed once the input of every participant arrived (the transport's receive). In {@link InputMode#DELAY} the session runs only
 * confirmed ticks and waits otherwise, as classic lockstep, with the transport's waiting state. In {@link InputMode#ROLLBACK} it runs up to
 * {@link RollbackSettings#getMaximumRollbackTicks()} ticks past its confirmed ones and predicts the missing remote inputs
 * ({@link InputPrediction}). The session runs its game through a {@link RollbackTimeline}, which captures a snapshot before each tick that is
 * not confirmed yet; an input that arrives and differs from its prediction replaces the tick's inputs in the timeline, which restores the
 * snapshot of the tick and runs the ticks up to the present again, at most {@link #getResimulationBudget()} ticks per call. Beyond the depth
 * the session waits like delay mode.
 * <p>
 * Only confirmed ticks count: the state hashes of the desync check (every {@link RollbackSettings#getHashInterval()} ticks, carried by the
 * outgoing inputs and compared with every participant's), the replay recording ({@link #setRecorder}) and the confirmed hash listener
 * ({@link #setConfirmedHashListener}). The effects of ticks that may run again go through the timeline's {@link TickEffects} journal, which
 * its {@link TickListener} feeds.
 * <p>
 * A machine that runs ahead of the others holds a tick now and then (tick advantage balancing, {@link #getTickAdvantage()}), so the
 * others' inputs do not arrive late all the time. The session measures the round trip times, the timeline its snapshot and simulation costs
 * ({@link #getCosts()}) for the session's policy; the session logs its mispredictions and choices at debug level, the timeline its rollbacks.
 * <p>
 * The departures of the transport are reported to the {@link PeerDepartureListener} at the tick they take effect, with the game in its state
 * before that tick: a departure of a tick that already ran rolls the game back to it.
 * <p>
 * Determinism contract: the game's command source asks only the session's controller (other controllers would run again in a rollback); the
 * game state must be complete in the game's snapshot, and a tick listener only reads.
 */
public final class RollbackSession implements NetworkSession {
    /**
     * The input delay of delay mode before the policy chose one.
     */
    private static final int INITIAL_DELAY = 2;
    /**
     * The input slots kept beyond the rollback depth: the tick about to run and the tick whose recording waits.
     */
    private static final int SLOT_MARGIN = 2;
    /**
     * The local state hashes kept beyond those of the delay and the rollback depth.
     */
    private static final int HASH_HISTORY_MARGIN = 4;
    /**
     * The tick advantage from which the session holds a tick.
     */
    private static final int TIME_SYNC_THRESHOLD = 1;
    /**
     * The ticks between two held ticks.
     */
    private static final int TIME_SYNC_SPACING = 4;

    private static final @NotNull Logger LOGGER = Logger.of(RollbackSession.class);

    /**
     * Holds the inputs of one tick as the session runs them, with the state hash before the tick: the tick's commands in the session's
     * timeline.
     */
    private final class TickInputSlot implements TickCommands {
        private final @Nullable CommandTurn @NotNull [] inputs;
        private final boolean @NotNull [] predicted;

        private int tick;
        private long stateHash;
        private boolean hashed;
        private boolean speculative;
        private boolean live;

        private TickInputSlot(int peerCount) {
            this.inputs    = new CommandTurn[peerCount];
            this.predicted = new boolean[peerCount];

            this.tick        = -1;
            this.stateHash   = 0L;
            this.hashed      = false;
            this.speculative = false;
            this.live        = false;
        }

        /**
         * Called before every run of the tick, before the timeline captures the tick's snapshot: completes the inputs with the local input and
         * the predicted remote ones, reports the departures of the tick and finalizes the confirmed ticks before it.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepareRun(@NotNull Game game, int tick) {
            RollbackSession.this.prepareInputs(this, game);
        }

        /**
         * Hands over the commands of the tick at its command point, in their order: every participant's input in execution order, confirmed or
         * predicted. A tick that is confirmed as it runs is recorded at once.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands
         */
        @Override
        public void submitCommands(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            RollbackSession.this.submitInputs(this, game, sink);
        }

        private void reset(int tick) {
            Arrays.fill(this.inputs, null);
            Arrays.fill(this.predicted, false);

            this.tick        = tick;
            this.stateHash   = 0L;
            this.hashed      = false;
            this.speculative = false;
            this.live        = false;
        }
    }

    /**
     * Holds a departure that the listener hears at the tick it takes effect.
     */
    private static final class DepartureNotice {
        private final @NotNull PeerDeparture departure;
        private final int tick;

        private DepartureNotice(@NotNull PeerDeparture departure, int tick) {
            this.departure = departure;
            this.tick      = tick;
        }
    }

    /**
     * Holds a received input whose state hash waits for the local hash of its tick.
     */
    private static final class PendingHash {
        private final @NotNull PeerTurn turn;
        private final int hashTick;

        private PendingHash(@NotNull PeerTurn turn, int hashTick) {
            this.turn     = turn;
            this.hashTick = hashTick;
        }
    }

    private final @NotNull TickInputTransport transport;
    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;
    private final @NotNull LockstepPeer localPeer;
    private final @NotNull List<@NotNull LockstepPeer> peers;
    private final @NotNull List<@Nullable Player> peerPlayers;
    private final int localIndex;
    private final @NotNull RollbackSettings settings;
    private final @NotNull DelayPolicy policy;
    private final @NotNull InputPrediction prediction;
    private final @Nullable PeerDepartureListener departureListener;

    private final @NotNull CommandTurnWriter outgoing;
    private final byte @NotNull [] emptyInput;
    private final @NotNull CommandTurn @NotNull [] emptyTurns;
    private final @Nullable CommandTurn @NotNull [] latestInputs;
    private final int @NotNull [] latestTicks;
    private final @NotNull TickInputSlot @NotNull [] slots;
    private final @NotNull RollbackTimeline timeline;
    private final @NotNull StateHashCheck stateHashCheck;
    private final @NotNull DesyncMonitor desyncMonitor;
    private final @NotNull List<@NotNull PeerDeparture> departures;
    private final @NotNull List<@NotNull DepartureNotice> notices;
    private final @NotNull List<@NotNull PendingHash> pendingHashes;
    private final int @NotNull [] checkedInputs;
    private final int @NotNull [] checkedHashTicks;
    private final boolean @NotNull [] departed;

    private @Nullable Game game;
    private @Nullable CommandRecorder recorder;
    private @Nullable SyncHashListener confirmedHashListener;
    private @NotNull DelayChoice choice;
    private int resimulationBudget;
    private int confirmed;
    private int finalized;
    private int sentInputs;
    private int stampedTick;
    private int latestHashTick;
    private int tickAdvantage;
    private int lastHeldTick;
    private boolean left;
    private int mispredictionCount;
    private int timeSyncHolds;

    /**
     * Creates a {@link RollbackSession} instance before the first tick, in rollback mode with the room's allowing it, otherwise in
     * delay mode; the policy adjusts the choice from the first tick on.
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
    public RollbackSession(@NotNull TickInputTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull LockstepPeer localPeer, @NotNull List<@Nullable Player> peerPlayers,
                           @NotNull RollbackSettings settings, @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                           @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        List<LockstepPeer> participants = List.copyOf(transport.getPeers());
        int peerCount = participants.size();
        int depth = settings.getMaximumRollbackTicks();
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

        this.outgoing         = new CommandTurnWriter(peerPlayers.get(localPeer.getNumber()));
        this.emptyInput       = new CommandTurnWriter(null).takeTurn();
        this.emptyTurns       = new CommandTurn[peerCount];
        this.latestInputs     = new CommandTurn[peerCount];
        this.latestTicks      = new int[peerCount];
        this.slots            = new TickInputSlot[depth + SLOT_MARGIN];
        this.timeline         = new RollbackTimeline(ControllerSource.NETWORK);
        this.stateHashCheck   = new StateHashCheck((settings.getMaximumDelay() + depth) / settings.getHashInterval() + HASH_HISTORY_MARGIN);
        this.desyncMonitor    = new DesyncMonitor(this.stateHashCheck, desyncListener);
        this.departures       = new ArrayList<>();
        this.notices          = new ArrayList<>();
        this.pendingHashes    = new ArrayList<>();
        this.checkedInputs    = new int[peerCount];
        this.checkedHashTicks = new int[peerCount];
        this.departed         = new boolean[peerCount];

        for (int index = 0; index < peerCount; index++) {
            this.emptyTurns[index] = CommandTurn.createEmpty(participants.get(index), this.getPlayer(participants.get(index)));
        }

        for (int index = 0; index < this.slots.length; index++) {
            this.slots[index] = new TickInputSlot(peerCount);
        }

        Arrays.fill(this.latestTicks, -1);

        this.game                  = null;
        this.recorder              = null;
        this.confirmedHashListener = null;
        this.choice                = settings.isRollbackAllowed() ? new DelayChoice(initialRollbackDelay, InputMode.ROLLBACK)
                                                                  : new DelayChoice(initialDelay, InputMode.DELAY);
        this.resimulationBudget    = depth;
        this.confirmed             = 0;
        this.finalized             = 0;
        this.sentInputs            = 0;
        this.stampedTick           = -1;
        this.latestHashTick        = 0;
        this.tickAdvantage         = 0;
        this.lastHeldTick          = -TIME_SYNC_SPACING;
        this.left                  = false;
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
     * @return the sink of the local player's commands: they go out with the input of the next tick plus the delay
     */
    @Override
    public @NotNull CommandSink getOutgoingSink() {
        return this.outgoing;
    }

    /**
     * @return the controller that hands over every participant's input of the running tick, for the game's command source
     */
    @Override
    public @NotNull PlayerController getController() {
        return this.timeline.getController();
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
     * @return the transport's waiting state of the confirmed ticks, or {@code null} for a transport that never drops a participant
     */
    @Override
    public @Nullable WaitingPeers getWaitingPeers() {
        return this.transport.getWaitingPeers();
    }

    /**
     * @return the journal of the effects of the ticks that may run again
     */
    public @NotNull TickEffects getEffects() {
        return this.timeline.getEffects();
    }

    /**
     * @return what the session and its timeline measured, which its policy reads; the client sets the tick time there
     */
    public @NotNull RollbackCosts getCosts() {
        return this.timeline.getCosts();
    }

    /**
     * @return the current input delay and mode of the local inputs
     */
    public @NotNull DelayChoice getChoice() {
        return this.choice;
    }

    /**
     * @return the most ticks the session runs again in one call of {@link #runTick}
     */
    public int getResimulationBudget() {
        return this.resimulationBudget;
    }

    /**
     * Sets the most ticks the session runs again in one call of {@link #runTick}; a longer rollback continues at the next calls.
     *
     * @param resimulationBudget the ticks, at least {@code 1}
     * @throws IllegalArgumentException if the budget is below {@code 1}
     */
    public void setResimulationBudget(int resimulationBudget) {
        if (resimulationBudget < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid re-simulation budget: {0}", resimulationBudget);
        }

        this.resimulationBudget = resimulationBudget;
    }

    /**
     * Sets the recorder of the confirmed ticks, for example a replay recorder, before the first tick. Each tick is recorded once, when it
     * is confirmed: at once if it runs confirmed ({@link CommandRecorder#startTick}), otherwise once its inputs are confirmed
     * ({@link CommandRecorder#startConfirmedTick} with its state hash).
     *
     * @param recorder the recorder, or {@code null} to record nothing
     */
    public void setRecorder(@Nullable CommandRecorder recorder) {
        this.recorder = recorder;
    }

    /**
     * Sets the listener of the confirmed state hashes: it hears the local state hash after every {@link RollbackSettings#getHashInterval()}-th
     * tick once that tick and every earlier one is confirmed, with the count of ticks that ran.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setConfirmedHashListener(@Nullable SyncHashListener listener) {
        this.confirmedHashListener = listener;
    }

    /**
     * Sets the listener of the ticks the session runs, including the runs again after a rollback.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setTickListener(@Nullable TickListener listener) {
        this.timeline.setTickListener(listener);
    }

    /**
     * @return the ticks that ran in the current timeline: the tick {@link #runTick} runs next
     */
    public int getTick() {
        return this.timeline.getTick();
    }

    /**
     * @return the tick at whose start the session stamps the local commands submitted now: they run at that tick plus the delay, or at the
     *         first tick without a sent input if that is later
     */
    public int getStampTick() {
        return this.stampedTick + 1;
    }

    /**
     * @return the ticks whose inputs are all confirmed
     */
    public int getConfirmedTick() {
        return this.confirmed;
    }

    /**
     * @return the rollbacks so far
     */
    public int getRollbackCount() {
        return this.timeline.getRollbackCount();
    }

    /**
     * @return the ticks run again after rollbacks so far
     */
    public int getResimulatedTicks() {
        return this.timeline.getResimulatedTicks();
    }

    /**
     * @return the remote inputs so far that arrived different from their prediction
     */
    public int getMispredictionCount() {
        return this.mispredictionCount;
    }

    /**
     * @return the ticks the session held so far to let the other participants catch up
     */
    public int getTimeSyncHolds() {
        return this.timeSyncHolds;
    }

    /**
     * @return the ticks this machine ran ahead of the slowest other participant at the latest call of {@link #runTick}, by the balanced
     *         estimate of both sides' reports; {@code 0} or less when it does not run ahead
     */
    public int getTickAdvantage() {
        return this.tickAdvantage;
    }

    /**
     * Returns the measured round trip time to a participant.
     *
     * @param peer the participant
     * @return the round trip time in milliseconds, or {@link TickInputTransport#UNKNOWN}
     */
    public long getRoundTripMillis(@NotNull LockstepPeer peer) {
        return this.transport.getRoundTripMillis(peer);
    }


    /**
     * Attaches the session to this machine's game before its first tick: the session computes the state hashes of the confirmed ticks
     * itself, so the game's sync hash point is turned off, and the tick time of its costs starts at the game's nominal tick duration until
     * the client sets its own.
     *
     * @param game the game of this machine
     */
    @Override
    public void attach(@NotNull Game game) {
        this.game = game;
        game.getTickRunner().setSyncHashListener(null, 1);
        this.timeline.getCosts().setTickMillis(game.getDefinition().getTickRate().getMilliseconds());
    }

    /**
     * Runs the next tick of the game if it may run now. Each call first brings the game up to date ({@link #update}). Then it holds the
     * tick if this machine runs ahead of the others; otherwise it stamps the local commands and runs the next tick if it is confirmed, or, in
     * rollback mode within the rollback depth, with the missing inputs predicted.
     *
     * @param game the game of this machine
     * @return {@code true} if a new tick ran, {@code false} otherwise (re-simulation continues, the tick is held, or the session waits)
     * @throws IllegalStateException if the game is not the attached one
     * @throws UncheckedIOException  if a received input is not an input of the engine format with commands of the game, or a snapshot does not
     *                               restore
     */
    @Override
    public boolean runTick(@NotNull Game game) {
        if (!this.update(game) || this.isHeldByTimeSync()) {
            return false;
        }

        this.stampLocalInput();
        this.receiveConfirmedInputs();

        if (this.timeline.isDirty() || this.transport.getLocalDeparture() != null) {
            return false;
        }

        int tick = this.timeline.getTick();

        if (this.confirmed > tick ||
            this.choice.getMode() == InputMode.ROLLBACK && this.timeline.getPresentTick() - this.confirmed < this.settings.getMaximumRollbackTicks()) {
            this.timeline.advance(game, this.requireSlot(tick));

            return true;
        }

        return false;
    }

    /**
     * Brings the game up to date without running a new tick: takes the confirmed ticks and the inputs that arrived, rolls the game back to
     * the first tick that ran with a wrong prediction and runs the ticks up to the present again within the re-simulation budget. A client
     * that stops at a tick (the end of a game, a pause) calls it until the ticks it ran are confirmed.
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

        this.transport.setLocalTick(this.timeline.getPresentTick());
        this.receiveConfirmedInputs();
        this.correctPredictions();

        if (!this.timeline.resimulate(game, this.resimulationBudget)) {
            return false;
        }

        this.finalizeTicks(this.timeline.getTick());
        this.updateRoundTrip();

        return true;
    }

    /**
     * Leaves the session through the transport ({@link LockstepTransport#leave}); the session runs no further tick.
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
     * Takes every tick the transport confirmed up to the tick about to run: replaces the inputs the session ran with the confirmed ones, marks a
     * tick that ran with another input as wrong in the timeline and confirms the tick there.
     */
    private void receiveConfirmedInputs() {
        while (this.confirmed <= this.timeline.getTick()) {
            List<PeerTurn> turns = this.transport.receiveTurns();

            this.takeDepartures();

            if (turns == null) {
                return;
            }

            int tick = this.confirmed;
            TickInputSlot slot = this.requireSlot(tick);
            boolean ran = tick < this.timeline.getTick();
            int turnIndex = 0;

            for (int index = 0; index < this.peers.size(); index++) {
                LockstepPeer peer = this.peers.get(index);
                CommandTurn actual;

                if (turnIndex < turns.size() && turns.get(turnIndex).getPeer() == peer) {
                    PeerTurn turn = turns.get(turnIndex++);

                    actual = this.decode(turn, index, tick);
                    this.queueHashCheck(turn, actual, index);
                } else {
                    actual = this.emptyTurns[index];
                }

                CommandTurn used = slot.inputs[index];

                slot.inputs[index]    = actual;
                slot.predicted[index] = false;

                if (ran && (used == null || !actual.hasSameCommands(used))) {
                    this.markWrong(slot, peer);
                }
            }

            this.confirmed++;
            this.timeline.confirm(this.confirmed);
        }
    }

    /**
     * Replaces the predicted inputs of the ticks that ran with the remote inputs that arrived since, before their ticks are confirmed, and
     * marks a tick whose prediction was wrong.
     */
    private void correctPredictions() {
        for (int index = 0; index < this.peers.size(); index++) {
            LockstepPeer peer = this.peers.get(index);

            if (index == this.localIndex || this.departed[index]) {
                continue;
            }

            int end = Math.min(this.transport.getHeldTurns(peer), this.timeline.getPresentTick());
            int tick = Math.max(this.checkedInputs[index], this.confirmed);

            for (; tick < end; tick++) {
                TickInputSlot slot = this.requireSlot(tick);

                if (!slot.predicted[index]) {
                    continue;
                }

                byte[] bytes = this.transport.peekTurn(peer, tick);

                if (bytes == null) {
                    break;
                }

                CommandTurn actual = this.decode(new PeerTurn(peer, bytes), index, tick);
                CommandTurn used = slot.inputs[index];

                slot.inputs[index]    = actual;
                slot.predicted[index] = false;

                if (tick < this.timeline.getTick() && (used == null || !actual.hasSameCommands(used))) {
                    this.markWrong(slot, peer);
                }
            }

            this.checkedInputs[index] = Math.max(this.checkedInputs[index], tick);
        }
    }

    /**
     * Counts a misprediction and marks the tick of an input slot as dirty in the timeline, which runs it again.
     */
    private void markWrong(@NotNull TickInputSlot slot, @NotNull LockstepPeer peer) {
        this.mispredictionCount++;
        this.timeline.setCommands(slot.tick, slot);
        LOGGER.debug("ROLLBACK: the input of {0} for tick {1} differs from its prediction.", peer, slot.tick);
    }

    /**
     * Prepares a run of the tick of an input slot, before the timeline captures its snapshot: predicts its missing inputs, reports its
     * departures, finalizes the confirmed ticks before it and, for a tick that runs confirmed, takes its state hash and its hash point.
     */
    private void prepareInputs(@NotNull TickInputSlot slot, @NotNull Game game) {
        int tick = slot.tick;

        for (int index = 0; index < this.peers.size(); index++) {
            if (slot.inputs[index] != null && !slot.predicted[index]) {
                continue;
            }

            if (index == this.localIndex) {
                byte[] bytes = this.transport.peekTurn(this.localPeer, tick);

                if (bytes == null) {
                    throw Exceptions.newIllegalStateException("The local input of tick {0} was not sent.", tick);
                }

                slot.inputs[index]    = this.decode(new PeerTurn(this.localPeer, bytes), index, tick);
                slot.predicted[index] = false;
            } else {
                LockstepPeer peer = this.peers.get(index);

                slot.inputs[index]    = this.departed[index] ? this.emptyTurns[index]
                                                             : this.prediction.predict(peer, this.getPlayer(peer), tick, this.latestInputs[index]);
                slot.predicted[index] = true;
            }
        }

        this.notifyDepartures(game, tick);
        this.finalizeTicks(tick);

        slot.speculative = tick >= this.confirmed;
        slot.live        = !slot.speculative && tick == this.finalized;
        slot.hashed      = false;

        if (!slot.speculative && tick % this.settings.getHashInterval() == 0) {
            slot.stateHash = game.computeStateHash();
            slot.hashed    = true;
        }

        if (slot.live) {
            this.recordHashPoint(slot);
            this.finalized = tick + 1;
        }
    }

    /**
     * Hands over the inputs of the tick of an input slot at its command point: takes the state hash of a tick that runs before it is confirmed
     * (the one of its snapshot; the game changed nothing between ticks and the command point), and records a tick that runs confirmed at once.
     */
    private void submitInputs(@NotNull TickInputSlot slot, @NotNull Game game, @NotNull CommandSink sink) {
        if (slot.speculative) {
            slot.stateHash = this.timeline.hasSnapshot(slot.tick) ? this.timeline.getSnapshotHash(slot.tick) : game.computeStateHash();
            slot.hashed    = true;
        }

        CommandRecorder target = slot.live ? this.recorder : null;
        CommandSink destination = sink;

        if (target != null) {
            target.startTick(game);
            destination = new CommandSink() {
                @Override
                public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
                    target.submit(player, type, command);
                    sink.submit(player, type, command);
                }
            };
        }

        for (CommandTurn input : slot.inputs) {
            if (input != null) {
                input.submitTo(destination);
            }
        }
    }

    /**
     * Finalizes the ticks that ran before they were confirmed, up to a limit: their state hash points and their recording, in tick order.
     */
    private void finalizeTicks(int limit) {
        int end = Math.min(this.confirmed, limit);

        while (this.finalized < end) {
            TickInputSlot slot = this.requireSlot(this.finalized);
            CommandRecorder target = this.recorder;

            if (!slot.hashed) {
                throw Exceptions.newIllegalStateException("Tick {0} of the rollback session ran without its state hash.", this.finalized);
            }

            this.recordHashPoint(slot);

            if (target != null) {
                target.startConfirmedTick(slot.stateHash);

                for (CommandTurn input : slot.inputs) {
                    if (input != null) {
                        input.submitTo(target);
                    }
                }
            }

            this.finalized++;
        }
    }

    /**
     * Records the local state hash before a final tick at every hash interval: for the outgoing inputs, the confirmed hash listener and the
     * desync check of the received hashes that waited for it.
     */
    private void recordHashPoint(@NotNull TickInputSlot slot) {
        int tick = slot.tick;

        if (tick == 0 || tick % this.settings.getHashInterval() != 0) {
            return;
        }

        this.stateHashCheck.record(tick, slot.stateHash);
        this.outgoing.setStateHash(tick, slot.stateHash);
        this.latestHashTick = tick;

        SyncHashListener listener = this.confirmedHashListener;

        if (listener != null) {
            listener.onSyncHash(tick, slot.stateHash);
        }

        for (int index = 0; index < this.pendingHashes.size(); index++) {
            PendingHash pending = this.pendingHashes.get(index);

            if (pending.hashTick <= tick) {
                this.desyncMonitor.check(pending.turn, this.timeline.getTick());
                this.pendingHashes.remove(index--);
            }
        }
    }

    /**
     * Queues the state hash of a confirmed input for the desync check, once per participant and hash tick.
     */
    private void queueHashCheck(@NotNull PeerTurn turn, @NotNull CommandTurn input, int index) {
        if (!input.hasStateHash() || input.getHashTick() <= this.checkedHashTicks[index]) {
            return;
        }

        this.checkedHashTicks[index] = input.getHashTick();

        if (input.getHashTick() <= this.latestHashTick) {
            this.desyncMonitor.check(turn, this.timeline.getTick());
        } else {
            this.pendingHashes.add(new PendingHash(turn, input.getHashTick()));
        }
    }

    /**
     * Takes the transport's departures: a departure takes effect at the tick being confirmed, and the listener hears it with the game in its
     * state before that tick; the local participant's own departure is heard at once. A departure of a tick that ran makes the tick dirty in
     * the timeline, which rolls the game back to it.
     */
    private void takeDepartures() {
        for (PeerDeparture departure : this.transport.takeDepartures()) {
            int index = this.peers.indexOf(departure.getPeer());
            int tick = this.confirmed;
            PeerDepartureListener listener = this.departureListener;

            this.departures.add(departure);
            LOGGER.debug("ROLLBACK: {0} at tick {1}.", departure, tick);

            if (index >= 0) {
                this.departed[index] = true;
            }

            if (listener == null) {
                continue;
            }

            if (departure.getPeer() == this.localPeer) {
                listener.onDeparture(departure, this.timeline.getTick());

                continue;
            }

            this.notices.add(new DepartureNotice(departure, tick));

            if (tick < this.timeline.getTick()) {
                this.timeline.setCommands(tick, this.requireSlot(tick));
            }
        }
    }

    private void notifyDepartures(@NotNull Game game, int tick) {
        PeerDepartureListener listener = this.departureListener;

        for (int index = 0; index < this.notices.size(); index++) {
            DepartureNotice notice = this.notices.get(index);

            if (notice.tick == tick && listener != null) {
                this.notices.remove(index--);
                listener.onDeparture(notice.departure, tick);
            }
        }
    }

    /**
     * Stamps the local commands at the next new tick plus the delay the policy chooses: never before an input already sent; the ticks a longer
     * delay skips get empty inputs.
     */
    private void stampLocalInput() {
        int tick = this.timeline.getTick();

        if (this.stampedTick >= tick) {
            return;
        }

        this.stampedTick = tick;

        DelayChoice chosen = this.policy.choose(tick, this.timeline.getCosts(), this.settings, this.choice);
        int delay = Math.min(chosen.getDelay(), this.settings.getMaximumDelay());
        InputMode mode = this.settings.isRollbackAllowed() ? chosen.getMode() : InputMode.DELAY;

        if (delay != this.choice.getDelay() || mode != this.choice.getMode()) {
            DelayChoice previous = this.choice;

            this.choice = new DelayChoice(delay, mode);
            LOGGER.debug("ROLLBACK: {0} chose {1} from tick {2} on (was {3}).", this.localPeer, this.choice, tick, previous);
        }

        int target = tick + delay;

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
     * Tests whether the session holds the next tick: when this machine runs ahead of the slowest other participant by the time sync
     * threshold, at most every {@value #TIME_SYNC_SPACING} ticks.
     */
    private boolean isHeldByTimeSync() {
        int present = this.timeline.getPresentTick();
        int advantage = Integer.MIN_VALUE;

        for (int index = 0; index < this.peers.size(); index++) {
            LockstepPeer peer = this.peers.get(index);
            int remoteTick = this.transport.getRemoteTick(peer);

            if (index == this.localIndex || this.departed[index] || remoteTick == TickInputTransport.UNKNOWN) {
                continue;
            }

            advantage = Math.max(advantage, (present - remoteTick - this.transport.getRemoteAdvantage(peer)) / 2);
        }

        this.tickAdvantage = advantage == Integer.MIN_VALUE ? 0 : advantage;

        if (this.tickAdvantage < TIME_SYNC_THRESHOLD || present - this.lastHeldTick < TIME_SYNC_SPACING) {
            return false;
        }

        this.lastHeldTick = present;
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

        this.timeline.getCosts().setRoundTripMillis(worst);
    }

    private @NotNull CommandTurn decode(@NotNull PeerTurn turn, int index, int tick) {
        CommandTurn input;

        try {
            input = CommandTurn.read(turn, this.getPlayer(turn.getPeer()), this.commands);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        if (tick > this.latestTicks[index]) {
            this.latestInputs[index] = input;
            this.latestTicks[index]  = tick;
        }

        return input;
    }

    /**
     * Returns the input slot of a tick that ran or is about to run; the slot of a new tick is cleared.
     */
    private @NotNull TickInputSlot requireSlot(int tick) {
        TickInputSlot slot = this.slots[tick % this.slots.length];

        if (slot.tick == tick) {
            return slot;
        }

        if (tick != this.timeline.getTick() || slot.tick >= this.finalized) {
            throw Exceptions.newIllegalStateException("The rollback session holds no inputs of tick {0}.", tick);
        }

        slot.reset(tick);

        return slot;
    }
}
