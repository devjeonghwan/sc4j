package org.fogofwarlabs.sc4j.engine.net.lobby;

/**
 * Names why a {@link LobbyGuest} ended for a joiner before the start ({@link LobbyFailure}).
 */
public enum LobbyFailureKind {
    /**
     * The host refused the join ({@link LobbyFailure#getRefusal()}).
     */
    REFUSED,
    /**
     * The host could not be reached, or it never answered.
     */
    HOST_UNREACHABLE,
    /**
     * Another member of the room could not be reached ({@link LobbyFailure#getMemberName()}); the later member of a pair that cannot connect
     * leaves.
     */
    MEMBER_UNREACHABLE,
    /**
     * The connection to the host ended after the join: the host closed the room or stopped answering.
     */
    CONNECTION_LOST,
    /**
     * The host removed this member from the room.
     */
    KICKED
}
