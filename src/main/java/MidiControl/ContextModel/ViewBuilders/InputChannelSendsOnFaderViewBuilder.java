package MidiControl.ContextModel.ViewBuilders;

import MidiControl.ContextModel.Context;
import MidiControl.ContextModel.ViewBuilder;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class InputChannelSendsOnFaderViewBuilder implements ViewBuilder {

  private static final Logger logger =
      Logger.getLogger(InputChannelSendsOnFaderViewBuilder.class.getName());

  private static final Pattern SEND_PATTERN =
      Pattern.compile("^k(Mix|AUX)(0*[0-9]+)Level$", Pattern.CASE_INSENSITIVE);

  private String targetBusId = "MIX1";
  private boolean hasMixBuses = false;
  private boolean hasAuxBuses = false;

  public InputChannelSendsOnFaderViewBuilder() {}

  @Override
  public List<ViewControl> build(Context context, CanonicalRegistry registry, String suffix) {

    int channelIndex = registry.extractContextIndex(context.getId());

    if (suffix != null && !suffix.isBlank()) {
      targetBusId = suffix.toUpperCase();
    }

    String viewType = "input-sof-view";
    String viewSuffix = suffix != null ? suffix : targetBusId;

    List<ViewControl> result = new ArrayList<>();

    // CHANNEL ON

    ControlInstance channelOn = registry.find(channelIndex, "kInputOn", "kChannelOn");

    if (channelOn == null) {
      channelOn = registry.find(channelIndex, "kInputChannelOn", "kChannelOn");
    }

    if (channelOn != null) {
      result.add(
          MidiControl.Controls.Widgets.ChannelOn.createChannelOn(
              channelOn, viewType, viewSuffix, channelIndex));
    }

    // PAN

    ControlInstance pan = registry.find(channelIndex, "kInputPan", "kChannelPan");

    if (pan == null) {
      pan = registry.find(channelIndex, "kInputChannelPan", "kChannelPan");
    }

    if (pan != null) {
      result.add(
          MidiControl.Controls.Widgets.Pan.createPan(pan, viewType, viewSuffix, channelIndex));
    }

    addEqControls(result, registry, channelIndex, viewType, viewSuffix);

    List<ControlInstance> all = registry.getAllInstancesForContext(context.getId());
    MidiControl.Controls.Widgets.Dynamics.addBlock(
        result, all, "kInputDynamics1", "kInputGate", 1, viewType, viewSuffix);
    MidiControl.Controls.Widgets.Dynamics.addBlock(
        result, all, "kInputDynamics2", "kInputComp", 2, viewType, viewSuffix);

    hasMixBuses = all.stream().anyMatch(ci -> ci.getSubcontrol().startsWith("kMix"));
    hasAuxBuses = all.stream().anyMatch(ci -> ci.getSubcontrol().startsWith("kAUX"));

    if (suffix != null && !suffix.isBlank()) {
      targetBusId = suffix.toUpperCase();
    }

    if (targetBusId.startsWith("MIX") && !hasMixBuses && hasAuxBuses) {
      targetBusId = targetBusId.replace("MIX", "AUX");
    }

    if (targetBusId.startsWith("AUX") && !hasAuxBuses && hasMixBuses) {
      targetBusId = targetBusId.replace("AUX", "MIX");
    }

    all.stream()
        .filter(ci -> "kInputToMix".equals(ci.getGroup()) || "kInputAUX".equals(ci.getGroup()))
        .filter(ci -> isSendLevel(ci.getSubcontrol()))
        .filter(ci -> sendMatchesTargetBus(ci.getSubcontrol()))
        .findFirst()
        .ifPresentOrElse(
            ci ->
                result.add(
                    MidiControl.Controls.Widgets.Fader.createSendAsFader(
                        ci, viewType, viewSuffix, targetBusId)),
            () -> {
              if (!targetBusId.contains("EDIT"))
                logger.warning("SOF: No matching send found for " + targetBusId);
            });

    return result;
  }

  private void addEqControls(
      List<ViewControl> result,
      CanonicalRegistry registry,
      int channelIndex,
      String viewType,
      String viewSuffix) {
    String[] legacyBandNames = {"kEQLow", "kEQLowMid", "kEQHiMid", "kEQHi"};

    for (int band = 0; band < legacyBandNames.length; band++) {
      int bandNumber = band + 1;
      String canonicalPrefix = "kEQ" + bandNumber;
      String legacyPrefix = legacyBandNames[band];

      for (char parameter : new char[] {'G', 'F', 'Q'}) {
        ControlInstance control =
            registry.find(channelIndex, "kInputEQ", canonicalPrefix + parameter);

        if (control == null) {
          control = registry.find(channelIndex, "kInputEQ", legacyPrefix + parameter);
        }

        if (control != null) {
          result.add(
              MidiControl.Controls.Widgets.EQ.createEqBandControl(
                  control, bandNumber, parameter, viewType, viewSuffix));
        }
      }
    }
  }

  private boolean isSendLevel(String sub) {
    return SEND_PATTERN.matcher(sub).matches();
  }

  private boolean sendMatchesTargetBus(String subcontrol) {
    Matcher m = SEND_PATTERN.matcher(subcontrol);
    if (!m.matches()) return false;

    String type = m.group(1).toUpperCase();
    String indexRaw = m.group(2);
    int index = Integer.parseInt(indexRaw);

    String busId = type + index;

    return busId.equalsIgnoreCase(targetBusId);
  }
}
