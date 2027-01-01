package MidiControl.unit.Osc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlFactory;
import MidiControl.Controls.ControlGroup;
import MidiControl.Controls.ControlInstance;
import MidiControl.Controls.SubControl;
import MidiControl.DeskDiscovery.DeskProfile;
import MidiControl.DeskDiscovery.DeskProfileLoader;
import MidiControl.Osc.OscTransport;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.List;
import org.junit.jupiter.api.Test;

class OscTransportTest {
  private static final String PROFILE = "MidiControl/profiles/behringer_x32_osc.json";

  @Test
  void encodesAndDecodesIntegerAndFloatOscPackets() {
    byte[] integerPacket = OscTransport.encodePacket("/ch/01/mix/on", List.of(1));
    OscTransport.DecodedPacket integerDecoded =
        OscTransport.decodePacketBytes(integerPacket, integerPacket.length);

    assertEquals("/ch/01/mix/on", integerDecoded.address);
    assertEquals(List.of(1), integerDecoded.arguments);

    byte[] floatPacket = OscTransport.encodePacket("/ch/01/mix/fader", List.of(0.5f));
    OscTransport.DecodedPacket floatDecoded =
        OscTransport.decodePacketBytes(floatPacket, floatPacket.length);

    assertEquals("/ch/01/mix/fader", floatDecoded.address);
    assertTrue(Math.abs((Float) floatDecoded.arguments.get(0) - 0.5f) < 0.0001f);
  }

  @Test
  void normalizesAndDenormalizesCanonicalValues() {
    DeskProfile profile = DeskProfileLoader.loadFromResource(PROFILE);
    ControlGroup group = ControlFactory.fromDeskProfile(profile).get("kInputFader");
    SubControl fader = group.getSubcontrol("kFader");
    ControlInstance instance = fader.getInstances().get(0);

    assertEquals(0.0f, OscTransport.normalizeControlValue(instance, 0));
    assertEquals(768.0f / 1023.0f, OscTransport.normalizeControlValue(instance, 768), 0.0001f);
    assertEquals(1.0f, OscTransport.normalizeControlValue(instance, 1023));
    assertTrue(Math.abs(OscTransport.denormalizeControlValue(instance, 0.75f) - 768) <= 1);
  }

  @Test
  void sendsControlsToTheOscAddressDeclaredForTheirCanonicalId() throws IOException {
    DeskProfile profile = DeskProfileLoader.loadFromResource(PROFILE);
    CanonicalRegistry registry = new CanonicalRegistry(profile);

    try (DatagramSocket fakeX32 = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
        OscTransport transport = new OscTransport(profile, registry)) {
      fakeX32.setSoTimeout(1000);
      transport.open("127.0.0.1", fakeX32.getLocalPort());

      assertOutgoingAddress(
          fakeX32,
          transport,
          registry.resolveCanonicalId("kInputOn.kChannelOn.0"),
          1,
          "/ch/01/mix/on",
          "i");
      assertOutgoingAddress(
          fakeX32,
          transport,
          registry.resolveCanonicalId("kInputFader.kFader.0"),
          512,
          "/ch/01/mix/fader",
          "f");
      assertOutgoingAddress(
          fakeX32,
          transport,
          registry.resolveCanonicalId("kInputToMix.kMix3Level.4"),
          80,
          "/ch/05/mix/03/level",
          "f");
      assertOutgoingAddress(
          fakeX32,
          transport,
          registry.resolveCanonicalId("kInputToMix.kMix3On.4"),
          1,
          "/ch/05/mix/03/on",
          "i");
      assertOutgoingAddress(
          fakeX32,
          transport,
          registry.resolveCanonicalId("kInputEQ.kEQ2F.7"),
          100,
          "/ch/08/eq/2/f",
          "f");
    }
  }

  @Test
  void requestsAControlValueWithoutSendingAWriteArgument() throws IOException {
    DeskProfile profile = DeskProfileLoader.loadFromResource(PROFILE);
    CanonicalRegistry registry = new CanonicalRegistry(profile);
    ControlInstance fader = registry.resolveCanonicalId("kInputFader.kFader.0");

    try (DatagramSocket fakeX32 = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
        OscTransport transport = new OscTransport(profile, registry)) {
      fakeX32.setSoTimeout(1000);
      transport.open("127.0.0.1", fakeX32.getLocalPort());
      transport.requestControl(fader);

      while (true) {
        byte[] buffer = new byte[512];
        DatagramPacket datagram = new DatagramPacket(buffer, buffer.length);
        fakeX32.receive(datagram);
        OscTransport.DecodedPacket packet =
            OscTransport.decodePacketBytes(datagram.getData(), datagram.getLength());
        if ("/xinfo".equals(packet.address) || "/xremote".equals(packet.address)) {
          continue;
        }

        assertEquals("/ch/01/mix/fader", packet.address);
        assertTrue(packet.arguments.isEmpty());
        return;
      }
    }
  }

  private void assertOutgoingAddress(
      DatagramSocket fakeX32,
      OscTransport transport,
      ControlInstance control,
      int value,
      String expectedAddress,
      String expectedTypeTag)
      throws IOException {
    transport.sendControl(control, value);

    while (true) {
      byte[] buffer = new byte[512];
      DatagramPacket datagram = new DatagramPacket(buffer, buffer.length);
      fakeX32.receive(datagram);
      OscTransport.DecodedPacket packet =
          OscTransport.decodePacketBytes(datagram.getData(), datagram.getLength());
      if ("/xinfo".equals(packet.address) || "/xremote".equals(packet.address)) {
        continue;
      }

      assertEquals(expectedAddress, packet.address);
      assertEquals(1, packet.arguments.size());
      if ("i".equals(expectedTypeTag)) {
        assertEquals(value == 0 ? 0 : 1, packet.arguments.get(0));
      } else {
        assertTrue(
            Math.abs(
                    (Float) packet.arguments.get(0)
                        - OscTransport.normalizeControlValue(control, value))
                < 0.0001f);
      }
      return;
    }
  }
}
