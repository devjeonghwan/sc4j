package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.SceneSession;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsole;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationControlListener;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lets a program outside control a client over the connection of a {@link ScriptInspector}: its games, its input and its pictures, by the
 * domains {@code Game}, {@code Page} and {@code Input} and by script code, which has the object {@code control}. The client of a launch request
 * with a control port has one ({@link SceneClient#findControl()}).
 * <p>
 * Each game starts held before its first tick and runs on request ({@link #getSimulation()}). A {@link SceneSession} shows its games to the
 * control; a scene without one calls {@link SimulationControl#show}, {@link SimulationControl#leave} and {@link SimulationControl#end} itself.
 * <p>
 * A mod adds script functions while its first scene is created ({@link #addConsoleApi}), and domains at any time ({@link #addDomain}). Without
 * the script runtime, for example on a platform without its native library, the domains work and script code does not.
 * <p>
 * All methods belong to the client thread. Requests and script code run at the start of a frame, before the scenes update; an operation that
 * takes frames answers after the frame that shows its result.
 */
public final class ClientControl {
    private static final @NotNull Logger LOGGER = Logger.of(ClientControl.class);

    private static final @NotNull String CONSOLE_NAME = "Client";
    private static final @NotNull String CLOSED_MESSAGE = "The client closed";

    private static final @NotNull String TICK_EVENT = "tick";
    private static final @NotNull String ENDED_EVENT = "ended";

    /**
     * Holds an end that was not sent yet, with the tick at which the control heard it and the session of the game, {@code null} for a game that
     * was never shown.
     */
    private static final class PendingEnd {
        private final @NotNull SimulationEnd end;
        private final int tick;
        private final @Nullable GameSession session;

        private PendingEnd(@NotNull SimulationEnd end, int tick, @Nullable GameSession session) {
            this.end     = end;
            this.tick    = tick;
            this.session = session;
        }
    }

    /**
     * Hands the ticks to the script code and keeps the ends until the frame tells them.
     */
    private final class GameListener implements SimulationControlListener {
        /**
         * Called after each tick of the shown game, also when several ticks run in one update of a released game.
         *
         * @param tick the number of ticks the game ran, {@code 1} after the first
         */
        @Override
        public void onTick(int tick) {
            ClientControl.this.sendScriptEvent(TICK_EVENT, tick);
        }

        /**
         * Called once when a game ended.
         *
         * @param end the end
         */
        @Override
        public void onEnded(@NotNull SimulationEnd end) {
            SimulationControl control = ClientControl.this.simulation;

            ClientControl.this.pendingEnds.add(new PendingEnd(end, control.getTick(), control.findSession()));
        }
    }

    /**
     * Tells whether two sessions play the same game, as two over the same driver do.
     */
    private static boolean isSameGame(@Nullable GameSession first, @Nullable GameSession second) {
        return first != null && second != null && first.getDriver() == second.getDriver();
    }


    private final @NotNull SceneClient client;
    private final int port;

    private final @NotNull SimulationControl simulation;
    private final @NotNull ControlOperations operations;

    private final @NotNull ScriptInspector inspector;
    private final @NotNull GameDomain gameDomain;
    private final @NotNull PageDomain pageDomain;
    private final @NotNull InputDomain inputDomain;

    private final @NotNull List<@NotNull ScriptConsoleApi> consoleApis;
    private @Nullable ScriptConsole console;
    private boolean consoleOpened;

    private final @NotNull List<@NotNull PendingEnd> pendingEnds;
    private @Nullable GameSession sessionBeforeOpen;
    private int endsBeforeOpen;

    private long hostTime;
    private int framebufferWidth;
    private int framebufferHeight;

    /**
     * Creates a {@link ClientControl} instance whose port is closed ({@link #start()}).
     *
     * @param client the client
     * @param port   the port, or {@code 0} for a free one
     */
    @ApiStatus.Internal
    @ClosedToMods("Use SceneClient.findControl().")
    public ClientControl(@NotNull SceneClient client, int port) {
        this.client = client;
        this.port   = port;

        this.simulation = new SimulationControl(true);
        this.operations = new ControlOperations(this.simulation);

        this.inspector   = new ScriptInspector(client.getRun().getContext().getManifest().getId(), client.getWork());
        this.gameDomain  = new GameDomain(this);
        this.pageDomain  = new PageDomain(this);
        this.inputDomain = new InputDomain(client.getInjectedInput());

        this.consoleApis   = new ArrayList<>();
        this.console       = null;
        this.consoleOpened = false;

        this.pendingEnds       = new ArrayList<>();
        this.sessionBeforeOpen = null;
        this.endsBeforeOpen    = 0;

        this.hostTime          = 0L;
        this.framebufferWidth  = 0;
        this.framebufferHeight = 0;

        this.simulation.addListener(new GameListener());

        // A request waits as long as the frame that runs, such as one that loads a game.
        this.inspector.setRequestTimeout(null);
        this.inspector.addDomain(this.gameDomain);
        this.inspector.addDomain(this.pageDomain);
        this.inspector.addDomain(this.inputDomain);

        this.consoleApis.add(new ControlScript(this));
    }

    /**
     * @return what holds and advances the games of the client; the scene that runs a game shows it there
     */
    public @NotNull SimulationControl getSimulation() {
        return this.simulation;
    }

    /**
     * Returns the address of the WebSocket on which the control listens.
     *
     * @return the {@code ws://} address
     * @throws IllegalStateException if the client did not start or is closed
     */
    public @NotNull String getSocketUrl() {
        String socketUrl = this.inspector.findSocketUrl();

        if (socketUrl == null) {
            throw Exceptions.newIllegalStateException("The control port is closed.");
        }

        return socketUrl;
    }

    /**
     * @return the client
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the operations of the requests and the script code
     */
    @NotNull ControlOperations getOperations() {
        return this.operations;
    }

    /**
     * @return the inspector whose connections send the requests
     */
    @NotNull ScriptInspector getInspector() {
        return this.inspector;
    }

    /**
     * @return the domain that sends the pictures of the script code
     */
    @NotNull PageDomain getPageDomain() {
        return this.pageDomain;
    }

    /**
     * @return the console of the script code, or {@code null} while none is open, as without the script runtime
     */
    @Nullable ScriptConsole findConsole() {
        return this.console;
    }

    /**
     * @return the framebuffer width of the frame in pixels
     */
    int getFramebufferWidth() {
        return this.framebufferWidth;
    }

    /**
     * @return the framebuffer height of the frame in pixels
     */
    int getFramebufferHeight() {
        return this.framebufferHeight;
    }

    /**
     * @return {@code true} if the window of the frame has no framebuffer, {@code false} otherwise
     */
    boolean isMinimized() {
        return this.framebufferWidth <= 0 || this.framebufferHeight <= 0;
    }

    /**
     * @return the client time of the frame in milliseconds
     */
    @ApiStatus.Internal
    public long getTime() {
        return this.simulation.getTime(this.hostTime);
    }

    /**
     * Tells whether the client takes the input of the person at the window: while its time follows the host, as in menus and in a game that
     * runs freely.
     *
     * @return {@code true} if the client takes the person's input, {@code false} while the control holds the time
     */
    @ApiStatus.Internal
    public boolean isPersonHeard() {
        return !this.simulation.isClockHeld();
    }

    /**
     * Tells whether the next frame has work of the control, for which no wait should delay it.
     *
     * @return {@code true} while an advance or another operation is under way, {@code false} otherwise
     */
    @ApiStatus.Internal
    public boolean isBusy() {
        return this.operations.isBusy() || this.simulation.findAdvance() != null;
    }

    /**
     * Tells whether an advance waits for the game that the client loads.
     *
     * @return {@code true} while an advance is under way and no game is shown, {@code false} otherwise
     */
    @ApiStatus.Internal
    public boolean isGameAwaited() {
        SimulationAdvance advance = this.simulation.findAdvance();

        return advance != null && advance.findStop() == null && this.simulation.getState() == SimulationControl.State.LOADING;
    }

    /**
     * Tells whether the client only waits for a request: its time stands and no operation is under way.
     *
     * @return {@code true} if the client may wait between two frames, {@code false} otherwise
     */
    @ApiStatus.Internal
    public boolean isIdle() {
        return this.simulation.isClockHeld() && !this.isBusy();
    }

    /**
     * Tells whether the frame is drawn even if its scene skipped it: the frame an advance stopped in, or one that a picture waits for. Asked
     * after {@link #endUpdate()}.
     *
     * @return {@code true} if the frame must be drawn, {@code false} if the scene decides
     */
    @ApiStatus.Internal
    public boolean isPictureWanted() {
        SimulationAdvance advance = this.simulation.findAdvance();
        boolean stopped = advance != null && advance.findStop() != null;

        return this.simulation.isFrameDrawn() && (stopped || this.operations.isPictureWanted());
    }


    /**
     * Adds functions and preludes for the script code, after those of the object {@code control}. A mod calls it while it creates its first
     * scene; the console opens after that.
     *
     * @param api the functions and preludes
     * @throws IllegalStateException if the console was opened already
     */
    public void addConsoleApi(@NotNull ScriptConsoleApi api) {
        if (this.consoleOpened) {
            throw Exceptions.newIllegalStateException("The script functions of a mod are added while its first scene is created.");
        }

        this.consoleApis.add(api);
    }

    /**
     * Adds a domain. Its methods run on the client thread at the start of a frame.
     *
     * @param domain the domain
     * @throws IllegalArgumentException if there is a domain of the name
     */
    public void addDomain(@NotNull ScriptInspectorDomain domain) {
        this.inspector.addDomain(domain);
    }

    /**
     * Sends an event of an added domain to the connections that have the domain enabled.
     *
     * @param domain     the domain
     * @param event      the name of the event without the domain
     * @param parameters the parameters of the event, JSON values
     * @throws IllegalArgumentException if the domain was not added or the parameters hold another value
     */
    public void sendEvent(@NotNull ScriptInspectorDomain domain, @NotNull String event,
                          @NotNull Map<@NotNull String, @Nullable Object> parameters) {
        this.inspector.sendEvent(domain, event, parameters);
    }

    /**
     * Calls the listeners of an event that script code added with {@code control.on}. Does nothing without the script runtime.
     *
     * @param event  the name of the event
     * @param values the values that the listeners get, plain values of {@link org.fogofwarlabs.sc4j.engine.script.ScriptMachine}
     * @throws IllegalArgumentException if a value is no plain value
     * @throws IllegalStateException    if a function of the script code runs
     */
    public void sendScriptEvent(@NotNull String event, @Nullable Object @NotNull ... values) {
        ScriptConsole current = this.console;

        if (current != null) {
            current.sendEvent(event, values);
        }
    }


    /**
     * Opens the port.
     *
     * @throws IOException if the port cannot be opened, for example since another program uses it
     */
    @ApiStatus.Internal
    public void start() throws IOException {
        try {
            this.inspector.start(this.port);
        } catch (IOException exception) {
            throw Exceptions.newIOException(exception, "The control port {0} cannot be opened: {1}", String.valueOf(this.port),
                                            exception.getMessage());
        }
    }

    /**
     * Opens the console of the script code with the object {@code control} and the APIs of the mod. Without the script runtime a warning is
     * logged and the control goes on without a console.
     *
     * @throws ModException if a prelude fails
     */
    @ApiStatus.Internal
    public void openConsole() throws ModException {
        this.consoleOpened = true;

        try {
            this.console = ScriptConsole.open(CONSOLE_NAME, this.client.getWork(), this.inspector, this.consoleApis);
        } catch (IOException exception) {
            LOGGER.warning("CONTROL: no script code runs: {0}", exception.getMessage());
        } catch (ScriptException exception) {
            throw ModException.create(exception, "The script functions of the client control failed: {0}", exception.getMessage());
        }
    }

    /**
     * Tells that a scene is opened next, before it can show a game.
     */
    @ApiStatus.Internal
    public void beginOpen() {
        this.sessionBeforeOpen = this.simulation.findSession();
        this.endsBeforeOpen    = this.pendingEnds.size();
    }

    /**
     * Tells that the scene of the last {@link #beginOpen()} failed to open. Its game ends once with {@link SimulationEnd#ERROR_REASON}, whether
     * the scene did not show it yet, still shows it or left it as it failed. A game that was shown before stays, and a game that ended for
     * another reason than that it was left keeps its end.
     *
     * @param failure what the scene threw
     */
    @ApiStatus.Internal
    public void failOpen(@NotNull Exception failure) {
        GameSession shown = this.simulation.findSession();

        if (isSameGame(shown, this.sessionBeforeOpen)) {
            return;
        }

        PendingEnd known = shown == null ? this.findEndOfOpen() : null;

        if (known != null && !known.end.getReason().equals(SimulationEnd.LEFT_REASON)) {
            return;
        }

        String message = failure.getMessage();

        this.pendingEnds.remove(known);
        this.simulation.end(new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).setMessage(message != null ? message : failure.toString()).build());
        this.simulation.leave();
    }

    /**
     * Finds the end of the game that the scene of the last {@link #beginOpen()} showed and left, or returns {@code null} if it left none.
     */
    private @Nullable PendingEnd findEndOfOpen() {
        for (int index = this.pendingEnds.size() - 1; index >= this.endsBeforeOpen; index--) {
            PendingEnd pending = this.pendingEnds.get(index);

            if (pending.session != null && !isSameGame(pending.session, this.sessionBeforeOpen)) {
                return pending;
            }
        }

        return null;
    }

    /**
     * Begins a frame: runs the requests, starts the operations and moves the client time.
     *
     * @param hostTime          the host time of the frame in milliseconds
     * @param framebufferWidth  the framebuffer width in pixels, {@code 0} while the window is minimized
     * @param framebufferHeight the framebuffer height in pixels, {@code 0} while the window is minimized
     * @return the client time of the frame in milliseconds; {@link #getTime()} gives it again after a scene opened
     */
    @ApiStatus.Internal
    public long beginFrame(long hostTime, int framebufferWidth, int framebufferHeight) {
        this.hostTime          = hostTime;
        this.framebufferWidth  = framebufferWidth;
        this.framebufferHeight = framebufferHeight;

        this.releaseInput();
        this.operations.beginFrame();
        this.inspector.runRequests();
        this.operations.run();
        this.cancelOnQuit();

        long time = this.simulation.beginFrame(hostTime);

        this.sendEnds();

        return time;
    }

    /**
     * Releases the keys and buttons that programs hold down while none is connected, also those of a request that ran after its connection
     * closed.
     */
    private void releaseInput() {
        if (!this.inspector.isConnected()) {
            this.inputDomain.releaseHeld();
        }
    }

    private void cancelOnQuit() {
        if (this.client.isQuitRequested()) {
            this.operations.cancelAdvance();
        }
    }

    /**
     * Ends the update of a frame, after the scenes updated: tells the end of a game, and skips the drawing while an advance goes on.
     */
    @ApiStatus.Internal
    public void endUpdate() {
        this.sessionBeforeOpen = null;

        this.simulation.endUpdate();
        this.cancelOnQuit();
        this.sendEnds();

        if (!this.simulation.isFrameDrawn()) {
            this.client.skipFrame();
        }
    }

    /**
     * Ends a frame, drawn or not: answers the operations that are done.
     *
     * @param drawn whether the frame was drawn
     */
    @ApiStatus.Internal
    public void endFrame(boolean drawn) {
        this.simulation.endFrame();
        this.operations.endFrame(drawn);
    }

    private void sendEnds() {
        List<PendingEnd> ends = List.copyOf(this.pendingEnds);

        this.pendingEnds.clear();

        for (PendingEnd pending : ends) {
            // A tick that ran while the end was told is counted by now, unless another game shows already.
            int tick = this.simulation.findEnd() == pending.end ? this.simulation.getTick() : pending.tick;
            Map<String, Object> parameters = GameDomain.describeEnd(pending.end, tick);

            this.inspector.sendEvent(this.gameDomain, ENDED_EVENT, parameters);
            this.sendScriptEvent(ENDED_EVENT, parameters);
        }
    }


    /**
     * Closes the control after the scenes closed: tells an end that is left, answers the open operations with an error, closes the console,
     * then sends what waits to the connections and closes the port.
     */
    @ApiStatus.Internal
    public void close() {
        ScriptConsole opened = this.console;

        this.sendEnds();
        this.operations.failAll(CLOSED_MESSAGE);

        this.console = null;

        if (opened != null) {
            opened.close();
        }

        this.inspector.stop();
    }
}
