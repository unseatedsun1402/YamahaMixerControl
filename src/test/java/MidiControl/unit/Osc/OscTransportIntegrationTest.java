package MidiControl.unit.Osc;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import MidiControl.DeskDiscovery.DeskProfile;
import MidiControl.DeskDiscovery.DeskProfileLoader;
import MidiControl.Osc.OscTransport;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class OscTransportIntegrationTest {
  private static final String PROFILE = "MidiControl/profiles/behringer_x32_osc.json";

  @Test
  void fakeX32SupportsHandshakeReadsWritesAndRemoteUpdates() throws Exception {
    DeskProfile profile = DeskProfileLoader.loadFromResource(PROFILE);
    CanonicalRegistry registry = new CanonicalRegistry(profile);
    ControlInstance fader = registry.resolveCanonicalId("kInputFader.kFader.0");

    try (FakeX32OscServer fakeX32 = new FakeX32OscServer();
        OscTransport transport = new OscTransport(profile, registry)) {
      fakeX32.setValue("/ch/01/mix/fader", 0.5f);
      transport.open("127.0.0.1", fakeX32.port());

      assertTrue(transport.waitForVerification(1000));
      assertEquals(OscTransport.ConnectionStatus.VERIFIED, transport.getConnectionStatus());
      assertTrue(transport.getLastXinfoResponse().contains("X32"));
      assertEquals("/xinfo", fakeX32.awaitRequest().address);
      assertEquals("/xremote", fakeX32.awaitRequest().address);

      transport.requestControl(fader);
      OscTransport.DecodedPacket readRequest = fakeX32.awaitRequest();
      assertEquals("/ch/01/mix/fader", readRequest.address);
      assertTrue(readRequest.arguments.isEmpty());
      await()
          .atMost(Duration.ofSeconds(1))
          .untilAsserted(() -> assertEquals(512, fader.getValue()));

      transport.sendControl(fader, 256);
      OscTransport.DecodedPacket writeRequest = fakeX32.awaitRequest();
      assertEquals("/ch/01/mix/fader", writeRequest.address);
      assertEquals(1, writeRequest.arguments.size());
      assertTrue(
          Math.abs(
                  (Float) writeRequest.arguments.get(0)
                      - OscTransport.normalizeControlValue(fader, 256))
              < 0.0001f);
      await()
          .atMost(Duration.ofSeconds(1))
          .untilAsserted(() -> assertEquals(256, fader.getValue()));
    }
  }

  private static final class FakeX32OscServer implements AutoCloseable {
    private final DatagramSocket socket;
    private final BlockingQueue<OscTransport.DecodedPacket> requests = new LinkedBlockingQueue<>();
    private final Map<String, Object> values = new ConcurrentHashMap<>();
    private final Thread receiverThread;
    private volatile boolean running = true;

    FakeX32OscServer() throws IOException {
      socket = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
      receiverThread = new Thread(this::receiveLoop, "Fake-X32-OSC");
      receiverThread.setDaemon(true);
      receiverThread.start();
    }

    int port() {
      return socket.getLocalPort();
    }

    void setValue(String address, Object value) {
      values.put(address, value);
    }

    OscTransport.DecodedPacket awaitRequest() throws InterruptedException {
      OscTransport.DecodedPacket request = requests.poll(1, TimeUnit.SECONDS);
      if (request == null) {
        throw new AssertionError("Timed out waiting for an OSC request");
      }
      return request;
    }

    @Override
    public void close() throws InterruptedException {
      running = false;
      socket.close();
      receiverThread.join(1000);
    }

    private void receiveLoop() {
      byte[] buffer = new byte[2048];
      while (running) {
        DatagramPacket requestPacket = new DatagramPacket(buffer, buffer.length);
        try {
          socket.receive(requestPacket);
          OscTransport.DecodedPacket request =
              OscTransport.decodePacketBytes(requestPacket.getData(), requestPacket.getLength());
          requests.offer(request);
          respond(requestPacket, request);
        } catch (IOException exception) {
          if (running) {
            throw new IllegalStateException("Fake X32 failed to receive OSC", exception);
          }
        }
      }
    }

    private void respond(DatagramPacket requestPacket, OscTransport.DecodedPacket request)
        throws IOException {
      if ("/xremote".equals(request.address)) {
        return;
      }

      List<Object> responseArguments;
      if ("/xinfo".equals(request.address)) {
        responseArguments = List.of("V4.02", "osc-server", "X32", "4.02");
      } else if (request.arguments.isEmpty()) {
        Object value = values.get(request.address);
        if (value == null) {
          value = request.address.endsWith("/on") ? 0 : 0.0f;
        }
        responseArguments = List.of(value);
      } else {
        Object value = request.arguments.get(0);
        values.put(request.address, value);
        responseArguments = List.of(value);
      }

      byte[] responseBytes = OscTransport.encodePacket(request.address, responseArguments);
      DatagramPacket responsePacket =
          new DatagramPacket(
              responseBytes,
              responseBytes.length,
              requestPacket.getAddress(),
              requestPacket.getPort());
      socket.send(responsePacket);
    }
  }
}
