package MidiControl.functional.ContextModel;

import static org.junit.jupiter.api.Assertions.*;

import MidiControl.ContextModel.BusContextDiscoverer;
import MidiControl.ContextModel.ChannelContextDiscoverer;
import MidiControl.ContextModel.Context;
import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.ViewBuilders.ChannelDetailViewBuilder;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.SysexUtils.SysexMapping;
import MidiControl.SysexUtils.SysexMappingLoader;
import MidiControl.UserInterface.UiContextIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

public class ChannelDetailViewBuilderTest {
  private CanonicalRegistry registry(String desk, String file) {
    List<SysexMapping> mappings =
        SysexMappingLoader.loadMappingsFromResource("MidiControl/" + file + "_sysex_mappings.json");
    CanonicalRegistry registry = new CanonicalRegistry(mappings, null);
    registry.setDeskType(desk);
    return registry;
  }

  private List<ViewControl> input(CanonicalRegistry registry, int index) {
    List<Context> contexts = new ArrayList<>();
    new ChannelContextDiscoverer().discover(contexts, registry);
    Context context =
        contexts.stream()
            .filter(c -> c.getId().equals("channel." + index))
            .findFirst()
            .orElseThrow();
    return new ChannelDetailViewBuilder().build(context, registry, null);
  }

  private List<ViewControl> bus(CanonicalRegistry registry, String id) {
    List<Context> contexts = new ArrayList<>();
    new BusContextDiscoverer().discover(contexts, registry);
    Context context = contexts.stream().filter(c -> c.getId().equals(id)).findFirst().orElseThrow();
    return new ChannelDetailViewBuilder().build(context, registry, null);
  }

  private Set<String> ids(List<ViewControl> controls, String role) {
    return controls.stream()
        .filter(c -> role.equals(c.controlRole))
        .map(c -> c.canonicalId)
        .collect(Collectors.toSet());
  }

