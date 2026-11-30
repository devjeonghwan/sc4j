package org.fogofwarlabs.sc4j.engine.net.beaconlink;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Lists why a {@link ParticipantChannel} closed without its owner closing it. The client shows it by its translation key
 * ({@link #getTranslationKey()}).
 */
public enum ChannelFailure {
    /**
     * No node of the session holds a registration of the participant.
     */
    PEER_NOT_FOUND,
    /**
     * The participant did not answer the channel request in time.
     */
    NO_ANSWER,
    /**
     * The two participants found no path between them.
     */
    PAIR_CANNOT_CONNECT,
    /**
     * Nothing came from the participant on the channel's path for too long.
     */
    CONNECTION_LOST,
    /**
     * The participant closed the channel.
     */
    CLOSED_BY_PEER,
    /**
     * The room's host does not hold the room (any more).
     */
    ROOM_NOT_FOUND,
    /**
     * The room's host refused the join ({@link ParticipantChannel#getJoinRefusal()}).
     */
    JOIN_REFUSED;


    /**
     * The prefix of the translation keys.
     */
    private static final @NotNull String KEY_PREFIX = "net.channel_failure.";


    private final @NotNull String translationKey;

    ChannelFailure() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the failure's text in a client's translations, {@code net.channel_failure.} and the lowercase name
     */
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }
}
