package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDepartureListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Keeps the departures a network session took from its transport, in their order, and which participants departed; its
 * {@link PeerDepartureListener} hears each departure at the tick it takes effect, with the game in its state before that tick. A session takes
 * a departure with the tick it takes effect at ({@link #take}) and tells the log before every run of a tick ({@link #notifyDue}); a departure
 * of the local participant itself is heard at once ({@link #report}).
 */
public final class DepartureLog {
    private final @NotNull SessionRoster roster;
    private final @Nullable PeerDepartureListener listener;

    private final @NotNull List<@NotNull PeerDeparture> departures;
    private final boolean @NotNull [] departed;
    private final @NotNull List<@NotNull PeerDeparture> dueDepartures;
    private int @NotNull [] dueTicks;

    /**
     * Creates a {@link DepartureLog} instance without departure.
     *
     * @param roster   the participants of the session
     * @param listener the receiver of the departures, or {@code null} to only keep them
     */
    public DepartureLog(@NotNull SessionRoster roster, @Nullable PeerDepartureListener listener) {
        this.roster   = roster;
        this.listener = listener;

        this.departures    = new ArrayList<>();
        this.departed      = new boolean[roster.getCount()];
        this.dueDepartures = new ArrayList<>();
        this.dueTicks      = new int[roster.getCount()];
    }

    /**
     * @return the departures taken so far, in their order
     */
    public @NotNull List<@NotNull PeerDeparture> getDepartures() {
        return Collections.unmodifiableList(this.departures);
    }

    /**
     * Tests whether a participant departed.
     *
     * @param index the participant's index in execution order
     * @return {@code true} if a departure of the participant was taken, {@code false} otherwise
     */
    public boolean hasDeparted(int index) {
        return this.departed[index];
    }

    /**
     * Tests whether a peer departed.
     *
     * @param peer the peer
     * @return {@code true} if a departure of the peer was taken, {@code false} otherwise
     */
    public boolean hasDeparted(@NotNull LockstepPeer peer) {
        int index = this.roster.indexOf(peer);

        return index >= 0 && this.departed[index];
    }


    /**
     * Takes a departure that takes effect at a tick: the listener hears it at the next {@link #notifyDue} of that tick.
     *
     * @param departure the departure
     * @param tick      the tick it takes effect at, the same on every machine for another participant's departure
     */
    public void take(@NotNull PeerDeparture departure, int tick) {
        this.add(departure);

        if (this.dueDepartures.size() == this.dueTicks.length) {
            int[] grown = new int[this.dueTicks.length * 2 + 1];

            System.arraycopy(this.dueTicks, 0, grown, 0, this.dueTicks.length);
            this.dueTicks = grown;
        }

        this.dueTicks[this.dueDepartures.size()] = tick;
        this.dueDepartures.add(departure);
    }

    /**
     * Takes a departure the listener hears at once, for example the local participant's own.
     *
     * @param departure the departure
     * @param tick      the tick about to run, with the game in its state before it
     */
    public void report(@NotNull PeerDeparture departure, int tick) {
        PeerDepartureListener receiver = this.listener;

        this.add(departure);

        if (receiver != null) {
            receiver.onDeparture(departure, tick);
        }
    }

    /**
     * Tells the listener the departures that take effect at a tick, before the tick runs, in the order they were taken.
     *
     * @param tick the tick about to run, with the game in its state before it
     */
    public void notifyDue(int tick) {
        PeerDepartureListener receiver = this.listener;
        int kept = 0;

        for (int index = 0; index < this.dueDepartures.size(); index++) {
            PeerDeparture departure = this.dueDepartures.get(index);

            if (this.dueTicks[index] == tick) {
                if (receiver != null) {
                    receiver.onDeparture(departure, tick);
                }
            } else {
                this.dueDepartures.set(kept, departure);
                this.dueTicks[kept] = this.dueTicks[index];
                kept++;
            }
        }

        while (this.dueDepartures.size() > kept) {
            this.dueDepartures.removeLast();
        }
    }

    private void add(@NotNull PeerDeparture departure) {
        int index = this.roster.indexOf(departure.getPeer());

        this.departures.add(departure);

        if (index >= 0) {
            this.departed[index] = true;
        }
    }
}
