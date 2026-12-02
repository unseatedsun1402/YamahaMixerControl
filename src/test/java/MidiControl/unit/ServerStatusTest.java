package MidiControl.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import MidiControl.Server.ServerStatus;
import org.junit.jupiter.api.Test;

class ServerStatusTest {

  @Test
  void includesNetworkAndLocalAddressesWhenDiscoveryIsAvailable() {
    ServerStatus status =
        ServerStatus.running("192.168.1.20", 8123, "YamahaMixerControl.local", null);

    assertEquals("Running", status.state());
    assertEquals("http://192.168.1.20:8123/", status.networkAddress());
    assertEquals("http://YamahaMixerControl.local:8123/", status.localAddress());
  }

  @Test
  void omitsThePortAndContextPathForTheDefaultWebPort() {
    ServerStatus status =
        ServerStatus.running("192.168.1.20", 80, "YamahaMixerControl.local", null);

    assertEquals("http://192.168.1.20/", status.networkAddress());
    assertEquals("http://YamahaMixerControl.local/", status.localAddress());
  }

  @Test
  void explainsWhenLocalDiscoveryIsUnavailable() {
    ServerStatus status =
        ServerStatus.running("192.168.1.20", 8123, null, "Multicast DNS is unavailable");

    assertEquals("Running", status.state());
    assertEquals("http://192.168.1.20:8123/", status.networkAddress());
    assertEquals("Unavailable: Multicast DNS is unavailable", status.localAddress());
  }
}
