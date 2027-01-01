package MidiControl.unit.DeskDiscovery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import MidiControl.Controls.CanonicalControlDefinition;
import MidiControl.DeskDiscovery.DeskProfile;
import MidiControl.DeskDiscovery.DeskProfileLoader;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

class DeskProfileLoaderTest {
  private static final String X32_PROFILE = "MidiControl/profiles/behringer_x32_osc.json";

  @Test
  void loadsCanonicalControlsAndBuildsUniqueRegistryIds() {
    DeskProfile profile = DeskProfileLoader.loadFromResource(X32_PROFILE);

    assertEquals("behringer.x32.osc", profile.profileId);
    assertEquals(17, profile.canonicalControls.size());
    assertEquals(
        1504, profile.canonicalControls.stream().mapToInt(this::expandedControlCount).sum());
  }

  @Test
  void rejectsDuplicateCanonicalDefinitions() {
    DeskProfile profile = DeskProfileLoader.loadFromResource(X32_PROFILE);
    CanonicalControlDefinition duplicate = profile.canonicalControls.get(0);
    profile.canonicalControls.add(duplicate);

    assertThrows(
        IllegalArgumentException.class,
        () -> DeskProfileLoader.loadFromString(new Gson().toJson(profile)));
  }

  @Test
  void rejectsAmbiguousOscSelectors() {
    DeskProfile profile = DeskProfileLoader.loadFromResource(X32_PROFILE);
    profile.bindings.add(profile.bindings.get(0).deepCopy());

    assertThrows(
        IllegalArgumentException.class,
        () -> DeskProfileLoader.loadFromString(new Gson().toJson(profile)));
  }

  private int expandedControlCount(CanonicalControlDefinition definition) {
    return definition.expandSubcontrols().size() * definition.instanceCount;
  }
}
