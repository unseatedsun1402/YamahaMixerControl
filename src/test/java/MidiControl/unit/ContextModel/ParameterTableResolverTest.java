package MidiControl.unit.ContextModel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.ParameterTableResolver;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.ControlInstance;
import MidiControl.SysexUtils.SysexMapping;
import org.junit.jupiter.api.Test;

class ParameterTableResolverTest {

  @Test
  void resolvesAuthoritativeTableAndHidesRedCells() {
    ControlInstance instance = mapping("PRM TABLE #25", 0, 180);
    ViewControl control = control();

    ParameterTableResolver.decorate("YAMAHA_01V96I", instance, control);

    assertEquals("25", control.parameterTable);
    assertEquals("2TR OUT DIGITAL PATCH", control.parameterTableName);
    assertFalse(control.options.stream().anyMatch(option -> option.source == 17));
    assertEquals(
        "STEREO-L",
        control.options.stream()
            .filter(option -> option.source == 29)
            .findFirst()
            .orElseThrow()
            .name);
  }

  @Test
  void appliesPerMappingExclusions() {
    ControlInstance instance =
        mapping("PRM TABLE #15 (Exclude 1-56, 105-120 (AD In, ADST In, RACK Out))", 0, 120);
    ViewControl control = control();

    ParameterTableResolver.decorate("YAMAHA_M7CL", instance, control);

    assertTrue(control.options.stream().anyMatch(option -> option.source == 0));
    assertFalse(control.options.stream().anyMatch(option -> option.source == 1));
    assertFalse(control.options.stream().anyMatch(option -> option.source == 105));
  }

  @Test
  void exposesSensible01v96iPatchTablePaths() {
    assertTableOptions(
        "YAMAHA_01V96I", "PRM TABLE #19", 0, 150, new int[] {1, 16}, new String[] {"AD1", "AD16"});
    assertTableOptions(
        "YAMAHA_01V96I",
        "PRM TABLE #23",
        0,
        186,
        new int[] {29, 30},
        new String[] {"STEREO-L", "STEREO-R"});
    assertTableOptions(
        "YAMAHA_01V96I",
        "PRM TABLE #24",
        0,
        186,
        new int[] {97, 98, 99, 100},
        new String[] {"OMNI1", "OMNI2", "OMNI3", "OMNI4"});
    assertTableOptions(
        "YAMAHA_01V96I",
        "PRM TABLE #25",
        0,
        178,
        new int[] {29, 30},
        new String[] {"STEREO-L", "STEREO-R"});
  }

  @Test
  void exposesSensibleM7clPatchTablePaths() {
    assertTableOptions(
        "YAMAHA_M7CL", "PRM TABLE #15", 0, 120, new int[] {1, 16}, new String[] {"AD1", "AD16"});
  }

  @Test
  void exposesLinearDynamicsLabelsWithoutASeparateTable() {
    ControlInstance attack = mapping("0 - 120msec", 0, 120);
    ViewControl attackControl = control();
    ParameterTableResolver.decorate("YAMAHA_01V96I", attack, attackControl);
    assertEquals("ms", attackControl.unit);
    assertTrue(
        attackControl.options.stream()
            .anyMatch(option -> option.source == 60 && "60 ms".equals(option.name)));

    ControlInstance threshold = mapping("-54dB - 0dB", -540, 0);
    ViewControl thresholdControl = control();
    ParameterTableResolver.decorate("YAMAHA_01V96I", threshold, thresholdControl);
    assertEquals("dB", thresholdControl.unit);
    assertTrue(
        thresholdControl.options.stream()
            .anyMatch(option -> option.source == -540 && "-54.00dB".equals(option.name)));
  }

  private static void assertTableOptions(
      String desk, String comment, int min, int max, int[] values, String[] names) {
    ControlInstance instance = mapping(comment, min, max);
    ViewControl control = control();

    ParameterTableResolver.decorate(desk, instance, control);

    for (int index = 0; index < values.length; index++) {
      final int expectedValue = values[index];
      final String expectedName = names[index];
      assertTrue(
          control.options.stream()
              .anyMatch(
                  option -> option.source == expectedValue && expectedName.equals(option.name)),
          desk + " " + comment + " should contain " + expectedName);
    }
  }

  private static ControlInstance mapping(String comment, int min, int max) {
    SysexMapping mapping = mock(SysexMapping.class);
    when(mapping.getComment()).thenReturn(comment);
    ControlInstance instance = mock(ControlInstance.class);
    when(instance.getSysex()).thenReturn(mapping);
    when(instance.getMin()).thenReturn(min);
    when(instance.getMax()).thenReturn(max);
    return instance;
  }

  private static ViewControl control() {
    return new ViewControl(
        "TEST",
        "test",
        "Test",
        ControlType.SELECT,
        0,
        0,
        200,
        0,
        0,
        "group",
        "subcontrol",
        0,
        "test-view",
        "test",
        null,
        null,
        0);
  }
}
