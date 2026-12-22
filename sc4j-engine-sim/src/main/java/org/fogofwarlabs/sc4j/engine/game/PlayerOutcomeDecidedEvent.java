package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that the game decided about a player ({@link GameOutcome#decide}): the player's outcome changed from {@link PlayerOutcome#PLAYING}.
 */
public final class PlayerOutcomeDecidedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<PlayerOutcomeDecidedEvent> TYPE = EventType.post("game.player-decided", PlayerOutcomeDecidedEvent.class,
                                                                                            PlayerOutcomeDecidedEvent::new);

    private @Nullable Player player;
    private @Nullable PlayerOutcome outcome;

    /**
     * Creates a {@link PlayerOutcomeDecidedEvent} instance that is not filled.
     */
    private PlayerOutcomeDecidedEvent() {
        this.player  = null;
        this.outcome = null;
    }

    /**
     * @return the decided player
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
     * @return the new outcome, {@link PlayerOutcome#VICTORY}, {@link PlayerOutcome#DEFEAT} or {@link PlayerOutcome#DRAW}
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull PlayerOutcome getOutcome() {
        PlayerOutcome filled = this.outcome;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param player  the decided player
     * @param outcome the new outcome
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Player player, @NotNull PlayerOutcome outcome) {
        this.checkFilling();

        this.player  = player;
        this.outcome = outcome;
    }
}
