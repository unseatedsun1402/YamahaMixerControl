package MidiControl.Controls.Widgets;

import MidiControl.ContextModel.ChannelSource;
import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.ControlInstance;
import java.util.ArrayList;
import java.util.List;

public class Dynamics {
  private static final String[] RATIO_OPTIONS = {
    "1:1",
    "1.1:1",
    "1.3:1",
    "1.5:1",
    "1.7:1",
    "2:1",
    "2.5:1",
    "3:1",
    "3.5:1",
    "4:1",
    "5:1",
    "6:1",
    "8:1",
    "10:1",
    "20:1",
    "\u221e:1"
  };

  private static final Parameter[] PARAMETERS = {
    new Parameter("ON", "On", ControlType.TOGGLE, "On"),
    new Parameter("TYPE", "Type", ControlType.SELECT, "Type"),
    new Parameter("POSITION", "Position", ControlType.SELECT, "LocComp"),
    new Parameter("KEY_IN", "Key In", ControlType.SELECT, "KeyIn"),
    new Parameter("KEY_CHANNEL", "Key Channel", ControlType.SELECT, "KeyCh"),
    new Parameter("KEY_AUX", "Key AUX", ControlType.SELECT, "KeyAUX"),
    new Parameter("FILTER_ON", "Key Filter", ControlType.TOGGLE, "FilterOn"),
    new Parameter("FILTER_TYPE", "Filter Type", ControlType.SELECT, "FilterType"),
    new Parameter(
        "FILTER_FREQUENCY", "Filter Frequency", ControlType.SLIDER_HORIZONTAL, "FilterFreq"),
    new Parameter("FILTER_Q", "Filter Q", ControlType.SLIDER_HORIZONTAL, "FilterQ"),
    new Parameter("ATTACK", "Attack", ControlType.SLIDER_HORIZONTAL, "Attack"),
    new Parameter("RANGE", "Range", ControlType.SLIDER_HORIZONTAL, "Range"),
    new Parameter("HOLD", "Hold", ControlType.SLIDER_HORIZONTAL, "Hold"),
    new Parameter("RELEASE", "Release / Decay", ControlType.SLIDER_HORIZONTAL, "Release", "Decay"),
    new Parameter("RATIO", "Ratio", ControlType.SELECT, "Ratio"),
    new Parameter("GAIN", "Makeup Gain", ControlType.SLIDER_HORIZONTAL, "Gain"),
    new Parameter("KNEE", "Knee", ControlType.SLIDER_HORIZONTAL, "Knee"),
    new Parameter("THRESHOLD", "Threshold", ControlType.SLIDER_HORIZONTAL, "Threshold")
  };

  public static void addBlock(
      List<ViewControl> controls,
      List<ControlInstance> instances,
      String dynamicsGroup,
      String legacyGroup,
      int block,
      String viewType,
      String viewSuffix) {
    for (Parameter parameter : PARAMETERS) {
      ControlInstance instance = findInstance(instances, parameter, dynamicsGroup, legacyGroup);
      if (instance == null) {
        continue;
      }

      String role = "DYNAMICS" + block + "_" + parameter.roleSuffix;
      ViewControl control =
          Generic.createGenericControl(
              instance,
              "DYN" + block + "_" + parameter.roleSuffix,
              "input.dynamics" + block,
              parameter.label,
              parameter.type,
              viewType,
              viewSuffix,
              role,
              null);
      control.options = optionsFor(instance, parameter);
      if (parameter.type == ControlType.SLIDER_HORIZONTAL) {
        control.type = ControlType.KNOB;
      }
      if (control.options == null && control.type == ControlType.SELECT) {
        control.type = ControlType.SLIDER_HORIZONTAL;
      }
      controls.add(control);
    }
  }

  private static ControlInstance findInstance(
      List<ControlInstance> instances,
      Parameter parameter,
      String dynamicsGroup,
      String legacyGroup) {
    for (String suffix : parameter.dynamicSuffixes) {
      ControlInstance instance = find(instances, dynamicsGroup, "kDyna" + suffix);
      if (instance != null) {
        return instance;
      }
    }

    String legacyPrefix = legacyGroup.endsWith("Gate") ? "kGate" : "kComp";
    for (String suffix : parameter.legacySuffixes) {
      ControlInstance instance = find(instances, legacyGroup, legacyPrefix + suffix);
      if (instance != null) {
        return instance;
      }
    }
    return null;
  }

