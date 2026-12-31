package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.profile.SessionProfile;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the game session a scene shows and measures it in the client's profile ({@link SceneClient#getProfile()}) through a
 * {@link SessionProfile} under the update section.
 * <p>
 * A session the scene owns ({@link #open}) is closed when another session replaces it and when the holder closes; a session another owner
 * closes ({@link #openShared}), such as the session of a network game's room, is only held. Each opened session goes on in the same session of
 * the profile until {@link #leave()} or {@link #close()} ends it with the report of the whole session. The holder is used from the thread of
 * the client.
 * <p>
 * If the client has a control ({@link SceneClient#findControl()}), the holder shows each opened session on its stage
 * ({@link ClientControl#getStage()}) and leaves the stage when the game is left.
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
     * Leaves the game of the held session: ends the profile's session with the report of the whole session and stops measuring the held session,
     * which stays held. If the control of the client shows the session, the game is left there ({@link GameStage#leave}).
     */
    public void leave() {
        this.profile.end();
        this.leaveStage();
    }

    /**
     * Ends the game of the held session for the control of the client ({@link GameStage#end}). Does nothing if the client has no control or the
     * control shows the session of another holder.
     *
     * @param end the end
     */
    public void end(@NotNull SimulationEnd end) {
        GameStage stage = this.findStage();

        if (stage != null) {
            stage.end(end);
        }
    }

    /**
     * Leaves the game of the held session ({@link #leave()}), then closes the session the scene owns ({@link GameSession#close()}).
     */
    @Override
    public void close() {
        GameSession current = this.owned;

        this.owned = null;

        this.leave();

        if (current != null) {
            current.close();
        }
    }

    /**
     * Holds a session, the scene's own or not, closes the session the scene owned before unless it is the new one, measures the session and shows
     * it on the stage of the control. A held session of another game is left on the stage before it is closed.
     */
    private void replace(@NotNull GameSession opened, @Nullable GameSession ownedSession, @NotNull SimulationPacer pacer) {
        GameSession held = this.session;
        GameSession previous = this.owned;

        if (held != null && !held.isSameGame(opened)) {
            this.leaveStage();
        }

        this.session = opened;
        this.owned   = ownedSession;

        if (previous != null && previous != opened) {
            previous.close();
        }

        this.profile.start(opened, pacer);

        ClientControl control = this.client.findControl();

        if (control != null) {
            control.getStage().show(opened, pacer);
        }
    }

    private void leaveStage() {
        GameStage stage = this.findStage();

        if (stage != null) {
            stage.leave();
        }
    }

    /**
     * Finds the stage of the control if it shows the held session. Returns {@code null} if the client has no control or the control shows no session
     * or the session of another holder.
     */
    private @Nullable GameStage findStage() {
        ClientControl control = this.client.findControl();

        if (control == null || this.session == null) {
            return null;
        }

        GameStage stage = control.getStage();

        return stage.findSession() == this.session ? stage : null;
    }
}
