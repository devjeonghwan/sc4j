package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;

/**
 * Tests the room list over a LAN room directory: it shows no room until a search completes, then the joinable rooms before the rooms of
 * another mod version, and it follows the rooms withdrawn later with its next search.
 */
final class RoomListTest {
    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "duel";
    private static final int CAPACITY = 4;
    private static final long ROUND_MILLIS = 10L;
    private static final int ROUND_LIMIT = 10_000;

    private static @NotNull SessionIdentity createIdentity(@NotNull String version) {
        byte[] digest = new byte[DIGEST_LENGTH];

        return SessionIdentity.of(ENGINE_VERSION, MOD_ID, SemanticVersion.parse(version), digest, digest);
    }

    @Test
    void update_should_list_the_joinable_rooms_first_and_follow_a_withdrawn_room() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        SessionIdentity identity = createIdentity("1.0.0");

        try (LanNetwork hostNetwork = new LanNetwork(memory.open());
             LanNetwork otherNetwork = new LanNetwork(memory.open());
             LanNetwork clientNetwork = new LanNetwork(memory.open());
             LanRoomDirectory host = new LanRoomDirectory(hostNetwork, clock, identity, List.of());
             LanRoomDirectory other = new LanRoomDirectory(otherNetwork, clock, createIdentity("1.1.0"), List.of());
             LanRoomDirectory client = new LanRoomDirectory(clientNetwork, clock, identity, List.of(otherNetwork.getLocalAddress(),
                                                                                                    hostNetwork.getLocalAddress()))) {
            List<LanRoomDirectory> directories = List.of(host, other, client);

            other.publish(new RoomDescription("Newer duel", "Ashen Ford", 1, CAPACITY), "");

            PublishedRoom published = host.publish(new RoomDescription("Duel at noon", "Ashen Ford", 1, CAPACITY), "");
            RoomList<InetSocketAddress> list = new RoomList<>(client);

            Assertions.assertTrue(list.getRooms().isEmpty(), "no room before a search completes");

            pollUntilUpdated(list, directories, clock);

            Assertions.assertFalse(list.isFailed());
            Assertions.assertEquals(2, list.getRooms().size());
            Assertions.assertEquals("Duel at noon", list.getRooms().get(0).getDescription().getRoomName(), "the joinable room first");
            Assertions.assertFalse(list.getRooms().get(1).isJoinable(), "the room of another mod version after it");

            published.withdraw();
            pollUntilUpdated(list, directories, clock);
            list.refresh();
            pollUntilUpdated(list, directories, clock);

            Assertions.assertEquals(1, list.getRooms().size(), "the withdrawn room is gone");
            Assertions.assertEquals("Newer duel", list.getRooms().getFirst().getDescription().getRoomName());
        }
    }

    private static void pollUntilUpdated(@NotNull RoomList<InetSocketAddress> list, @NotNull List<@NotNull LanRoomDirectory> directories,
                                         @NotNull ManualNetworkClock clock) throws IOException {
        for (int round = 0; round < ROUND_LIMIT; round++) {
            for (LanRoomDirectory directory : directories) {
                directory.poll();
            }

            clock.advance(ROUND_MILLIS);

            if (list.update()) {
                return;
            }
        }

        Assertions.fail("the search did not complete");
    }
}
