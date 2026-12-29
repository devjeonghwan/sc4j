package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;

/**
 * Tests that the services of a run are absent unless the run offers them, and that the script inspector starts when the mod asks for it.
 */
final class ModServicesTest {
    @Test
    void a_run_without_services_should_offer_none() {
        Assertions.assertNull(ModServices.NONE.findBeaconLink());
        Assertions.assertNull(ModServices.NONE.findReleaseStatus());
        Assertions.assertNull(ModServices.NONE.findScriptInspector());
    }

    @Test
    void find_script_inspector_should_start_it_once() {
        try (WorkService work = WorkService.create(WorkSettings.createDefault())) {
            ScriptInspector inspector = new ScriptInspector("test", work.getRoot());
            ModServices services = new ModServices.Builder().setScriptInspector(inspector, 0).build();

            Assertions.assertFalse(inspector.isRunning(), "nothing listens before the mod asks");
            Assertions.assertSame(inspector, services.findScriptInspector());
            Assertions.assertTrue(inspector.isRunning());

            int port = inspector.getPort();

            Assertions.assertSame(inspector, services.findScriptInspector());
            Assertions.assertEquals(port, inspector.getPort());
        }
    }

    @Test
    void find_script_inspector_should_offer_none_at_a_taken_port() throws IOException {
        try (WorkService work = WorkService.create(WorkSettings.createDefault());
             ServerSocket taken = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            ScriptInspector inspector = new ScriptInspector("test", work.getRoot());
            ModServices services = new ModServices.Builder().setScriptInspector(inspector, taken.getLocalPort()).build();

            Assertions.assertNull(services.findScriptInspector());
            Assertions.assertFalse(inspector.isRunning());
        }
    }
}
