package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Moves a screen's camera by the player's input: the arrow keys held and the pointer at a screen edge, through a {@link CameraScroll} at a
 * {@link ContinuousScrollRate}. It keeps which arrow keys are held from their press and release events ({@link #handleKey}) and scrolls at every
 * update ({@link #update}); an edge scroll pauses while a drag (for example a selection box) runs. The camera's slash commands are
 * {@link CameraCommands} ({@link #createCommands}).
 */
public final class CameraDriver {
    private final @NotNull Camera camera;
    private final @NotNull ContinuousScrollRate scrollRate;
    private final @NotNull CameraScroll scroll;

    private boolean leftKeyHeld;
    private boolean rightKeyHeld;
    private boolean upKeyHeld;
    private boolean downKeyHeld;

    /**
     * Creates a {@link CameraDriver} instance with the default edge width and rate, no key held.
     *
     * @param camera the camera it moves
     */
    public CameraDriver(@NotNull Camera camera) {
        this.camera     = camera;
        this.scrollRate = new ContinuousScrollRate();
        this.scroll     = new CameraScroll(CameraScroll.DEFAULT_EDGE_WIDTH, this.scrollRate);

        this.leftKeyHeld  = false;
        this.rightKeyHeld = false;
        this.upKeyHeld    = false;
        this.downKeyHeld  = false;
    }

    /**
     * @return the camera it moves
     */
    public @NotNull Camera getCamera() {
        return this.camera;
    }

    /**
     * @return the rate of the scroll by the arrow keys and the screen edges, for example for the game's scroll speed option
     */
    public @NotNull ContinuousScrollRate getScrollRate() {
        return this.scrollRate;
    }

    /**
     * @return the scroll by the arrow keys and the screen edges
     */
    public @NotNull CameraScroll getScroll() {
        return this.scroll;
    }


    /**
     * Keeps whether each arrow key is held, from its press and release events (a repeat holds it too).
     *
     * @param event the event
     * @return {@code true} if the event is one of an arrow key, {@code false} otherwise
     */
    public boolean handleKey(@NotNull InputEvent event) {
        InputEvent.Type type = event.getType();

        if (type != InputEvent.Type.KEY_PRESSED && type != InputEvent.Type.KEY_REPEATED && type != InputEvent.Type.KEY_RELEASED) {
            return false;
        }

        boolean held = type != InputEvent.Type.KEY_RELEASED;

        switch (event.getKey()) {
            case LEFT -> this.leftKeyHeld = held;
            case RIGHT -> this.rightKeyHeld = held;
            case UP -> this.upKeyHeld = held;
            case DOWN -> this.downKeyHeld = held;
            default -> {
                return false;
            }
        }

        return true;
    }

    /**
     * Scrolls the camera for the time since the last frame while arrow keys are held or the pointer rests at a screen edge.
     *
     * @param milliseconds the time since the last frame
     * @param pointerX     the logical column of the pointer, negative without pointer
     * @param pointerY     the logical row of the pointer
     * @param dragging     whether a drag runs, which pauses the edge scroll
     */
    public void update(long milliseconds, float pointerX, float pointerY, boolean dragging) {
        int horizontalKeys = (this.rightKeyHeld ? 1 : 0) - (this.leftKeyHeld ? 1 : 0);
        int verticalKeys = (this.downKeyHeld ? 1 : 0) - (this.upKeyHeld ? 1 : 0);

        if (dragging) {
            this.scroll.clearEdge();
        }

        this.scroll.update(this.camera,
                           horizontalKeys, verticalKeys,
                           pointerX, pointerY,
                           pointerX >= 0 && !dragging,
                           this.camera.getScreenWidth(), this.camera.getScreenHeight(),
                           milliseconds);
    }

    /**
     * Creates the camera's slash commands: the camera and camera scroll commands of {@link CameraCommands}.
     *
     * @return the created {@link CameraCommands} instance
     */
    public @NotNull CameraCommands createCommands() {
        return new CameraCommands(this.camera, this.scroll, this.scrollRate);
    }
}
