package MidiControl.ContextModel;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

public class PatchViewBuilder implements ViewBuilder {

  private static final Logger log = Logger.getLogger(PatchViewBuilder.class.getName());

  private static volatile boolean debug = false;

  public static void enableDebug() {
    debug = true;
  }

  public static void disableDebug() {
    debug = false;
  }

  private static final Set<String> OUTPUT_GROUPS =
      Set.of(
          "kOmniOutput",
          "kSlotOutput",
          "kPatchOutOmniOutSrc",
          "kPatchOutSlotOutSrc",
          "kAdatOutput",
          "kUsbOutput",
          "kDigital2trOut",
          "kPatchOutD2trSrc",
          "kStereoOut",
          "kGEQInsertion",
          "kBusInsertInput",
          "kAUXInsertInput",
          "kMatrixInsertInput",
          "kStereoInsertInput");

  private static final List<String> OUTPUT_SUBCONTROL_PREFIXES =
      List.of(
          "kSlotOut",
          "kOmniOut",
          "kD2trOut",
          "kBusInsertIn",
          "kAUXInsertIn",
          "kMatrixInsertIn",
          "kStereoInsertIn",
          "kDigital2trOutIndex",
          "kStereoOutIndex",
          "kGEQInsert");

  @Override
  public List<ViewControl> build(Context context, CanonicalRegistry registry, String suffix) {

    List<ViewControl> result = new ArrayList<>();

    ContextType type = context.getContextType(); // <- use this, don't cache
    String viewType = "channel-view";
    String viewSuffix = suffix != null ? suffix : context.getId();

    int ch = extractContextIndex(context.getId());
    if (ch < 0) {
      log.warning(
          () ->
              String.format(
                  "[PatchViewBuilder] Could not extract index from contextId=%s", context.getId()));
      return result;
    }

    List<ControlInstance> all = new ArrayList<>();
    for (ContextFilter filter : context.getFilters()) {
      all.addAll(registry.getInstancesForFilter(filter));
    }

    ControlInstance patchTarget =
        all.stream()
            .filter(instance -> isPatchDestination(instance, type))
            .min(
                java.util.Comparator.comparingInt(
                    instance -> patchDestinationPriority(instance, type)))
            .orElse(null);

    if (patchTarget == null) {
      log.warning(
          () ->
              String.format(
                  "No patch destination found for contextId=%s type=%s", context.getId(), type));
      return result;
    }

    if (debug)
      log.fine(
          String.format(
              "[PatchViewBuilder]   Control: group=%s sub=%s idx=%d",
              patchTarget.getGroup(), patchTarget.getSubcontrol(), patchTarget.getInstanceIndex()));

    result.add(createPatchSelector(patchTarget, viewType, viewSuffix, ch, type));
    return result;
  }

  private boolean isPatchDestination(ControlInstance ci, ContextType type) {
    String g = ci.getGroup();
    String s = ci.getSubcontrol();

    if (debug) log.fine(String.format("Current type to check %s against %s.%s", type, g, s));

    switch (type) {
      case CHANNEL:
        return g.equals("kChannelInput")
            || g.equals("kChannelInsertInput")
            || g.equals("kEffectInput")
            || s.contains("PatchIn");
      case OUTPUT:
        return OUTPUT_GROUPS.contains(g)
            && OUTPUT_SUBCONTROL_PREFIXES.stream().anyMatch(prefix -> s.startsWith(prefix));
      default:
        return false;
    }
  }

  private int patchDestinationPriority(ControlInstance ci, ContextType type) {
    if (type == ContextType.CHANNEL) {
      if ("kChannelInput".equals(ci.getGroup())) return 0;
      if ("kPatchInInput".equals(ci.getGroup())) return 0;
      if ("kChannelInsertInput".equals(ci.getGroup())) return 1;
      if ("kPatchInInsertInput".equals(ci.getGroup())) return 1;
      if ("kEffectInput".equals(ci.getGroup())) return 2;
      return 3;
    }
    if (type == ContextType.OUTPUT) return 0;
    return 10;
  }

  private ViewControl createPatchSelector(
      ControlInstance ci, String viewType, String viewSuffix, int channelIndex, ContextType type) {

    String label;
    switch (type) {
      case CHANNEL:
        label = "Input Patch";
        break;
      case MIX:
        label = "Bus Patch";
        break;
      case OUTPUT:
        label = ci.getSubcontrol().substring(1);
        break;
      default:
        label = "Patch";
        break;
    }

    return new ViewControl(
        "PATCH_SELECTOR",
        "input.patch",
        label,
        ControlType.SELECTOR,
        0,
        ci.getMin(),
        ci.getMax(),
        ci.getValue(),
        ci.getSysex() != null ? ci.getSysex().getDefault_value() : (channelIndex + 1),
        ci.getGroup(),
        ci.getSubcontrol(),
        ci.getInstanceIndex(),
        viewType,
        viewSuffix,
        "INPUT_PATCH",
        null,
        channelIndex);
  }

  private int extractContextIndex(String contextId) {
    int dot = contextId.lastIndexOf('.');
    if (dot == -1) return -1;

    try {
      return Integer.parseInt(contextId.substring(dot + 1));
    } catch (NumberFormatException e) {
      return -1;
    }
  }
}
