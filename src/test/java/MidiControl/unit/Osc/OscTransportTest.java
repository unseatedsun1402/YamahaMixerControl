package MidiControl.unit.Osc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.Controls.ControlInstance;
import MidiControl.Controls.ControlFactory;
import MidiControl.Controls.ControlGroup;
import MidiControl.Controls.SubControl;
import MidiControl.DeskDiscovery.DeskProfile;
import MidiControl.DeskDiscovery.DeskProfileLoader;
import MidiControl.Osc.OscTransport;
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
    ControlGroup group =
        ControlFactory.fromDeskProfile(profile).get("kInputFader");
    SubControl fader = group.getSubcontrol("kFader");
    ControlInstance instance = fader.getInstances().get(0);

    assertEquals(0.0f, OscTransport.normalizeControlValue(instance, 0));
    assertEquals(
        768.0f / 1023.0f,
        OscTransport.normalizeControlValue(instance, 768),
        0.0001f);
    assertEquals(1.0f, OscTransport.normalizeControlValue(instance, 1023));
    assertTrue(
        Math.abs(OscTransport.denormalizeControlValue(instance, 0.75f) - 768) <= 1);
  }
}
