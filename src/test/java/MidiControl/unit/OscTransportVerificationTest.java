package MidiControl.unit;

import static org.junit.jupiter.api.Assertions.*;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.DeskDiscovery.DeskProfile;
import MidiControl.DeskDiscovery.DeskProfileLoader;
import MidiControl.Osc.OscTransport;
import org.junit.jupiter.api.Test;

class OscTransportVerificationTest {

  @Test
  void testConnectionStatusFlow() throws Exception {
    DeskProfile profile =
        DeskProfileLoader.loadFromResource("MidiControl/profiles/behringer_x32_osc.json");

    CanonicalRegistry registry = new CanonicalRegistry(profile);

    OscTransport transport = new OscTransport(profile, registry);

    assertEquals(OscTransport.ConnectionStatus.DISCONNECTED, transport.getConnectionStatus());
    assertNull(transport.getLastXinfoResponse());
    assertEquals(0, transport.getLastXinfoTimestamp());

    // Note: We can't actually test opening without a real X32,
    // but we can verify the state machine is correctly implemented

    transport.close();
  }

  @Test
  void testProfileLoading() {
    // Verify the X32 profile can be loaded
    DeskProfile profile =
        DeskProfileLoader.loadFromResource("MidiControl/profiles/behringer_x32_osc.json");

    assertNotNull(profile);
    assertEquals("behringer.x32.osc", profile.profileId);
    assertEquals("Behringer X32", profile.displayName);
    assertEquals("Behringer", profile.device.manufacturer);
    assertEquals("X32", profile.device.model);
    assertEquals("OSC", profile.protocol.name);
    assertEquals("UDP", profile.protocol.transport);
    assertEquals(10023, profile.protocol.port);
    assertEquals("/info", profile.protocol.serverInfoAddress);
    assertEquals("/xinfo", profile.protocol.serverExtendedInfoAddress);
    assertEquals("/xremote", profile.protocol.remoteUpdates.address);

    assertNotNull(profile.bindings);
    assertFalse(profile.bindings.isEmpty());

    assertNotNull(profile.canonicalControls);
    assertFalse(profile.canonicalControls.isEmpty());
  }
}
