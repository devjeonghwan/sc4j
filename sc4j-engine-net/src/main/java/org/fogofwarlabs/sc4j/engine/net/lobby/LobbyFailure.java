package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds why a {@link LobbyGuest} ended for a joiner before the start, as values the client formats: the kind, the host's refusal with the
 * identity the host runs, or the name of a member that could not be reached.
 */
public final class LobbyFailure {
    private final @NotNull LobbyFailureKind kind;
    private final @Nullable JoinRefusal refusal;
    private final @Nullable SessionIdentity hostIdentity;
    private final @Nullable String memberName;

    /**
     * Creates a {@link LobbyFailure} instance.
     *
     * @param kind         why the lobby ended
     * @param refusal      the host's refusal of a refused join, or {@code null}
     * @param hostIdentity the session identity the refusing host runs, or {@code null} if it did not tell it
     * @param memberName   the name of the member that could not be reached, or {@code null}
     */
    public LobbyFailure(@NotNull LobbyFailureKind kind, @Nullable JoinRefusal refusal, @Nullable SessionIdentity hostIdentity,
                        @Nullable String memberName) {
        this.kind         = kind;
        this.refusal      = refusal;
        this.hostIdentity = hostIdentity;
        this.memberName   = memberName;
    }

    /**
     * @return why the lobby ended
     */
    public @NotNull LobbyFailureKind getKind() {
        return this.kind;
    }

    /**
     * @return the host's refusal of a refused join, or {@code null}
     */
    public @Nullable JoinRefusal getRefusal() {
        return this.refusal;
    }

    /**
     * @return the session identity the refusing host runs, or {@code null} if it did not tell it
     */
    public @Nullable SessionIdentity getHostIdentity() {
        return this.hostIdentity;
    }

    /**
     * @return the name of the member that could not be reached, or {@code null}
     */
    public @Nullable String getMemberName() {
        return this.memberName;
    }


    /**
     * @return the failure's values, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "LobbyFailure[" + this.kind + (this.refusal == null ? "" : ", " + this.refusal) +
               (this.hostIdentity == null ? "" : ", host " + this.hostIdentity.describe()) +
               (this.memberName == null ? "" : ", " + this.memberName) + "]";
    }
}
