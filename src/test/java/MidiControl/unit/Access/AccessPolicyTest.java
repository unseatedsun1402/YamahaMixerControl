package MidiControl.unit.Access;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.Access.AccessPolicy;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import MidiControl.SysexUtils.SysexMapping;
import MidiControl.SysexUtils.SysexMappingLoader;
import MidiControl.SysexUtils.SysexParser;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccessPolicyTest {
  @AfterEach
  void restoreConfigPath() {
    AccessPolicy.restoreConfigPath();
  }

  @Test
  void auxRoleAllowsOnlyAuxFaderAndMatchingInputSends() {
    CanonicalRegistry registry = registry("MidiControl/01v96i_sysex_mappings.json");

    ControlInstance auxFader = find(registry, "kAUX", "kFader", 0);
    ControlInstance otherAuxFader = find(registry, "kAUX", "kFader", 1);
    ControlInstance auxOneSend = findSend(registry, "kInputAUX", "kAUX1Level");
    ControlInstance auxTwoSend = findSend(registry, "kInputAUX", "kAUX2Level");
    ControlInstance inputFader =
        registry.getAllInstances().stream()
            .filter(control -> "kInputFader".equals(control.getGroup()))
            .filter(control -> "kFader".equals(control.getSubcontrol()))
            .findFirst()
            .orElseThrow();

    assertTrue(AccessPolicy.canChange("aux.0", auxFader));
    assertTrue(AccessPolicy.canChange("aux.0", auxOneSend));
    assertFalse(AccessPolicy.canChange("aux.0", otherAuxFader));
    assertFalse(AccessPolicy.canChange("aux.0", auxTwoSend));
    assertFalse(AccessPolicy.canChange("aux.0", inputFader));
  }

  @Test
  void availableRolesDiscoversActiveAuxAndMixFamilies() throws IOException {
    assertEquals("aux.0", AccessPolicy.availableRoles(registry("MidiControl/01v96i_sysex_mappings.json")).get(0).id());
    assertEquals("mix.0", AccessPolicy.availableRoles(registry("MidiControl/m7cl_sysex_mappings.json")).get(0).id());
  }

  @Test
  void mixRoleAllowsM7clMixFaderAndMatchingInputSends() {
    CanonicalRegistry registry = registry("MidiControl/m7cl_sysex_mappings.json");

    ControlInstance mixFader = find(registry, "kMix", "kFader", 0);
    ControlInstance mixOneSend = findSend(registry, "kInputToMix", "kMix1Level");
    ControlInstance mixTwoSend = findSend(registry, "kInputToMix", "kMix2Level");

    assertTrue(AccessPolicy.canChange("mix.0", mixFader));
    assertTrue(AccessPolicy.canChange("mix.0", mixOneSend));
    assertFalse(AccessPolicy.canChange("mix.0", mixTwoSend));
    assertTrue(AccessPolicy.canChange(AccessPolicy.POWER_ROLE, mixTwoSend));
  }

  @Test
  void missingPinIsOpenAndConfiguredPinMustMatch(@TempDir Path directory) throws IOException {
    Path config = directory.resolve("access-pins.json");
    AccessPolicy.setConfigPathForTests(config);

    assertTrue(AccessPolicy.verifyPin("mix.0", null));

    AccessPolicy.savePins(Map.of("mix.0", "4321"), Set.of("mix.0"));

    assertTrue(AccessPolicy.verifyPin("mix.0", "4321"));
    assertFalse(AccessPolicy.verifyPin("mix.0", "1234"));

    AccessPolicy.savePins(Map.of("mix.0", ""), Set.of("mix.0"));

    assertTrue(AccessPolicy.verifyPin("mix.0", "anything"));
  }

  private static CanonicalRegistry registry(String resource) {
    List<SysexMapping> mappings = SysexMappingLoader.loadMappingsFromResource(resource);
    return new CanonicalRegistry(mappings, new SysexParser(mappings));
  }

  private static ControlInstance find(
      CanonicalRegistry registry, String groupPart, String subcontrol, int index) {
    return registry.getAllInstances().stream()
        .filter(control -> control.getGroup().contains(groupPart))
        .filter(control -> subcontrol.equals(control.getSubcontrol()))
        .filter(control -> control.getInstanceIndex() == index)
        .findFirst()
        .orElseThrow();
  }

  private static ControlInstance findSend(
      CanonicalRegistry registry, String group, String subcontrol) {
    return registry.getAllInstances().stream()
        .filter(control -> group.equals(control.getGroup()))
        .filter(control -> subcontrol.equals(control.getSubcontrol()))
        .findFirst()
        .orElseThrow();
  }
}
