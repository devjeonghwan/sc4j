package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a producer completed a research: a tech the player now has, or the next level of an upgrade.
 */
public final class ResearchCompletedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ResearchCompletedEvent> TYPE = EventType.post("research.completed", ResearchCompletedEvent.class,
                                                                                         ResearchCompletedEvent::new);

    private @Nullable Unit producer;
    private @Nullable Player player;
    private @Nullable ContentType research;

    private int level;

    /**
     * Creates a {@link ResearchCompletedEvent} instance that is not filled.
     */
    private ResearchCompletedEvent() {
        this.producer = null;
        this.player   = null;
        this.research = null;

        this.level = 0;
    }

    /**
     * @return the producing unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getProducer() {
        Unit filled = this.producer;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the player who gained the research
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Player getPlayer() {
        Player filled = this.player;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the completed tech or upgrade
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull ContentType getResearch() {
        ContentType filled = this.research;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the level the player now has, {@code 1} for a tech
     */
    public int getLevel() {
        return this.level;
    }


    /**
     * Fills the event.
     *
     * @param producer the producing unit
     * @param player   the player who gained the research
     * @param research the completed tech or upgrade
     * @param level    the level the player now has, {@code 1} for a tech
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit producer, @NotNull Player player, @NotNull ContentType research, int level) {
        this.checkFilling();

        this.producer = producer;
        this.player   = player;
        this.research = research;

        this.level = level;
    }
}
