package MidiControl.ContextModel.ViewBuilders;

import MidiControl.ContextModel.Context;
import MidiControl.ContextModel.ContextFilter;
import MidiControl.ContextModel.ViewBuilder;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

public class MixAuxBusViewBuilder implements ViewBuilder {
  private static Logger logger = Logger.getLogger(MixAuxBusViewBuilder.class.getName());

  public MixAuxBusViewBuilder() {}

  @Override
  public List<ViewControl> build(Context context, CanonicalRegistry registry, String suffix) {

    List<ViewControl> result = new ArrayList<>();

    if (!supports(context)) {
      return result;
    }

    String contextId = context.getId();

    String family = contextId.split("\\.")[0];

    String prefix;
    switch (family) {
      case "mix":
        prefix = "kMix";
        break;
      case "aux":
        prefix = "kAUX";
        break;
      case "bus":
        prefix = "kBus";
        break;
      case "matrix":
        prefix = "kMatrix";
        break;
      case "mono":
        prefix = "kStereo";
        break;
      case "stereo":
        prefix = "kStereo";
        break;
      case "edit":
        prefix = "kInput";
        break;
      default:
        prefix = null;
        break;
    }

    logger.fine("Building " + contextId);

    if (prefix == null) {
      return result;
    }

    String viewType = "mix-bus-view";

    String viewSuffix = suffix != null ? suffix : contextId;

    List<ControlInstance> all = new ArrayList<>();

    for (ContextFilter filter : context.getFilters()) {
      all.addAll(registry.getInstancesForFilter(filter));
    }

    ControlInstance fader = findInstance(all, prefix + "Fader", "kFader");

    if (context.getId().startsWith("stereo.")) {
      fader = findInstance(all, "kStereoFader", "kFader");
    }

    if (fader != null) {
      result.add(MidiControl.Controls.Widgets.Fader.createBusFader(fader, viewType, viewSuffix));
    }

    addChannelOn(result, all, family, prefix, viewType, viewSuffix);

    ControlInstance pan = findFirst(all, prefix + "Pan", "kPan", prefix + "Balance", "kBalance");

    if (pan != null) {
      result.add(MidiControl.Controls.Widgets.Pan.createBusPan(pan, viewType, viewSuffix));
    }

    MidiControl.Controls.Widgets.Dynamics.addBlock(
        result, all, prefix + "Dynamics", prefix + "Comp", 2, viewType, viewSuffix);

    addEqControls(result, all, prefix, viewType, viewSuffix);

    return result;
  }

  public boolean supports(Context context) {
    return context.getId().startsWith("mix.")
        || context.getId().startsWith("aux.")
        || context.getId().startsWith("bus.")
        || context.getId().startsWith("matrix.")
        || context.getId().startsWith("mono.")
        || context.getId().startsWith("stereo.");
  }

  private void addChannelOn(
      List<ViewControl> result,
      List<ControlInstance> controls,
      String family,
      String prefix,
      String viewType,
      String viewSuffix) {

    ControlInstance channelOn;
    switch (family) {
      case "mix":
        channelOn = findInstance(controls, "kMixOn", "kChannelOn");
        break;
      case "matrix":
        channelOn = findInstance(controls, "kMatrixOn", "kChannelOn");
        break;
      case "aux":
        channelOn = findFirst(controls, "kAUXChannelOn", "kChannelOn", "kAUXOn", "kChannelOn");
        break;
      case "bus":
        channelOn = findFirst(controls, "kBusChannelOn", "kChannelOn", "kBusOn", "kChannelOn");
        break;
      case "stereo":
        channelOn =
            findFirst(controls, "kStereoOn", "kChannelOn", "kStereoChannelOn", "kChannelOn");
        break;
      case "mono":
        channelOn = findInstance(controls, "kStereoOn", "kChannelOn");
        break;
      default:
        channelOn = findInstance(controls, prefix + "On", "kChannelOn");
        break;
    }

    if (channelOn != null) {
      result.add(
          MidiControl.Controls.Widgets.ChannelOn.createBusChannelOn(
              channelOn, viewType, viewSuffix));
    }
  }

  private void addEqControls(
      List<ViewControl> result,
      List<ControlInstance> controls,
      String prefix,
      String viewType,
      String viewSuffix) {
    String[] legacyBandNames = {"kEQLow", "kEQLowMid", "kEQHiMid", "kEQHi"};

    for (int band = 0; band < legacyBandNames.length; band++) {
      int bandNumber = band + 1;
      String canonicalPrefix = "kEQ" + bandNumber;
      String legacyPrefix = legacyBandNames[band];

      for (char parameter : new char[] {'G', 'F', 'Q'}) {
        ControlInstance control =
            findFirst(
                controls,
                prefix + "EQ",
                canonicalPrefix + parameter,
                "kAUXEQ",
                legacyPrefix + parameter);

        if (control != null) {
          result.add(
              MidiControl.Controls.Widgets.EQ.createEqBandControl(
                  control, bandNumber, parameter, viewType, viewSuffix));
        }
      }
    }
  }

  private ControlInstance findInstance(
      List<ControlInstance> instances, String group, String subcontrol) {

    return instances.stream()
        .filter(ci -> group.equals(ci.getGroup()) && subcontrol.equals(ci.getSubcontrol()))
        .findFirst()
        .orElse(null);
  }

  private ControlInstance findFirst(
      List<ControlInstance> instances, String group1, String sub1, String group2, String sub2) {

    ControlInstance result = findInstance(instances, group1, sub1);

    if (result != null) {
      return result;
    }

    return findInstance(instances, group2, sub2);
  }
}
