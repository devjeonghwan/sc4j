package org.fogofwarlabs.sc4j.engine.client.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Switches the scenes of a client: it holds the current scene and the scene requested next. Popups, dialogs and overlays over the scene are
 * layers of the client's {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack}, not scenes.
 * <p>
 * A switch opens the next scene first: if it fails to open, the current scene stays and the listener hears of the failure;
 * otherwise the left scene is closed (unless it is the retained scene, which its owner keeps for later) and the next one
 * becomes current, and the running drag of the client's {@link PointerCapture} is cancelled. A requested scene ({@link #replace}) is switched to
 * when the client applies it ({@link #applyPendingScene}), after its transition when it has one.
 * <p>
 * Each frame the client calls {@link #applyPendingScene}, {@link #update} and {@link #draw}, in that order.
 *
 * @param <C> the type of the context the scenes open with
 * @param <S> the type of the surface the scenes draw on
 * @param <T> the type of the scenes
 */
public final class SceneSwitcher<C, S, T extends Scene<C, S>> {
    /**
     * Hears the switches of a {@link SceneSwitcher}.
     *
     * @param <T> the type of the scenes
     */
    public interface Listener<T> {
        /**
         * Called after a scene became current: the stack opened it and closed the left scene.
         *
         * @param previous the left scene, or {@code null} for the first scene
         * @param next     the new current scene
         */
        void onSwitched(@Nullable T previous, @NotNull T next);

        /**
         * Called when a scene the stack switches to fails to open; the current scene stays.
         *
         * @param scene     the scene that failed
         * @param exception what its open threw
         */
        void onOpenFailed(@NotNull T scene, @NotNull Exception exception);
    }

    private final @NotNull C context;
    private final @NotNull Listener<T> listener;
    private final @NotNull PointerCapture pointerCapture;

    private @Nullable T scene;
    private @Nullable T retainedScene;

    private @Nullable T pendingScene;
    private @Nullable SceneTransition<S> pendingTransition;
    private boolean transitionStarted;

    /**
     * Creates a {@link SceneSwitcher} instance without scenes.
     *
     * @param context        the context the scenes open with
     * @param listener       hears the switches
     * @param pointerCapture the client's pointer capture, whose drag a switch cancels
     */
    public SceneSwitcher(@NotNull C context, @NotNull Listener<T> listener, @NotNull PointerCapture pointerCapture) {
        this.context        = context;
        this.listener       = listener;
        this.pointerCapture = pointerCapture;

        this.scene         = null;
        this.retainedScene = null;

        this.pendingScene      = null;
        this.pendingTransition = null;
        this.transitionStarted = false;
    }

    /**
     * @return the current scene, or {@code null} before the first
     */
    public @Nullable T getScene() {
        return this.scene;
    }

    /**
     * Returns the current scene of a started stack.
     *
     * @return the current scene
     * @throws IllegalStateException if no scene was started
     */
    public @NotNull T requireScene() {
        T current = this.scene;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The scene switcher has no scene.");
        }

        return current;
    }

    /**
     * @return the scene requested next, or {@code null} if none is pending
     */
    public @Nullable T getPendingScene() {
        return this.pendingScene;
    }

    /**
     * Sets the scene the stack keeps open when it is left (for example a title screen that comes back); its owner closes it,
     * or {@link #close} does.
     *
     * @param scene the retained scene, or {@code null} for none
     */
    public void setRetainedScene(@Nullable T scene) {
        this.retainedScene = scene;
    }


    /**
     * Opens the first scene and makes it current.
     *
     * @param first the first scene
     * @throws IOException           if the scene cannot be opened
     * @throws IllegalStateException if a scene was started already
     */
    public void start(@NotNull T first) throws IOException {
        if (this.scene != null) {
            throw Exceptions.newIllegalStateException("The scene switcher was started already.");
        }

        first.open(this.context);

        this.scene = first;
        this.listener.onSwitched(null, first);
    }

    /**
     * Switches to a scene at once: opens it, cancels the running pointer drag when the scene is another one, closes the left scene unless it
     * is retained or the same, and makes it current. A scene that fails to open leaves the current scene, and the listener hears of the failure.
     *
     * @param next the next scene
     * @return {@code true} if the scene became current, {@code false} if it failed to open
     */
    public boolean switchTo(@NotNull T next) {
        try {
            next.open(this.context);
        } catch (IOException | RuntimeException exception) {
            this.listener.onOpenFailed(next, exception);

            return false;
        }

        T previous = this.scene;

        if (previous != next) {
            this.pointerCapture.cancel();
        }

        if (previous != null && previous != this.retainedScene && previous != next) {
            previous.close();
        }

        this.scene = next;
        this.listener.onSwitched(previous, next);

        return true;
    }

    /**
     * Requests a switch to a scene the next time the client applies the pending scene. It replaces an earlier request.
     *
     * @param next the next scene, not opened yet
     */
    public void replace(@NotNull T next) {
        this.pendingScene      = next;
        this.pendingTransition = null;
        this.transitionStarted = false;
    }

    /**
     * Requests a switch to a scene through a transition: the transition starts the next time the client applies the pending
     * scene, and the switch happens when it completes. It replaces an earlier request.
     *
     * @param next       the next scene, not opened yet
     * @param transition the transition
     */
    public void replace(@NotNull T next, @NotNull SceneTransition<S> transition) {
        this.pendingScene      = next;
        this.pendingTransition = transition;
        this.transitionStarted = false;
    }

    /**
     * Drops the requested switch and its transition.
     */
    public void clearPendingScene() {
        this.pendingScene      = null;
        this.pendingTransition = null;
        this.transitionStarted = false;
    }

    /**
     * Applies the requested switch: advances its transition, and once the transition completes (or without one) switches to
     * the requested scene ({@link #switchTo}).
     *
     * @param time the client time in milliseconds
     */
    public void applyPendingScene(long time) {
        T next = this.pendingScene;

        if (next == null) {
            return;
        }

        SceneTransition<S> transition = this.pendingTransition;

        if (transition != null) {
            if (!this.transitionStarted) {
                this.transitionStarted = true;
                transition.start(time);
            }

            if (!transition.update(time)) {
                return;
            }
        }

        this.clearPendingScene();
        this.switchTo(next);
    }

    /**
     * Updates the current scene.
     *
     * @param time the client time in milliseconds
     */
    public void update(long time) {
        T current = this.scene;

        if (current != null) {
            current.update(time);
        }
    }

    /**
     * Hands an input event to the current scene.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise or without a scene
     */
    public boolean handleInput(@NotNull InputEvent event) {
        T current = this.scene;

        return current != null && current.handleInput(event);
    }

    /**
     * Draws the current scene, then the running transition.
     *
     * @param surface the surface
     * @throws IOException if a scene or the transition cannot read a resource it draws
     */
    public void draw(@NotNull S surface) throws IOException {
        T current = this.scene;

        if (current != null) {
            current.draw(surface);
        }

        SceneTransition<S> transition = this.pendingTransition;

        if (transition != null && this.transitionStarted) {
            transition.draw(surface);
        }
    }

    /**
     * Closes every scene: cancels the running pointer drag, closes the current scene, then the retained scene when it is not the current one. A
     * requested scene was never opened and is dropped.
     */
    public void close() {
        this.pointerCapture.cancel();

        T current = this.scene;
        T retained = this.retainedScene;

        this.clearPendingScene();

        if (current != null) {
            current.close();
        }

        if (retained != null && retained != current) {
            retained.close();
        }

        this.scene         = null;
        this.retainedScene = null;
    }
}
