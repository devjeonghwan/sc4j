package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces a unit with a new owner ({@link UnitLifecycle#transfer}): a player of the game, or none ({@link Unit#getOwner()} is {@code null}) for
 * an owner the game has no player for.
 */
public final class UnitOwnerChangedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitOwnerChangedEvent> TYPE = EventType.post("lifecycle.owner-changed", UnitOwnerChangedEvent.class,
                                                                                        UnitOwnerChangedEvent::new);

    private @Nullable Unit unit;
    private @Nullable Player previousOwner;

    /**
     * Creates a {@link UnitOwnerChangedEvent} instance that is not filled.
     */
    private UnitOwnerChangedEvent() {
        this.unit          = null;
        this.previousOwner = null;
    }

    /**
     * @return the unit with its new owner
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
     * @return the owner the unit had before, or {@code null} if no player owned it
     */
    public @Nullable Player getPreviousOwner() {
        return this.previousOwner;
    }


    /**
     * Fills the event.
     *
     * @param unit          the unit with its new owner
     * @param previousOwner the owner the unit had before, or {@code null} if no player owned it
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @Nullable Player previousOwner) {
        this.checkFilling();

        this.unit          = unit;
        this.previousOwner = previousOwner;
    }
}
