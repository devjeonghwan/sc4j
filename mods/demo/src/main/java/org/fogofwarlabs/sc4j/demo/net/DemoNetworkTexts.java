package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.engine.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.LinkFailure;
import org.fogofwarlabs.sc4j.engine.net.lobby.JoinRefusal;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyFailure;
import org.jetbrains.annotations.NotNull;

/**
 * Formats the network failures the engine reports as values into the demo's texts, which are English.
 */
public final class DemoNetworkTexts {
    /**
     * The text of a refusal for a wrong password.
     */
    public static final @NotNull String WRONG_PASSWORD_TEXT = "Wrong password.";

    private DemoNetworkTexts() {
    }

    /**
     * Describes why a room ended before the start.
     *
     * @param failure the failure
     * @return the text
     */
    public static @NotNull String describe(@NotNull LobbyFailure failure) {
        JoinRefusal refusal = failure.getRefusal();
        SessionIdentity hostIdentity = failure.getHostIdentity();

        return switch (failure.getKind()) {
            case REFUSED -> refusal == JoinRefusal.WRONG_PASSWORD ? WRONG_PASSWORD_TEXT
                                                                 : "The host refused the join: " + (refusal == null ? "unknown reason" : describe(refusal)) +
                                                                   (hostIdentity == null ? "." : ". The host runs " + hostIdentity.describe() + ".");
            case HOST_UNREACHABLE -> "The host did not answer.";
            case MEMBER_UNREACHABLE -> "No connection to " + failure.getMemberName() + ".";
            case CONNECTION_LOST -> "The connection to the host was lost.";
            case KICKED -> "The host removed you from the room.";
        };
    }

    /**
     * Describes why a host refused a joiner.
     *
     * @param refusal the refusal
     * @return the text
     */
    public static @NotNull String describe(@NotNull JoinRefusal refusal) {
        return switch (refusal) {
            case PROTOCOL_VERSION -> "another lobby protocol";
            case ENGINE_VERSION -> "another engine version";
            case MOD_ID -> "another mod";
            case MOD_VERSION -> "another mod version";
            case MOD_CONTENT -> "other mod contents";
            case IDENTITY_DATA -> "other identity data";
            case ROOM_FULL -> "the room is full";
            case GAME_STARTED -> "the game already started";
            case WRONG_PASSWORD -> "wrong password";
        };
    }

    /**
     * Describes why Beacon.Link, a room publication or a room search failed.
     *
     * @param failure the failure
     * @return the text
     */
    public static @NotNull String describe(@NotNull LinkFailure failure) {
        return switch (failure) {
            case NO_NODES_CONFIGURED -> "No Beacon.Link node is listed; add a node in the launcher settings.";
            case NO_NODE_ANSWERED -> "No Beacon.Link node answered.";
            case ALL_NODES_REFUSED -> "Every Beacon.Link node refused the connection.";
            case TOO_MANY_CONNECTIONS -> "Too many devices use this account.";
            case SIGNED_OUT -> "Signed out from another device.";
            case ROOM_REFUSED -> "Every Beacon.Link node refused the room.";
        };
    }
}
