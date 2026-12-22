package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells that a path update found no path for a unit to its destination ({@link PathfindingSystem#updatePath}): the destination cannot be reached
 * from where the unit stands, and the unit holds no path. Positions are world units.
 */
public final class PathFailedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<PathFailedEvent> TYPE = EventType.post("pathfinding.path-failed", PathFailedEvent.class,
                                                                                  PathFailedEvent::new);

    private @Nullable Unit unit;

    private int destinationX;
    private int destinationY;

    /**
     * Creates a {@link PathFailedEvent} instance that is not filled.
     */
    private PathFailedEvent() {
        this.unit = null;

        this.destinationX = 0;
        this.destinationY = 0;
    }

    /**
     * @return the unit without a path
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getUnit() {
        Unit filled = this.unit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the x coordinate of the destination the unit cannot reach
     */
    public int getDestinationX() {
        return this.destinationX;
    }

    /**
     * @return the y coordinate of the destination the unit cannot reach
     */
    public int getDestinationY() {
        return this.destinationY;
    }


    /**
     * Fills the event.
     *
     * @param unit         the unit without a path
     * @param destinationX the x coordinate of the destination
     * @param destinationY the y coordinate of the destination
     * @throws IllegalStateException if the event is not prepared or already published
     */
    public void set(@NotNull Unit unit, int destinationX, int destinationY) {
        this.checkFilling();

        this.unit = unit;

        this.destinationX = destinationX;
        this.destinationY = destinationY;
    }
}