  private static ControlInstance find(
      List<ControlInstance> instances, String group, String subcontrol) {
    return instances.stream()
        .filter(instance -> group.equals(instance.getGroup()))
        .filter(instance -> subcontrol.equals(instance.getSubcontrol()))
        .findFirst()
        .orElse(null);
  }

  private static List<ChannelSource> optionsFor(ControlInstance instance, Parameter parameter) {
    switch (parameter.roleSuffix) {
      case "TYPE":
        return options(instance.getMin(), typeLabels(instance));
      case "POSITION":
        return options(instance.getMin(), "Pre EQ", "Post EQ", "Post Fader");
      case "KEY_IN":
        return keyInputOptions(instance);
      case "KEY_CHANNEL":
        return numberedOptions(instance, "Channel");
      case "KEY_AUX":
        return numberedOptions(instance, "AUX");
      case "FILTER_TYPE":
        return options(instance.getMin(), "HPF", "LPF", "BPF");
      case "RATIO":
        return options(instance.getMin(), RATIO_OPTIONS);
      default:
        return null;
    }
  }

  private static List<ChannelSource> keyInputOptions(ControlInstance instance) {
    if (instance.getGroup().endsWith("Gate")) {
      return options(instance.getMin(), "Self", "Channel", "AUX");
    }
    return null;
  }

  private static List<ChannelSource> numberedOptions(ControlInstance instance, String prefix) {
    List<ChannelSource> options = new ArrayList<>();
    for (int value = instance.getMin(); value <= instance.getMax(); value++) {
      ChannelSource option = new ChannelSource();
      option.source = value;
      option.name = prefix + " " + (value + 1);
      options.add(option);
    }
    return options;
  }

  private static String[] typeLabels(ControlInstance instance) {
    if (instance.getGroup().endsWith("Gate")) {
      return new String[] {"Gate", "Ducking"};
    }
    if (instance.getGroup().endsWith("Comp")) {
      return new String[] {"Comp", "Expander", "Compander H", "Compander S"};
    }

    String[] labels = {
      "Gate", "Ducking", "Comp", "Expander", "Compander H", "Compander S", "De-Essor"
    };
    int length = Math.min(labels.length, instance.getMax() - instance.getMin() + 1);
    String[] applicable = new String[length];
    for (int i = 0; i < length; i++) {
      int source = instance.getMin() + i;
      applicable[i] = source < labels.length ? labels[source] : "Type " + source;
    }
    return applicable;
  }

  private static List<ChannelSource> options(int start, String... labels) {
    List<ChannelSource> options = new ArrayList<>();
    for (int i = 0; i < labels.length; i++) {
      ChannelSource option = new ChannelSource();
      option.source = start + i;
      option.name = labels[i];
      options.add(option);
    }
    return options;
  }

  private static class Parameter {
    private final String roleSuffix;
    private final String label;
    private final ControlType type;
    private final List<String> dynamicSuffixes;
    private final List<String> legacySuffixes;

    private Parameter(
        String roleSuffix,
        String label,
        ControlType type,
        String suffix,
        String... alternateSuffixes) {
      this(roleSuffix, label, type, suffix, alternateSuffixes, suffix, alternateSuffixes);
    }

    private Parameter(
        String roleSuffix,
        String label,
        ControlType type,
        String dynamicSuffix,
        String[] dynamicAlternates,
        String legacySuffix,
        String[] legacyAlternates) {
      this.roleSuffix = roleSuffix;
      this.label = label;
      this.type = type;
      this.dynamicSuffixes = new ArrayList<>();
      this.dynamicSuffixes.add(dynamicSuffix);
      this.dynamicSuffixes.addAll(List.of(dynamicAlternates));
      this.legacySuffixes = new ArrayList<>();
      this.legacySuffixes.add(legacySuffix);
      this.legacySuffixes.addAll(List.of(legacyAlternates));
    }
  }
}
