package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link SetRallyPointCommandType}: a reference to the producing unit and the rally point. A
 * command carries the reference, because it is read without a game; {@link SetRallyPointCommandType#create} makes it from the unit and
 * {@link SetRallyPointCommandType#execute} resolves it against the game.
 */
public final class SetRallyPointCommand {
    private final @NotNull EntityRef<Unit> producer;
    private final int x;
    private final int y;

    /**
     * Creates a {@link SetRallyPointCommand} instance.
     *
     * @param producer the reference to the producing unit in the game's unit pool
     * @param x        the x coordinate of the rally point in world units
     * @param y        the y coordinate of the rally point in world units
     */
    public SetRallyPointCommand(@NotNull EntityRef<Unit> producer, int x, int y) {
        this.producer = producer;
        this.x        = x;
        this.y        = y;
    }

    /**
     * @return the reference to the producing unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getProducer() {
        return this.producer;
    }

    /**
     * @return the x coordinate of the rally point in world units
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the y coordinate of the rally point in world units
     */
    public int getY() {
        return this.y;
    }
}
