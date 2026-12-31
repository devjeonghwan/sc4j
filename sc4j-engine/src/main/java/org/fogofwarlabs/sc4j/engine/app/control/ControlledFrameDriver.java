package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.engine.app.FrameDriver;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.TickTimeLimit;
import org.fogofwarlabs.sc4j.engine.session.TickWatch;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.function.LongSupplier;

/**
 * Drives the frames of a client that an external program controls. It opens the control port, runs the requests and the operations of the program
 * at the start of each frame, and reads the client time from the {@link SimulationControl}, which holds and advances the shown game.
 * <p>
 * A {@link TickWatch} requests the end of a tick that exceeds its time limit ({@link SimulationControl#findTickTimeLimit()}).
 * <p>
 * The frames of an advance are not drawn, except its last one. Window input reaches the client only while the client time follows the host time
 * ({@link WindowInputFilter}).
 */
@ApiStatus.Internal
public final class ControlledFrameDriver implements FrameDriver {
    private static final @NotNull String CLOSED_MESSAGE = "The client closed.";

    private final @NotNull SceneClient client;
    private final int port;

    private final @NotNull ScriptInspector inspector;
    private final @NotNull ControlConsole console;

    private final @NotNull SimulationControl simulation;
    private final @NotNull GameDomain gameDomain;
    private final @NotNull TickWatch tickWatch;

    private final @NotNull ControlOperations operations;
    private final @NotNull ControlInput input;
    private final @NotNull FramePictures pictures;

    private final @NotNull WindowInputFilter windowInputFilter;
    private final @NotNull ClientControl control;

    private long hostTime;

    /**
     * Creates a {@link ControlledFrameDriver} instance whose port is closed ({@link #start()}).
     *
     * @param client the client
     * @param port   the port, or {@code 0} for a free one
     */
    @ClosedToMods("Use SceneClient.findControl().")
    public ControlledFrameDriver(@NotNull SceneClient client, int port) {
        this.client = client;
        this.port   = port;

        this.inspector = new ScriptInspector(client.getRun().getContext().getManifest().getId(), client.getWork());
        this.console   = new ControlConsole(this.inspector, client.getWork());

        this.simulation = new SimulationControl();

        this.operations = new ControlOperations(this.simulation);
        this.input      = new ControlInput(client.getInjectedInput());
        this.pictures   = new FramePictures(client);

        GameEvents events = new GameEvents(this.simulation, this.console);
        ControlledGame game = new ControlledGame(client, this.simulation, events);
        PageDomain pageDomain = new PageDomain(this.inspector, this.operations, game, this.pictures);

        this.gameDomain = new GameDomain(this.inspector, this.console, this.operations, game, events);
        this.tickWatch  = new TickWatch(this.simulation::findTickTimeLimit, this.gameDomain::sendTickStalled);

        this.windowInputFilter = new WindowInputFilter(this.simulation);
        this.control           = new ClientControl(this.simulation, this.inspector, this.console);

        this.hostTime = 0L;

        this.simulation.addListener(events);

        // Requests have no time limit. A frame that loads a game can be longer than the default limit.
        this.inspector.setRequestTimeout(null);
        this.inspector.addDomain(this.gameDomain);
        this.inspector.addDomain(pageDomain);
        this.inspector.addDomain(new InputDomain(this.inspector, this.operations, this.input));

        this.console.addApi(new ControlScript(this.inspector, pageDomain, this.operations, game, this.input));
    }

    /**
     * @return the control of the client, or {@code null} if the client has none
     */
    @Override
    public @NotNull ClientControl findControl() {
        return this.control;
    }

    /**
     * Returns the current client time. In a client with a control, a game that is shown within a frame can change it.
     *
     * @return the client time in milliseconds
     */
    @Override
    public long getTime() {
        return this.simulation.getTime(this.hostTime);
    }

    /**
     * Returns whether new window input reaches the client ({@link #acceptWindowInput}).
     *
     * @return {@code true} if window input is accepted, {@code false} otherwise
     */
    @Override
    public boolean isWindowInputAccepted() {
        return this.windowInputFilter.isOpen();
    }

    /**
     * Returns whether a drag may clip the pointer of the window.
     *
     * @return {@code true} if a drag may clip the pointer, {@code false} otherwise
     */
    @Override
    public boolean canClipPointer() {
        return false;
    }

    /**
     * Returns how the frame loop waits after the frame that ended.
     * <p>
     * The next frame starts immediately while an operation is pending or runs, except for an advance that is pending until a game is shown while the
     * window is minimized. The frame loop waits for window events while the client time is held and there is no operation.
     *
     * @param minimized {@code true} if the window is minimized and has no framebuffer, {@code false} otherwise
     * @return the wait
     */
    @Override
    public @NotNull Wait getWait(boolean minimized) {
        if (this.operations.isBusy()) {
            return minimized && this.isGameAwaited() ? Wait.EVENTS : Wait.NONE;
        }

        return minimized || this.simulation.isClockHeld() ? Wait.EVENTS : Wait.FRAME_LIMIT;
    }

    private boolean isGameAwaited() {
        SimulationAdvance advance = this.simulation.findAdvance();

        return advance != null && advance.findStop() == null && this.simulation.getState() == SimulationControl.State.LOADING;
    }


