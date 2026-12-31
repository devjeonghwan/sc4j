package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationControlListener;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Receives the ticks and the ends of the games. A tick is sent to the script code when it is reported. An end is stored until
 * {@link GameDomain#sendEnds()} sends it, and the last end is available after that ({@link #describeLastEnd()}).
 */
final class GameEvents implements SimulationControlListener {
    private static final @NotNull String TICK_EVENT = "tick";

    /**
     * Holds an end and the number of ticks that its game ran.
     */
    private static final class ReportedEnd {
        private final @NotNull SimulationEnd end;
        private int tick;

        private ReportedEnd(@NotNull SimulationEnd end, int tick) {
            this.end  = end;
            this.tick = tick;
        }
    }

    /**
     * Describes an end for an event, the state and the result of an advance.
     *
     * @param end  the end
     * @param tick the number of ticks the game ran
     * @return the values {@code reason}, {@code message}, {@code tick} and {@code details}
     */
    static @NotNull Map<@NotNull String, @Nullable Object> describeEnd(@NotNull SimulationEnd end, int tick) {
        Map<String, Object> described = new LinkedHashMap<>();

        described.put("reason", end.getReason());
        described.put("message", end.getMessage());
        described.put("tick", tick);
        described.put("details", end.getDetails());

        return described;
    }


    private final @NotNull SimulationControl simulation;
    private final @NotNull ControlConsole console;

    private final @NotNull List<@NotNull ReportedEnd> pendingEnds;
    private @Nullable ReportedEnd lastEnd;

    /**
     * Creates a {@link GameEvents} instance without ends.
     *
     * @param simulation the simulation control of the client
     * @param console    the console whose script code receives the ticks
     */
    GameEvents(@NotNull SimulationControl simulation, @NotNull ControlConsole console) {
        this.simulation = simulation;
        this.console    = console;

        this.pendingEnds = new ArrayList<>();
        this.lastEnd     = null;
    }


    /**
     * Called after each tick of the shown game, including the ticks of a game that is not held, the ticks of a replay's seek and ticks that run
     * again after a restore. One update of a game that is not held can run several ticks.
     *
     * @param tick the number of ticks the game ran, this one included ({@link SimulationControl#getTick})
     */
    @Override
    public void onTick(int tick) {
        ReportedEnd last = this.lastEnd;

        // An end that is reported during a tick has the tick count before that tick.
        if (last != null && this.simulation.findEnd() == last.end) {
            last.tick = tick;
        }

        this.console.sendEvent(TICK_EVENT, tick);
    }

    /**
     * Called exactly once for each game that ended: for the first end of a shown game, or for an end passed to {@link SimulationControl#end} while
     * no game is shown. During the call {@link SimulationControl#findEnd} returns the end and {@link SimulationControl#getTick} the number of ticks
     * of that game. {@link SimulationControl#findSession} returns its session if the game is still shown.
     * <p>
     * If {@link SimulationControl#end} is called during a tick, this call can precede the {@link #onTick} call of that tick. For a game that was
     * shown and left while a scene opened, the call follows when the result of the opening is known ({@link SimulationControl#beginOpening}).
     *
     * @param end the end
     */
    @Override
    public void onEnded(@NotNull SimulationEnd end) {
        ReportedEnd reported = new ReportedEnd(end, this.simulation.getTick());

        this.lastEnd = reported;
        this.pendingEnds.add(reported);
    }

    /**
     * Removes the stored ends that were not sent.
     *
     * @return the ends in the order of their reports, each as {@link #describeEnd} describes it
     */
    @NotNull List<@NotNull Map<@NotNull String, @Nullable Object>> removePendingEnds() {
        List<Map<String, Object>> described = new ArrayList<>();

        for (ReportedEnd reported : this.pendingEnds) {
            described.add(describeEnd(reported.end, reported.tick));
        }

        this.pendingEnds.clear();

        return described;
    }

    /**
     * @return the last end as {@link #describeEnd} describes it, or {@code null} if no game ended
     */
    @Nullable Map<@NotNull String, @Nullable Object> describeLastEnd() {
        ReportedEnd reported = this.lastEnd;

        return reported != null ? describeEnd(reported.end, reported.tick) : null;
    }
}
