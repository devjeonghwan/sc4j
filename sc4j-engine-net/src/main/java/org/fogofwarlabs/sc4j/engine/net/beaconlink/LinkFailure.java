package org.fogofwarlabs.sc4j.engine.net.beaconlink;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Lists why Beacon.Link, a room publication or a room search failed. The client shows it by its translation key ({@link #getTranslationKey()}).
 */
public enum LinkFailure {
    /**
     * The run names no seed and no node was learned earlier.
     */
    NO_NODES_CONFIGURED,
    /**
     * No node registered the session: every node either did not answer or could not be resolved.
     */
    NO_NODE_ANSWERED,
    /**
     * Every node that answered refused the session: it was full or answered with another key than the pinned one.
     */
    ALL_NODES_REFUSED,
    /**
     * Every node that answered refused the session, and one of them because it holds the most live connections of the account it allows.
     */
    TOO_MANY_CONNECTIONS,
    /**
     * Another connection of the account signed out everywhere else after this session started; the session ended and registers nowhere.
     */
    SIGNED_OUT,
    /**
     * Every registered node refused the room's advertisement.
     */
    ROOM_REFUSED;


    /**
     * The prefix of the translation keys.
     */
    private static final @NotNull String KEY_PREFIX = "net.link_failure.";


    private final @NotNull String translationKey;

    LinkFailure() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the failure's text in a client's translations, {@code net.link_failure.} and the lowercase name
     */
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }
}
