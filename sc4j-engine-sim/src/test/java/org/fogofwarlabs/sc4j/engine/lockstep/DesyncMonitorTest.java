package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a {@link DesyncMonitor} with a mod's own {@link SyncCheck} tells its listener what was checked: the participant, the tick, the
 * local and the received value, or why the value could not be read.
 */
final class DesyncMonitorTest {
    private static final int CHECKED_TICK = 12;
    private static final int CURRENT_TICK = 20;
    private static final int LOCAL_VALUE = 0x1234;
    private static final int RECEIVED_VALUE = 0x4321;

    /**
     * A mod's sync format: a turn is two bytes holding the sender's checksum of {@value #CHECKED_TICK}.
     */
    private static final class ChecksumCheck implements SyncCheck {
        @Override
        public @Nullable SyncMismatch check(@NotNull PeerTurn turn) {
            byte[] bytes = turn.getTurn();

            if (bytes.length != Short.BYTES) {
                return SyncMismatch.ofUnreadableValue(turn.getPeer(), "the checksum record has " + bytes.length + " bytes");
            }

            int received = (bytes[0] & 0xFF) << Byte.SIZE | bytes[1] & 0xFF;

            return received == LOCAL_VALUE ? null : SyncMismatch.ofDifferentValue(turn.getPeer(), CHECKED_TICK, LOCAL_VALUE, received);
        }
    }

    @Test
    void the_listener_hears_what_was_checked() {
        LockstepPeer peer = new LockstepPeer(1);
        List<SyncMismatch> mismatches = new ArrayList<>();
        List<Integer> currentTicks = new ArrayList<>();
        DesyncMonitor monitor = new DesyncMonitor(new ChecksumCheck(), (mismatch, currentTick, count) -> {
            mismatches.add(mismatch);
            currentTicks.add(currentTick);
        });

        Assertions.assertTrue(monitor.check(new PeerTurn(peer, new byte[] {(byte) (LOCAL_VALUE >>> Byte.SIZE), (byte) LOCAL_VALUE}), CURRENT_TICK));
        Assertions.assertFalse(monitor.check(new PeerTurn(peer, new byte[] {(byte) (RECEIVED_VALUE >>> Byte.SIZE), (byte) RECEIVED_VALUE}),
                                             CURRENT_TICK));
        Assertions.assertFalse(monitor.check(new PeerTurn(peer, new byte[0]), CURRENT_TICK + 1));

        SyncMismatch different = mismatches.get(0);
        SyncMismatch unreadable = mismatches.get(1);

        Assertions.assertEquals(2, monitor.getMismatchCount());
        Assertions.assertEquals(List.of(CURRENT_TICK, CURRENT_TICK + 1), currentTicks);
        Assertions.assertSame(peer, different.getPeer());
        Assertions.assertEquals(CHECKED_TICK, different.getTick());
        Assertions.assertTrue(different.hasLocalValue());
        Assertions.assertEquals(LOCAL_VALUE, different.getLocalValue());
        Assertions.assertEquals(RECEIVED_VALUE, different.getReceivedValue());
        Assertions.assertEquals(SyncMismatch.Kind.UNREADABLE_VALUE, unreadable.getKind());
        Assertions.assertEquals(SyncMismatch.NO_TICK, unreadable.getTick());
        Assertions.assertFalse(unreadable.hasReceivedValue());
        Assertions.assertTrue(unreadable.getDescription().contains("checksum record"));
    }
}
