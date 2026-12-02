package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the execution state of one trigger for one player in its own fields: the engine default {@link RunningTrigger}, which the standard trigger
 * system creates unless the game creates its own ({@link StandardTriggerSystem.Builder#setRunningTriggerFactory}) and which it hashes and
 * snapshots.
 */
public final class StandardRunningTrigger implements RunningTrigger, StateHashContributor, SnapshotContributor {
    private final @NotNull Trigger trigger;
    private final @NotNull Player player;

    private int actionIndex;
    private int waitRemaining;
    private boolean waiting;
    private boolean repeating;
    private boolean done;

    /**
     * Creates a {@link StandardRunningTrigger} instance that has not run.
     *
     * @param trigger the trigger
     * @param player  the player it runs for
     */
    public StandardRunningTrigger(@NotNull Trigger trigger, @NotNull Player player) {
        this.trigger = trigger;
        this.player  = player;

        this.actionIndex   = 0;
        this.waitRemaining = 0;
        this.waiting       = false;
        this.repeating     = trigger.isRepeating();
        this.done          = false;
    }

    /**
     * @return the trigger
     */
    @Override
    public @NotNull Trigger getTrigger() {
        return this.trigger;
    }

    /**
     * @return the player the trigger runs for
     */
    @Override
    public @NotNull Player getPlayer() {
        return this.player;
    }

    /**
     * @return the index of the action the next run resumes at, {@code 0} when the trigger tests its conditions first
     */
    @Override
    public int getActionIndex() {
        return this.actionIndex;
    }

    /**
     * Sets the index of the action the next run resumes at.
     *
     * @param actionIndex the action index, {@code 0} to test the conditions first
     */
    @Override
    public void setActionIndex(int actionIndex) {
        this.actionIndex = actionIndex;
    }

    /**
     * @return {@code true} if a wait action of the trigger is waiting, {@code false} otherwise
     */
    @Override
    public boolean isWaiting() {
        return this.waiting;
    }

    /**
     * @return the ticks the waiting action still waits
     */
    @Override
    public int getWaitRemaining() {
        return this.waitRemaining;
    }

    /**
     * Sets the wait of a wait action.
     *
     * @param waiting       whether the action waits
     * @param waitRemaining the ticks it still waits
     */
    @Override
    public void setWait(boolean waiting, int waitRemaining) {
        this.waiting       = waiting;
        this.waitRemaining = waitRemaining;
    }

    /**
     * @return {@code true} if the trigger runs again each time its conditions hold, {@code false} if it is done after one run
     */
    @Override
    public boolean isRepeating() {
        return this.repeating;
    }

    /**
     * Sets whether the trigger runs again each time its conditions hold.
     *
     * @param repeating whether the trigger repeats
     */
    @Override
    public void setRepeating(boolean repeating) {
        this.repeating = repeating;
    }

    /**
     * @return {@code true} if the trigger ran and does not repeat, so it does not run again, {@code false} otherwise
     */
    @Override
    public boolean isDone() {
        return this.done;
    }

    /**
     * Sets whether the trigger is done.
     *
     * @param done whether the trigger is done
     */
    @Override
    public void setDone(boolean done) {
        this.done = done;
    }


    /**
     * Mixes the execution state into a state hash: the action index, the wait, the repeating and the done flag.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        hash.mix(this.actionIndex);
        hash.mix(this.waitRemaining);
        hash.mixBoolean(this.waiting);
        hash.mixBoolean(this.repeating);
        hash.mixBoolean(this.done);
    }

    /**
     * Writes this part of the simulation state: the action index, the remaining wait, the waiting, repeating and done flags.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.actionIndex);
        writer.writeInt(this.waitRemaining);
        writer.writeBoolean(this.waiting);
        writer.writeBoolean(this.repeating);
        writer.writeBoolean(this.done);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.actionIndex   = reader.readInt();
        this.waitRemaining = reader.readInt();
        this.waiting       = reader.readBoolean();
        this.repeating     = reader.readBoolean();
        this.done          = reader.readBoolean();
    }
}
