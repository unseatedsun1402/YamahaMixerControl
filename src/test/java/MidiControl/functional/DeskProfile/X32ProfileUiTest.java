package MidiControl.functional.DeskProfile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.ContextModel.Context;
import MidiControl.ContextModel.ContextFactory;
import MidiControl.ContextModel.ContextFilter;
import MidiControl.ContextModel.ContextType;
import MidiControl.ContextModel.ViewControl;
import MidiControl.ContextModel.ViewBuilders.ChannelDetailViewBuilder;
import MidiControl.ContextModel.ViewBuilders.InputChannelStripViewBuilder;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.DeskDiscovery.DeskProfileLoader;
import java.util.List;
import org.junit.jupiter.api.Test;

class X32ProfileUiTest {
  @Test
  void activeProfileBuildsInputChannelViewsWithoutSysExMappings() {
    CanonicalRegistry registry =
        new CanonicalRegistry(
            DeskProfileLoader.loadFromResource("MidiControl/profiles/behringer_x32_osc.json"));
    Context context = ContextFactory.buildChannelStrip(registry, 0);

    List<ViewControl> compact = new InputChannelStripViewBuilder().build(context, registry, null);
    assertTrue(hasLogicId(compact, "FADER"));
    assertTrue(hasLogicId(compact, "SEND_MIX1"));
    assertTrue(hasLogicId(compact, "SEND_MIX16"));

    Context detailContext =
        new Context(
            "channel.0",
            "Channel 1",
            ContextType.CHANNEL,
            List.of("admin"),
            List.of(
                new ContextFilter("kInputOn", "*", 0),
                new ContextFilter("kInputFader", "*", 0),
                new ContextFilter("kInputPan", "*", 0),
                new ContextFilter("kInputToMix", "*", 0),
                new ContextFilter("kInputEQ", "*", 0)));
    List<ViewControl> detail = new ChannelDetailViewBuilder().build(detailContext, registry, null);

    assertTrue(hasLogicId(detail, "CHANNEL_ON"));
    assertTrue(hasLogicId(detail, "PAN"));
    assertTrue(hasLogicId(detail, "EQ1G"));
    assertTrue(hasLogicId(detail, "SEND_MIX1"));
    assertTrue(hasLogicId(detail, "INPUT_SEND_ON_1"));

    var fader = registry.resolveCanonicalId("kInputFader.kFader.0");
    assertNotNull(fader);
    assertNull(fader.getSysex());
    assertEquals(0, fader.getMin());
    assertEquals(1023, fader.getMax());
  }

  private boolean hasLogicId(List<ViewControl> controls, String logicId) {
    return controls.stream().anyMatch(control -> logicId.equals(control.logicId));
  }
}