    /**
     * Prepares the driver before the first scene is created.
     * <p>
     * Opens the control port and starts the watch of the ticks.
     *
     * @throws IOException if a port that the driver needs cannot be opened
     */
    @Override
    public void start() throws IOException {
        try {
            this.inspector.start(this.port);
        } catch (IOException exception) {
            throw Exceptions.newIOException(exception, "The control port {0} cannot be opened: {1}", String.valueOf(this.port),
                                            exception.getMessage());
        }

        this.tickWatch.start(this.client.getWork());
    }

    /**
     * Opens the script console after the first scene was created and before it opens. Does nothing for a driver without a console.
     * <p>
     * If the script runtime is not available, a warning is logged and no console opens.
     *
     * @throws ModException if a prelude of the console fails
     */
    @Override
    public void openConsole() throws ModException {
        this.console.open();
    }

    /**
     * Begins the opening of a scene.
     */
    @Override
    public void beginOpening() {
        this.simulation.beginOpening();
    }

    /**
     * Ends the opening of a scene that did not fail.
     */
    @Override
    public void endOpening() {
        this.simulation.endOpening();
    }

    /**
     * Ends the opening of a scene that failed.
     * <p>
     * The game of the scene ends with the end of the failure ({@link SimulationEnd#ofFailure(Throwable, TickTimeLimit)},
     * {@link SimulationControl#failOpening}).
     *
     * @param failure the exception that the scene threw
     */
    @Override
    public void failOpening(@NotNull Exception failure) {
        this.simulation.failOpening(SimulationEnd.ofFailure(failure, this.simulation.findTickTimeLimit()));
    }

    /**
     * Begins a frame and sets the client time.
     * <p>
     * Runs the requests and starts the operations before the client time is set, and sends the pending ends after it.
     *
     * @param hostTime          the time in milliseconds that the frame loop passes to the frame
     * @param framebufferWidth  the framebuffer width in pixels, {@code 0} while the window is minimized
     * @param framebufferHeight the framebuffer height in pixels, {@code 0} while the window is minimized
     */
    @Override
    public void beginFrame(long hostTime, int framebufferWidth, int framebufferHeight) {
        this.hostTime = hostTime;
        this.pictures.setSize(framebufferWidth, framebufferHeight);

        // Releases the injected keys and buttons while no program is connected.
        if (!this.inspector.isConnected()) {
            this.input.releaseHeld();
        }

        this.operations.beginFrame();
        this.inspector.runRequests();
        this.operations.run();
        this.cancelOnQuit();

        this.simulation.beginFrame(hostTime);
        this.gameDomain.sendEnds();
    }

    /**
     * Reads the time that stamps a button press of the window.
     *
     * @param inputClock the input clock of the client in milliseconds
     * @return the time in milliseconds
     */
    @Override
    public long readInputTime(@NotNull LongSupplier inputClock) {
        return this.getTime();
    }

    /**
     * Tests whether an event of the window reaches the client. Must be called once for each event.
     *
     * @param event the event
     * @return {@code true} if the event reaches the client, {@code false} otherwise
     */
    @Override
    public boolean acceptWindowInput(@NotNull InputEvent event) {
        return this.windowInputFilter.accept(event);
    }

    /**
     * Ends the update of the frame, after the scenes updated.
     */
    @Override
    public void endUpdate() {
        this.simulation.endUpdate();
        this.cancelOnQuit();
        this.gameDomain.sendEnds();
    }

    /**
     * Returns whether the frame is drawn. The result is valid between {@link #endUpdate()} and {@link #endFrame}.
     * <p>
     * A frame that {@link SimulationControl#isFrameDrawn()} excludes is not drawn, also if a picture is pending. Of the other frames, the one in
     * which an advance stopped and those that a picture requires are drawn although a scene skipped them.
     *
     * @param skipped {@code true} if a scene skipped the drawing ({@link SceneClient#skipFrame()}), {@code false} otherwise
     * @return {@code true} if the frame is drawn, {@code false} otherwise
     */
    @Override
    public boolean isFrameDrawn(boolean skipped) {
        SimulationAdvance advance = this.simulation.findAdvance();
        boolean advanceStopped = advance != null && advance.findStop() != null;

        return this.simulation.isFrameDrawn() && (!skipped || advanceStopped || this.operations.isDrawRequired());
    }

    /**
     * Ends the frame.
     * <p>
     * Sends the pending ends and answers the operations that are done.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    @Override
    public void endFrame(boolean drawn) {
        this.simulation.endFrame();
        this.gameDomain.sendEnds();
        this.operations.endFrame(drawn);
    }

    /**
     * Disposes resources. Called after the scenes closed.
     * <p>
     * Stops the watch of the ticks, sends the pending ends, answers the operations with an error, closes the script console, sends the queued
     * messages to the connections and closes the port.
     */
    @Override
    public void close() {
        this.tickWatch.close();

        this.simulation.endOpening();
        this.gameDomain.sendEnds();
        this.operations.failAll(CLOSED_MESSAGE);

        this.console.close();
        this.inspector.stop();
    }

    private void cancelOnQuit() {
        if (this.client.isQuitRequested()) {
            this.operations.cancelAdvance();
        }
    }
}
