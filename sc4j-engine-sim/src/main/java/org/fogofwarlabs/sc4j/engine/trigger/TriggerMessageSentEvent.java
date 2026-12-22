package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a trigger displayed a message to a player. A message is an event, not state; a listener does not change the game.
 */
public final class TriggerMessageSentEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<TriggerMessageSentEvent> TYPE = EventType.post("trigger.message-sent", TriggerMessageSentEvent.class,
                                                                                          TriggerMessageSentEvent::new);

    private @Nullable Player player;
    private @Nullable String text;

    /**
     * Creates a {@link TriggerMessageSentEvent} instance that is not filled.
     */
    private TriggerMessageSentEvent() {
        this.player = null;
        this.text   = null;
    }

    /**
     * @return the player the message is for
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
     * @return the text
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull String getText() {
        String filled = this.text;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param player the player the message is for
     * @param text   the text
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Player player, @NotNull String text) {
        this.checkFilling();

        this.player = player;
        this.text   = text;
    }
}
