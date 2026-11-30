package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.controller.ControllerCommandSource;

/**
 * Says who applies a {@link GameSession}'s commands: the engine tick runner at each tick's command point, or the mod's own loop at
 * its own command point. Either way the session's {@link ControllerCommandSource} is the one path of the commands into the game, applied once
 * per point.
 */
public enum CommandPoint {
    /**
     * The engine tick runner applies the session's command source at each tick's command point: the factory sets it as the game's command
     * source, and the client advances the game with {@link GameSession#runTick()}.
     */
    TICK_RUNNER,
    /**
     * The mod's own loop applies the session's command source ({@link GameSession#getCommandSource()}) at its own command point, for
     * example before its own turn step:the game's tick runner gets no command source, so the commands are not asked a second time, and
     * the mod's loop runs the ticks ({@link GameSession#runTick()} is refused). A loop that applies the source more than once in one
     * tick starts the tick of a set recorder more than once, so such a mod records through its own format.
     */
    MOD_LOOP
}
