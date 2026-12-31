package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.profile.SessionProfile;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the game session a scene shows and measures it in the client's profile ({@link SceneClient#getProfile()}) through a
 * {@link SessionProfile} under the update section.
 * <p>
 * A session the scene owns ({@link #open}) is closed when another session replaces it and when the holder closes; a session another owner
 * closes ({@link #openShared}), such as the session of a network game's room, is only held. Each opened session goes on in the same session of
 * the profile until {@link #endProfile()} or {@link #close()} ends it with the report of the whole session. The holder is used from the thread of
 * the client.
 * <p>
 * If a program controls the client ({@link SceneClient#findControl()}), the holder shows each opened session to the control and tells it when
 * the game is left.
 */
public final class SceneSession implements AutoCloseable {
    private final @NotNull SceneClient client;
    private final @NotNull SessionProfile profile;

    private @Nullable GameSession session;
    private @Nullable GameSession owned;

    /**
     * Creates a {@link SceneSession} instance that holds no session yet.
     *
     * @param client the client whose profile measures the sessions
     */
    public SceneSession(@NotNull SceneClient client) {
        this.client  = client;
        this.profile = new SessionProfile(client.getProfile(), client.getUpdateSection());

        this.session = null;
        this.owned   = null;
    }

    /**
     * @return the held session, or {@code null} before the first session opens
     */
    public @Nullable GameSession findSession() {
        return this.session;
    }

    /**
     * @return the profile that measures the held session
     */
    public @NotNull SessionProfile getProfile() {
        return this.profile;
    }

    /**
     * Holds a session the scene owns and measures it: the session it owned before, if another one, is closed.
     *
     * @param opened the session
     * @param pacer  the pacer of the session's ticks
     */
    public void open(@NotNull GameSession opened, @NotNull SimulationPacer pacer) {
        this.replace(opened, opened, pacer);
    }

    /**
     * Holds a session another owner closes, such as the session of a network game's room, and measures it: the session the scene owned before
     * is closed.
     *
     * @param opened the session
     * @param pacer  the pacer of the session's ticks
     */
    public void openShared(@NotNull GameSession opened, @NotNull SimulationPacer pacer) {
        this.replace(opened, null, pacer);
    }

    /**
     * Ends the profile's session with the report of the whole session, then stops measuring the held session; the session stays held. A control
     * that shows the session is told that the game is left.
     */
    public void endProfile() {
        this.profile.end();
        this.leave();
    }

    /**
     * Ends the profile's session as {@link #endProfile()} does, then closes the session the scene owns ({@link GameSession#close()}).
     */
    @Override
    public void close() {
        GameSession current = this.owned;

        this.owned = null;

        this.endProfile();

        if (current != null) {
            current.close();
        }
    }

    /**
     * Holds a session, the scene's own or not, closes the session the scene owned before unless it is the new one, and measures the session.
     */
    private void replace(@NotNull GameSession opened, @Nullable GameSession ownedSession, @NotNull SimulationPacer pacer) {
        ClientControl control = this.client.findControl();
        GameSession held = this.session;
        GameSession previous = this.owned;

        // A session over the same driver goes on with the same game.
        if (held != null && held.getDriver() != opened.getDriver()) {
            this.leave();
        }

        this.session = opened;
        this.owned   = ownedSession;

        if (previous != null && previous != opened) {
            previous.close();
        }

        this.profile.start(opened, pacer);

        if (control != null) {
            control.getSimulation().show(opened, pacer);
        }
    }

    /**
     * Tells the control that the game of the held session is left, unless it shows the session of another holder.
     */
    private void leave() {
        ClientControl control = this.client.findControl();

        if (control != null && this.session != null && control.getSimulation().findSession() == this.session) {
            control.getSimulation().leave();
        }
    }
}
