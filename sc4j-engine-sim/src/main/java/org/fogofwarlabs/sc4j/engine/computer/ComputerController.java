package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Controls one computer player: the controller of a slot that a computer plays. Its {@link ComputerPlayerSystem} creates one controller per
 * computer slot and runs it in the system's tick phase ({@link #update}).
 * <p>
 * A computer player acts in that phase, directly on the game: it takes the actions of its player through the game's player actions
 * ({@link Game#getPlayerActions()}), validated by the same rules as a player's commands, and reads the game's systems; it is no tick input and
 * submits no commands. Every machine of a lockstep game runs
 * the same computer players on the same game state, so their actions need no command: the tick inputs, the network turns and the replays
 * carry the commands of people only, and a replay replays a computer player by running it again.
 * <p>
 * Determinism contract: what {@link #update} does depends only on the game state and the game's random generator; a controller allocates
 * nothing per tick.
 */
public interface ComputerController {
    /**
     * @return the player this controller plays
     */
    @NotNull Player getPlayer();


    /**
     * Runs the decisions of this computer player at the point of the tick where its system's schedule reaches it: the player issues its
     * orders ({@link OrderSystem}) and uses the other systems of the game.
     *
     * @param game the game
     */
    void update(@NotNull Game game);
}
