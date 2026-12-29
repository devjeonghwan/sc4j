package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Sets the speed of the system pointer while a window of the host has the focus. The speed the system had is given back when the focus leaves,
 * when the host closes and when the JVM shuts down.
 */
@ApiStatus.Internal
public final class GlfwPointerSpeed implements SystemPointerSpeed {
    private static final @NotNull String SHUTDOWN_THREAD_NAME = "sc4j-pointer-speed";
    /**
     * The speed that stands for no speed, also of a system whose speed cannot be read.
     */
    private static final int NONE = -1;

    private final @NotNull SystemPointerSpeed system;

    private boolean focused;
    private int wantedSpeed;
    private int originalSpeed;
    private boolean hookInstalled;

    /**
     * Creates a {@link GlfwPointerSpeed} instance; no window has the focus yet.
     *
     * @param system the speed of the operating system
     */
    public GlfwPointerSpeed(@NotNull SystemPointerSpeed system) {
        this.system = system;

        this.focused       = false;
        this.wantedSpeed   = NONE;
        this.originalSpeed = NONE;
        this.hookInstalled = false;
    }

    /**
     * Reads the current system pointer speed.
     *
     * @return the speed from {@link #MINIMUM_SPEED} to {@link #MAXIMUM_SPEED}, or {@code -1} if it cannot be read
     * @throws IllegalStateException if the platform call fails
     */
    @Override
    public synchronized int readSpeed() {
        return this.system.readSpeed();
    }

    /**
     * Sets the system pointer speed for the session (not saved).
     * <p>
     * The speed holds while a window of the host has the focus; without the focus it is set once a window gets it.
     *
     * @param speed the speed from {@link #MINIMUM_SPEED} to {@link #MAXIMUM_SPEED}
     * @throws IllegalStateException if the platform refuses the speed or the call fails
     */
    @Override
    public synchronized void writeSpeed(int speed) {
        if (speed < MINIMUM_SPEED || speed > MAXIMUM_SPEED) {
            throw Exceptions.newIllegalStateException("The pointer speed {0} is not from {1} to {2}.", speed, MINIMUM_SPEED, MAXIMUM_SPEED);
        }

        this.wantedSpeed = speed;

        if (this.focused) {
            this.apply();
        }
    }


    /**
     * Follows the focus of the host's windows.
     *
     * @param focused {@code true} if a window of the host got the focus, {@code false} if it lost it
     */
    public synchronized void onFocusChanged(boolean focused) {
        this.focused = focused;

        if (focused) {
            this.apply();
        } else {
            this.restore();
        }
    }

    private void apply() {
        if (this.wantedSpeed == NONE) {
            return;
        }

        if (this.originalSpeed == NONE) {
            this.originalSpeed = this.system.readSpeed();
        }

        if (!this.hookInstalled) {
            Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().name(SHUTDOWN_THREAD_NAME).unstarted(this::restore));
            this.hookInstalled = true;
        }

        this.system.writeSpeed(this.wantedSpeed);
    }

    /**
     * Gives the system the speed back that it had before the first write since the focus came.
     */
    public synchronized void restore() {
        if (this.originalSpeed != NONE) {
            this.system.writeSpeed(this.originalSpeed);
            this.originalSpeed = NONE;
        }
    }
}
