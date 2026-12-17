package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the engine default client of a mod's games: the shared services in the look of a {@link LookFactory} ({@link StandardLook} by
 * default), the {@link StandardMenuScene} as the client's retained scene, and the menu as the first scene, or the {@link StandardReplayScene} of
 * a replay launch. A launch that joins a game is refused.
 */
public final class StandardClientFactory implements ClientFactory {
    /**
     * Creates the look of the default scenes on a client.
     */
    @FunctionalInterface
    public interface LookFactory {
        /**
         * Creates the look of the default scenes.
         *
         * @param client the client the scenes run on
         * @return the created {@link ClientLook} instance, closed with the shared services of the scenes
         * @throws ModException if the look cannot be created
         */
        @NotNull ClientLook createLook(@NotNull SceneClient client) throws ModException;
    }

    private final @NotNull LookFactory lookFactory;

    /**
     * Creates a {@link StandardClientFactory} instance of the {@link StandardLook} with the default names, hotkeys and team colours.
     */
    public StandardClientFactory() {
        this(client -> new StandardLook(client.getCanvas(), client.getRun().getContext().getLocale()));
    }

    /**
     * Creates a {@link StandardClientFactory} instance of a mod's look.
     *
     * @param lookFactory creates the look of the default scenes
     */
    public StandardClientFactory(@NotNull LookFactory lookFactory) {
        this.lookFactory = lookFactory;
    }

    /**
     * Creates the first scene.
     *
     * @param client the client the scene runs on
     * @return the created {@link ClientScene} instance, not opened yet
     * @throws ModException if the mod refuses the launch request or the look cannot be created
     */
    @Override
    public @NotNull ClientScene createFirstScene(@NotNull SceneClient client) throws ModException {
        if (client.getLaunchRequest().getJoin() != null) {
            throw ModException.create("The engine default client cannot join {0}.", client.getLaunchRequest().getJoin());
        }

        StandardClient standard = new StandardClient(client, client.getRun().requireGames(), this.lookFactory.createLook(client));
        StandardMenuScene menu = new StandardMenuScene(standard);
        ReplayRequest replay = client.getLaunchRequest().getReplay();

        standard.setMenu(menu);

        return replay != null ? new StandardReplayScene(standard, replay.getFile()) : menu;
    }
}