  private ViewControl control(List<ViewControl> controls, String role) {
    return controls.stream()
        .filter(candidate -> role.equals(candidate.controlRole))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void discovers01v96iDetailControlsForLastChannel() {
    CanonicalRegistry registry = registry("YAMAHA_01V96I", "01v96i");
    List<ViewControl> controls = input(registry, 39);
    assertEquals(Set.of("kInputAttenuator.kAtt.39"), ids(controls, "INPUT_ATTENUATION"));
    assertEquals(Set.of("kInputPhase.kPhase.39"), ids(controls, "INPUT_PHASE"));
    assertEquals(Set.of("kInputEQ.kEQHPFOn.39"), ids(controls, "INPUT_HPFON"));
    assertEquals(Set.of("kInputEQ.kEQLPFOn.39"), ids(controls, "INPUT_LPF"));
    assertEquals(
        "Phase",
        controls.stream()
            .filter(c -> "INPUT_PHASE".equals(c.controlRole))
            .findFirst()
            .orElseThrow()
            .label);
    assertEquals(Set.of("kSetupSoloChOn.kSoloChOn.39"), ids(controls, "INPUT_SOLO"));
    assertEquals(Set.of("kChannelInput.kChannelIn.39"), ids(controls, "INPUT_PATCH"));
    assertEquals(
        Set.of("kDirectOut.kDirectOutIndex.31"), ids(input(registry, 31), "INPUT_DIRECT_OUT"));
    ViewControl patch =
        controls.stream()
            .filter(c -> "INPUT_PATCH".equals(c.controlRole))
            .findFirst()
            .orElseThrow();
    assertEquals(ControlType.SELECT, patch.type);
    assertTrue(patch.options.stream().anyMatch(o -> o.source == 1 && !o.name.isBlank()));
    for (int n = 1; n <= 8; n++) {
      assertTrue(ids(controls, "INPUT_SEND_LEVEL").contains("kInputAUX.kAUX" + n + "Level.39"));
      assertTrue(ids(controls, "INPUT_SEND_ON").contains("kInputAUX.kAUX" + n + "On.39"));
      assertTrue(ids(controls, "INPUT_SEND_PRE").contains("kInputAUX.kAUX" + n + "Pre.39"));
      assertTrue(
          ids(controls, "INPUT_BUS_ROUTE").contains("kInputRouting.kRoutingBus" + n + ".39"));
      assertTrue(
          ids(controls, "MUTE_GROUP_ASSIGN").contains("kInputGroup.kInGroupMute" + n + ".39"));
    }
    assertEquals(8, ids(controls, "INPUT_SEND_LEVEL").size());
    assertEquals(8, ids(controls, "INPUT_BUS_ROUTE").size());
    assertEquals(8, ids(controls, "MUTE_GROUP_ASSIGN").size());
    List<ViewControl> dynamics = input(registry, 0);
    assertEquals(Set.of("kInputGate.kGateType.0"), ids(dynamics, "DYNAMICS1_TYPE"));
    assertEquals(Set.of("kInputGate.kGateAttack.0"), ids(dynamics, "DYNAMICS1_ATTACK"));
    assertEquals(ControlType.KNOB, control(dynamics, "DYNAMICS1_ATTACK").type);
    assertEquals(Set.of("kInputGate.kGateRange.0"), ids(dynamics, "DYNAMICS1_RANGE"));
    assertEquals(Set.of("kInputGate.kGateDecay.0"), ids(dynamics, "DYNAMICS1_RELEASE"));
    assertEquals(
        List.of("Self", "Channel", "AUX"),
        control(dynamics, "DYNAMICS1_KEY_IN").options.stream().map(option -> option.name).toList());
    assertEquals("Channel 1", control(dynamics, "DYNAMICS1_KEY_CHANNEL").options.get(0).name);
    assertEquals(Set.of("kInputComp.kCompType.0"), ids(dynamics, "DYNAMICS2_TYPE"));
    assertEquals(Set.of("kInputComp.kCompAttack.0"), ids(dynamics, "DYNAMICS2_ATTACK"));
    assertEquals(Set.of("kInputComp.kCompRelease.0"), ids(dynamics, "DYNAMICS2_RELEASE"));
    assertEquals("input.dynamics1", control(dynamics, "DYNAMICS1_ON").uiGroup);
    assertEquals("input.dynamics2", control(dynamics, "DYNAMICS2_ON").uiGroup);
    assertEquals(
        List.of("Comp", "Expander", "Compander H", "Compander S"),
        control(dynamics, "DYNAMICS2_TYPE").options.stream().map(option -> option.name).toList());
    assertEquals(
        Set.of(
            "kAUXOutGroup.kBusGroupMute1.7",
            "kAUXOutGroup.kBusGroupMute2.7",
            "kAUXOutGroup.kBusGroupMute3.7",
            "kAUXOutGroup.kBusGroupMute4.7"),
        ids(bus(registry, "aux.7"), "MUTE_GROUP_ASSIGN"));
  }

  @Test
  void attachesHeadAmpControlsToThePatchedAdSource() {
    CanonicalRegistry registry = registry("YAMAHA_M7CL", "m7cl");
    registry.resolve("kPatchInInput.kPatchIn.55").updateValue(17);

    List<ViewControl> controls = input(registry, 55);

    assertEquals(Set.of("kInputHA.kHAGain.16"), ids(controls, "INPUT_HA_GAIN"));
    assertEquals(Set.of("kInputHA.kHAPhantom.16"), ids(controls, "INPUT_HA_PHANTOM"));
  }

  @Test
  void omitsHeadAmpControlsForSlotSources() {
    CanonicalRegistry registry = registry("YAMAHA_M7CL", "m7cl");
    registry.resolve("kPatchInInput.kPatchIn.55").updateValue(57);

    List<ViewControl> controls = input(registry, 55);

    assertFalse(controls.stream().anyMatch(control -> "INPUT_HA_GAIN".equals(control.controlRole)));
    assertFalse(controls.stream().anyMatch(control -> "INPUT_HA_PHANTOM".equals(control.controlRole)));
  }

  @Test
  void omitsHeadAmpControlsForDesksWithoutHeadAmpMappings() {
    CanonicalRegistry registry = registry("YAMAHA_01V96I", "01v96i");

    List<ViewControl> controls = input(registry, 0);

    assertFalse(controls.stream().anyMatch(control -> "INPUT_HA_GAIN".equals(control.controlRole)));
    assertFalse(controls.stream().anyMatch(control -> "INPUT_HA_PHANTOM".equals(control.controlRole)));
  }

  @Test
  void discoversM7clDetailControlsAndMixConfiguration() {
    CanonicalRegistry registry = registry("YAMAHA_M7CL", "m7cl");
    registry.resolve("kPatchInInput.kPatchIn.55").updateValue(56);
    List<ViewControl> controls = input(registry, 55);
    assertEquals(Set.of("kInputAttenuator.kAtt.55"), ids(controls, "INPUT_ATTENUATION"));
    ViewControl attenuation =
        controls.stream()
            .filter(c -> "INPUT_ATTENUATION".equals(c.controlRole))
            .findFirst()
            .orElseThrow();
    assertEquals("dB", attenuation.unit);
    assertEquals(-96.0, attenuation.unitMin);
    assertEquals(24.0, attenuation.unitMax);

    ViewControl haGain =
        controls.stream()
            .filter(c -> "INPUT_HA_GAIN".equals(c.controlRole))
            .findFirst()
            .orElseThrow();
    assertEquals("dB", haGain.unit);
    assertEquals(-10.0, haGain.unitMin);
    assertEquals(62.0, haGain.unitMax);
    assertEquals(0, haGain.min);
    assertEquals(72, haGain.max);
    assertEquals(Set.of("kInputPhase.kPhase.55"), ids(controls, "INPUT_PHASE"));
    assertEquals(Set.of("kInputHA.kHAPhantom.55"), ids(controls, "INPUT_HA_PHANTOM"));
    assertEquals(Set.of("kInputEQ.kEQ4Type.55"), ids(controls, "INPUT_EQ4_TYPE"));
    assertEquals(Set.of("kInputEQ.kEQ1HPFOn.55"), ids(controls, "INPUT_EQ1_HPF_ON"));
    assertEquals(Set.of("kInputEQ.kEQ4LPFOn.55"), ids(controls, "INPUT_EQ4_LPF_ON"));
    assertEquals(Set.of("kInputHPF.kEQHPFOn.55"), ids(controls, "INPUT_HPFON"));
    assertEquals(Set.of("kInputHPF.kEQHPFFreq.55"), ids(controls, "INPUT_HPFFREQ"));

    assertEquals(Set.of("kSetupCueInput.kCueOn.55"), ids(controls, "INPUT_SOLO"));
    assertEquals(Set.of("kPatchInInput.kPatchIn.55"), ids(controls, "INPUT_PATCH"));
    assertEquals(Set.of("kInputDirectOut.kDirectOutOn.55"), ids(controls, "INPUT_DIRECT_OUT_ON"));
    assertEquals(
        Set.of("kInputDirectOut.kDirectOutLocation.55"),
        ids(controls, "INPUT_DIRECT_OUT_LOCATION"));
    assertEquals(
        Set.of("kInputDirectOut.kDirectOutLevel.55"), ids(controls, "INPUT_DIRECT_OUT_LEVEL"));
    for (int n = 1; n <= 16; n++) {
      assertTrue(ids(controls, "INPUT_SEND_LEVEL").contains("kInputToMix.kMix" + n + "Level.55"));
      assertTrue(ids(controls, "INPUT_SEND_ON").contains("kInputToMix.kMix" + n + "On.55"));
      assertTrue(ids(controls, "INPUT_SEND_PRE").contains("kInputToMix.kMix" + n + "Pos.55"));
      assertTrue(ids(controls, "INPUT_SEND_TYPE").contains("kMixBusType.kBusType." + (n - 1)));
    }
    assertEquals(8, ids(controls, "MUTE_GROUP_ASSIGN").size());
    assertEquals(Set.of("kInputDynamics1.kDynaRange.55"), ids(controls, "DYNAMICS1_RANGE"));
    assertEquals(Set.of("kInputDynamics1.kDynaDecay.55"), ids(controls, "DYNAMICS1_RELEASE"));
    assertEquals(Set.of("kInputDynamics2.kDynaAttack.55"), ids(controls, "DYNAMICS2_ATTACK"));
    assertEquals(Set.of("kInputDynamics2.kDynaRelease.55"), ids(controls, "DYNAMICS2_RELEASE"));
    assertEquals(
        List.of("Gate", "Ducking", "Comp", "Expander", "Compander H", "Compander S", "De-Essor"),
        control(controls, "DYNAMICS1_TYPE").options.stream().map(option -> option.name).toList());
    assertEquals(
        List.of("Comp", "Expander", "Compander H", "Compander S", "De-Essor"),
        control(controls, "DYNAMICS2_TYPE").options.stream().map(option -> option.name).toList());
    assertFalse(controls.stream().anyMatch(c -> "MUTE".equals(c.logicId)));
    assertEquals(
        Set.of("kMixDynamics.kDynaAttack.15"), ids(bus(registry, "mix.15"), "DYNAMICS2_ATTACK"));
    assertTrue(
        ids(bus(registry, "mix.15"), "MUTE_GROUP_ASSIGN").contains("kMixGroup.kMuteAssign8.15"));
    assertTrue(
        ids(bus(registry, "stereo.0"), "MUTE_GROUP_ASSIGN")
            .contains("kStereoGroup.kMuteAssign8.0"));
  }

  @Test
  void mixTypeUpdatesReachAllSubscribedChannelsAndTheMix() {
    CanonicalRegistry registry = registry("YAMAHA_M7CL", "m7cl");
    List<Context> contexts = new ArrayList<>();
    new ChannelContextDiscoverer().discover(contexts, registry);
    new BusContextDiscoverer().discover(contexts, registry);
    UiContextIndex index = new UiContextIndex();
    index.addAll(contexts);
    Set<String> listeners = index.getContextIdsForCanonical("kMixBusType.kBusType.0");
    assertTrue(listeners.containsAll(Set.of("channel.0", "channel.55", "mix.0")));
    index.remove("channel.55");
    assertFalse(index.getContextIdsForCanonical("kMixBusType.kBusType.0").contains("channel.55"));
  }
}
