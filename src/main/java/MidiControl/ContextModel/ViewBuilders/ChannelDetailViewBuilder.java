package MidiControl.ContextModel.ViewBuilders;

import MidiControl.ContextModel.ChannelSource;
import MidiControl.ContextModel.Context;
import MidiControl.ContextModel.ContextFilter;
import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.InputPatchResolver;
import MidiControl.ContextModel.ParameterTableResolver;
import MidiControl.ContextModel.ViewBuilder;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Channel Detail ViewBuilder
 *
 * <p>Produces a comprehensive single-channel editing view by combining the control sets from {@link
 * InputChannelStripViewBuilder} (all sends + fader), {@link InputChannelSendsOnFaderViewBuilder}
 * (on, pan, EQ, dynamics), and {@link MixAuxBusViewBuilder} (bus fader, pan, comp, EQ) — plus
 * additional per-channel controls (mute, pair, attenuation) that the existing builders omit.
 *
 * <p>For input channels ({@code channel.N}):
 *
 * <ul>
 *   <li>CHANNEL_ON toggle
 *   <li>MUTE toggle
 *   <li>PAIR toggle
 *   <li>PAN horizontal slider
 *   <li>ATTENUATION knob and input patch selector
 *   <li>EQ — 4 bands x G/F/Q
 *   <li>GATE / DYNAMICS1 toggle
 *   <li>COMPRESSOR / DYNAMICS2 — on toggle, ratio, threshold
 *   <li>Mix/aux send levels, on and pre/post controls, and bus assignments
 *   <li>Mute-group assignments
 *   <li>FADER
 * </ul>
 *
 * <p>For output buses ({@code mix.N}, {@code aux.N}, {@code stereo.0}):
 *
 * <ul>
 *   <li>BUS_FADER
 *   <li>PAN
 *   <li>COMPRESSOR — on toggle, ratio, threshold
 *   <li>EQ — 4 bands x G/F/Q
 *   <li>Mute-group assignments
 * </ul>
 *
 * <p>Registered under the key {@code "channel-detail-view"} in {@link
 * MidiControl.Server.MidiServer}. The frontend requests this view via {@code
 * ws.requestUiModel(contextId, "channel-detail-view")}.
 */
public class ChannelDetailViewBuilder implements ViewBuilder {

  private static final Logger logger = Logger.getLogger(ChannelDetailViewBuilder.class.getName());

  private static final Pattern SEND_PATTERN =
      Pattern.compile("^k(Mix|AUX)(\\d+)Level$", Pattern.CASE_INSENSITIVE);
  private static final Pattern MUTE_GROUP_PATTERN =
      Pattern.compile("^k(?:MuteAssign|InGroupMute|BusGroupMute)(\\d+)$");
  private static final Pattern BUS_ROUTING_PATTERN = Pattern.compile("^kRoutingBus(\\d+)$");

  private static final String VIEW_TYPE = "channel-detail-view";

  public ChannelDetailViewBuilder() {}

  @Override
  public List<ViewControl> build(Context context, CanonicalRegistry registry, String suffix) {

    String contextId = context.getId();
    String family = contextId.contains(".") ? contextId.split("\\.")[0] : "";

    switch (family) {
      case "channel":
        return buildInputChannelDetail(context, registry, suffix);
      case "mix":
      case "aux":
      case "stereo":
      case "bus":
      case "matrix":
      case "mono":
        return buildBusDetail(context, registry, suffix);
      default:
        logger.warning("ChannelDetailViewBuilder: unsupported context: " + contextId);
        return new ArrayList<>();
    }
  }

  // =================== INPUT CHANNEL ===================

  private List<ViewControl> buildInputChannelDetail(
      Context context, CanonicalRegistry registry, String suffix) {

    List<ViewControl> result = new ArrayList<>();

    int channelIndex = registry.extractContextIndex(context.getId());
    if (channelIndex < 0) return result;

    String viewSuffix = suffix != null ? suffix : context.getId();

    List<ControlInstance> all = new ArrayList<>();
    for (ContextFilter filter : context.getFilters()) {
      all.addAll(registry.getInstancesForFilter(filter));
    }

    // --- Channel On ---
    ControlInstance channelOn = registry.find(channelIndex, "kInputOn", "kChannelOn");
    if (channelOn == null) {
      channelOn = registry.find(channelIndex, "kInputChannelOn", "kChannelOn");
    }
    if (channelOn != null) {
      result.add(
          MidiControl.Controls.Widgets.ChannelOn.createChannelOn(
              channelOn, VIEW_TYPE, viewSuffix, channelIndex));
    }

    // --- Mute ---
    ControlInstance mute = findInstance(all, "kInputMute", "kMute");
    if (mute != null) {
      result.add(
          MidiControl.Controls.Widgets.Generic.createGenericControl(
              mute,
              "MUTE",
              "channel.mute",
              "Mute",
              ControlType.TOGGLE,
              VIEW_TYPE,
              viewSuffix,
              "INPUT_MUTE",
              null));
    }

    ControlInstance solo =
        findFirst(all, "kSetupCueInput", "kCueOn", "kSetupSoloChOn", "kSoloChOn");
    if (solo != null) {
      result.add(
          MidiControl.Controls.Widgets.Generic.createGenericControl(
              solo,
              "SOLO",
              "channel.solo",
              "Solo / Cue",
              ControlType.TOGGLE,
              VIEW_TYPE,
              viewSuffix,
              "INPUT_SOLO",
              null));
    }

    // --- Pair ---
    ControlInstance pair = findFirstInGroup(all, "kInputPair");
    if (pair != null) {
      result.add(
          MidiControl.Controls.Widgets.Generic.createGenericControl(
              pair,
              "PAIR",
              "channel.pair",
              "Pair",
              ControlType.TOGGLE,
              VIEW_TYPE,
              viewSuffix,
              "INPUT_PAIR",
              null));
    }

    // --- Pan ---
    ControlInstance pan = registry.find(channelIndex, "kInputPan", "kChannelPan");
    if (pan == null) {
      pan = registry.find(channelIndex, "kInputChannelPan", "kChannelPan");
    }
    if (pan != null) {
      result.add(
          MidiControl.Controls.Widgets.Pan.createPan(pan, VIEW_TYPE, viewSuffix, channelIndex));
    }

    // --- Attenuation ---
    ControlInstance ha = findInstance(all, "kInputAttenuator", "kAtt");
    if (ha != null) {
      result.add(
          MidiControl.Controls.Widgets.Generic.createGenericControl(
              ha,
              "ATTENUATION",
              "input.patch",
              "Attenuation",
              ControlType.KNOB,
              VIEW_TYPE,
              viewSuffix,
              "INPUT_ATTENUATION",
              null));
    }

    ControlInstance directOut = findInstance(all, "kDirectOut", "kDirectOutIndex");
    if (directOut != null) {
      ViewControl direct =
          createControl(
              directOut,
              "DIRECT_OUT",
              "input.direct-out",
              "Direct Out",
              ControlType.SELECT,
              viewSuffix,
              "INPUT_DIRECT_OUT",
              null);
      ParameterTableResolver.decorate(registry.getDeskType(), directOut, direct);
      result.add(direct);
    }

    ControlInstance directOn = findInstance(all, "kInputDirectOut", "kDirectOutOn");
    if (directOn != null) {
      result.add(
          MidiControl.Controls.Widgets.Generic.createGenericControl(
              directOn,
              "DIRECT_OUT_ON",
              "input.direct-out",
              "Direct Out",
              ControlType.TOGGLE,
              VIEW_TYPE,
              viewSuffix,
              "INPUT_DIRECT_OUT_ON",
              null));
    }

    ControlInstance directLocation = findInstance(all, "kInputDirectOut", "kDirectOutLocation");
    if (directLocation != null) {
      ViewControl location =
          createControl(
              directLocation,
              "DIRECT_OUT_LOCATION",
              "input.direct-out",
              "Direct Out Tap",
              ControlType.SELECT,
              viewSuffix,
              "INPUT_DIRECT_OUT_LOCATION",
              null);
      location.options = directOutLocationOptions(directLocation);
      result.add(location);
    }

    ControlInstance directLevel = findInstance(all, "kInputDirectOut", "kDirectOutLevel");
    if (directLevel != null) {
      result.add(
          MidiControl.Controls.Widgets.Generic.createGenericControl(
              directLevel,
              "DIRECT_OUT_LEVEL",
              "input.direct-out",
              "Direct Out Level",
              ControlType.KNOB,
              VIEW_TYPE,
              viewSuffix,
              "INPUT_DIRECT_OUT_LEVEL",
              null));
    }

    ControlInstance inputPatch =
        findFirst(all, "kChannelInput", "kChannelIn", "kPatchInInput", "kPatchIn");
    if (inputPatch != null) {
      ViewControl patch =
          createControl(
              inputPatch,
              "INPUT_PATCH",
              "input.patch",
              "Input source",
              ControlType.SELECT,
              viewSuffix,
              "INPUT_PATCH",
              null);
      ParameterTableResolver.decorate(registry.getDeskType(), inputPatch, patch);
      result.add(patch);
    }

    if (registry.getGroup("kInputHA") != null) {
      Integer headAmpIndex =
          InputPatchResolver.resolveHeadAmpIndex(
              registry.getDeskType(), inputPatch);
      if (headAmpIndex != null) {
        ControlInstance haGain =
            registry.resolve("kInputHA.kHAGain." + headAmpIndex);
        if (haGain != null) {
          result.add(
              MidiControl.Controls.Widgets.Generic.createGenericControl(
                  haGain,
                  "HA_GAIN",
                  "input.patch",
                  "HA Gain",
                  ControlType.KNOB,
                  VIEW_TYPE,
                  viewSuffix,
                  "INPUT_HA_GAIN",
                  null));
        }

        ControlInstance phantom =
            registry.resolve("kInputHA.kHAPhantom." + headAmpIndex);
        if (phantom != null) {
          result.add(
              MidiControl.Controls.Widgets.Generic.createGenericControl(
                  phantom,
                  "HA_PHANTOM",
                  "input.patch",
                  "48V",
                  ControlType.TOGGLE,
                  VIEW_TYPE,
                  viewSuffix,
                  "INPUT_HA_PHANTOM",
                  null));
        }
      }
    }

    ControlInstance phase = findInstance(all, "kInputPhase", "kPhase");
    if (phase != null) {
      result.add(
          MidiControl.Controls.Widgets.Generic.createGenericControl(
              phase,
              "HA_PHASE",
              "input.patch",
              "Phase",
              ControlType.TOGGLE,
              VIEW_TYPE,
              viewSuffix,
              "INPUT_PHASE",
              null));
    }

    addMuteGroups(result, all, "kInputMute", "kInputGroup", viewSuffix);

    // --- EQ (4 bands x G/F/Q) ---
    addInputEqControls(result, registry, channelIndex, viewSuffix);

    MidiControl.Controls.Widgets.Dynamics.addBlock(
        result, all, "kInputDynamics1", "kInputGate", 1, VIEW_TYPE, viewSuffix);
    MidiControl.Controls.Widgets.Dynamics.addBlock(
        result, all, "kInputDynamics2", "kInputComp", 2, VIEW_TYPE, viewSuffix);

    // --- All Send Mix knobs (sorted by bus index) ---
    all.stream()
        .filter(ci -> "kInputToMix".equals(ci.getGroup()) || "kInputAUX".equals(ci.getGroup()))
        .filter(ci -> isSendLevel(ci.getSubcontrol()))
        .sorted(Comparator.comparingInt(ci -> extractSendIndex(ci.getSubcontrol())))
        .forEach(
            ci -> {
              int send = extractSendIndex(ci.getSubcontrol());
              String familyName = "kInputAUX".equals(ci.getGroup()) ? "Aux" : "Mix";
              String subPrefix = "k" + ("Aux".equals(familyName) ? "AUX" : "Mix") + send;
              ViewControl level =
                  MidiControl.Controls.Widgets.SendMix.createSendMix(
                      ci, VIEW_TYPE, viewSuffix, channelIndex);
              level.label = familyName + " " + send;
              result.add(level);
              addSendToggle(
                  result,
                  all,
                  ci.getGroup(),
                  subPrefix + "On",
                  "On",
                  "INPUT_SEND_ON",
                  send,
                  viewSuffix);
              addSendToggle(
                  result,
                  all,
                  ci.getGroup(),
                  subPrefix + ("Aux".equals(familyName) ? "Pre" : "Pos"),
                  "Pre/Post",
                  "INPUT_SEND_PRE",
                  send,
                  viewSuffix);
              if ("Mix".equals(familyName)) {
                all.stream()
                    .filter(
                        type ->
                            "kMixBusType".equals(type.getGroup())
                                && "kBusType".equals(type.getSubcontrol())
                                && type.getInstanceIndex() == send - 1)
                    .findFirst()
                    .ifPresent(
                        type ->
                            result.add(
                                createControl(
                                    type,
                                    "SEND_TYPE_" + send,
                                    "input.send",
                                    "Mix type",
                                    ControlType.DATA,
                                    viewSuffix,
                                    "INPUT_SEND_TYPE",
                                    send)));
              }
            });

    all.stream()
        .filter(ci -> "kInputRouting".equals(ci.getGroup()))
        .filter(ci -> BUS_ROUTING_PATTERN.matcher(ci.getSubcontrol()).matches())
        .sorted(
            Comparator.comparingInt(
                ci -> extractPatternIndex(BUS_ROUTING_PATTERN, ci.getSubcontrol())))
        .forEach(
            ci -> {
              int bus = extractPatternIndex(BUS_ROUTING_PATTERN, ci.getSubcontrol());
              result.add(
                  createControl(
                      ci,
                      "BUS_ROUTE_" + bus,
                      "input.bus-routing",
                      "Bus " + bus,
                      ControlType.TOGGLE,
                      viewSuffix,
                      "INPUT_BUS_ROUTE",
                      bus));
            });

    // --- Fader ---
    all.stream()
        .filter(ci -> "kInputFader".equals(ci.getGroup()))
        .filter(ci -> "kFader".equals(ci.getSubcontrol()))
        .findFirst()
        .ifPresent(
            ci ->
                result.add(
                    MidiControl.Controls.Widgets.Fader.createFader(
                        ci, VIEW_TYPE, viewSuffix, channelIndex)));

    return result;
  }

  // =================== OUTPUT BUS ===================

  private List<ViewControl> buildBusDetail(
      Context context, CanonicalRegistry registry, String suffix) {

    List<ViewControl> result = new ArrayList<>();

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
      case "stereo":
        prefix = "kStereo";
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
      default:
        prefix = null;
        break;
    }

    if (prefix == null) return result;

    String viewSuffix = suffix != null ? suffix : contextId;

    // Gather all instances via context filters (same approach as MixAuxBusViewBuilder)
    List<ControlInstance> all = new ArrayList<>();
    for (ContextFilter filter : context.getFilters()) {
      all.addAll(registry.getInstancesForFilter(filter));
    }

    // --- Bus Fader ---
    ControlInstance fader = findInstance(all, prefix + "Fader", "kFader");
    if (contextId.startsWith("stereo.")) {
      fader = findInstance(all, "kStereoFader", "kFader");
    }
    if (fader != null) {
      result.add(MidiControl.Controls.Widgets.Fader.createBusFader(fader, VIEW_TYPE, viewSuffix));
    }

    addChannelOn(result, all, family, prefix, viewSuffix);

    // --- Pan / Balance ---
    ControlInstance pan = findFirst(all, prefix + "Pan", "kPan", prefix + "Balance", "kBalance");
    if (pan != null) {
      result.add(MidiControl.Controls.Widgets.Pan.createBusPan(pan, VIEW_TYPE, viewSuffix));
    }

    MidiControl.Controls.Widgets.Dynamics.addBlock(
        result, all, prefix + "Dynamics", prefix + "Comp", 2, VIEW_TYPE, viewSuffix);

    // --- EQ (4 bands x G/F/Q) ---
    addBusEqControls(result, all, prefix, viewSuffix);

    addMuteGroups(result, all, prefix + "Group", prefix + "OutGroup", viewSuffix);

    return result;
  }

  private void addChannelOn(
      List<ViewControl> result,
      List<ControlInstance> controls,
      String family,
      String prefix,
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
              channelOn, VIEW_TYPE, viewSuffix));
    }
  }

  private void addSendToggle(
      List<ViewControl> result,
      List<ControlInstance> all,
      String group,
      String subcontrol,
      String label,
      String role,
      int send,
      String viewSuffix) {
    ControlInstance instance = findInstance(all, group, subcontrol);
    if (instance != null) {
      result.add(
          createControl(
              instance,
              role + "_" + send,
              "input.send",
              label,
              ControlType.TOGGLE,
              viewSuffix,
              role,
              send));
    }
  }

  private void addMuteGroups(
      List<ViewControl> result,
      List<ControlInstance> all,
      String firstGroup,
      String secondGroup,
      String viewSuffix) {
    all.stream()
        .filter(ci -> firstGroup.equals(ci.getGroup()) || secondGroup.equals(ci.getGroup()))
        .filter(ci -> MUTE_GROUP_PATTERN.matcher(ci.getSubcontrol()).matches())
        .sorted(
            Comparator.comparingInt(
                ci -> extractPatternIndex(MUTE_GROUP_PATTERN, ci.getSubcontrol())))
        .forEach(
            ci -> {
              int group = extractPatternIndex(MUTE_GROUP_PATTERN, ci.getSubcontrol());
              result.add(
                  createControl(
                      ci,
                      "MUTE_GROUP_" + group,
                      "channel.mute-groups",
                      "Mute " + group,
                      ControlType.TOGGLE,
                      viewSuffix,
                      "MUTE_GROUP_ASSIGN",
                      null));
            });
  }

  private int extractPatternIndex(Pattern pattern, String value) {
    Matcher matcher = pattern.matcher(value);
    return matcher.matches() ? Integer.parseInt(matcher.group(1)) : Integer.MAX_VALUE;
  }

  // =================== EQ HELPERS ===================

  private void addInputEqControls(
      List<ViewControl> result, CanonicalRegistry registry, int channelIndex, String viewSuffix) {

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
                  control, bandNumber, parameter, VIEW_TYPE, viewSuffix));
        }
      }
    }

    ControlInstance hpf = registry.find(channelIndex, "kInputEQ", "kEQHPFOn");
    if (hpf == null) {
      hpf = registry.find(channelIndex, "kInputHPF", "kEQHPFOn");
    }
    if (hpf != null) {
      result.add(
          createControl(
              hpf,
              "HIGHPASS_ON",
              "input.hpf",
              "HPF",
              ControlType.TOGGLE,
              viewSuffix,
              "INPUT_HPFON",
              null));
    }

    ControlInstance hpfFrequency = registry.find(channelIndex, "kInputHPF", "kEQHPFFreq");
    if (hpfFrequency != null) {
      result.add(
          createControl(
              hpfFrequency,
              "HIGHPASS_FREQ",
              "input.hpf",
              "HPF Frequency",
              ControlType.KNOB,
              viewSuffix,
              "INPUT_HPFFREQ",
              null));
    }

    ControlInstance lpf = registry.find(channelIndex, "kInputEQ", "kEQLPFOn");
    if (lpf != null) {
      result.add(
          createControl(
              lpf,
              "LOWPASS_ON",
              "input.lpf",
              "LPF",
              ControlType.TOGGLE,
              viewSuffix,
              "INPUT_LPF",
              null));
    }

    addEqEnableControl(
        result,
        registry,
        channelIndex,
        viewSuffix,
        "kEQ1HPFOn",
        "EQ1_HPF_ON",
        "Low Shelf",
        "INPUT_EQ1_HPF_ON");
    addEqShapeControl(
        result,
        registry,
        channelIndex,
        viewSuffix,
        "kEQ4Type",
        "EQ4_TYPE",
        "Shape",
        "INPUT_EQ4_TYPE");
    addEqEnableControl(
        result,
        registry,
        channelIndex,
        viewSuffix,
        "kEQ4LPFOn",
        "EQ4_LPF_ON",
        "Shape",
        "INPUT_EQ4_LPF_ON");
  }

  private void addEqShapeControl(
      List<ViewControl> result,
      CanonicalRegistry registry,
      int channelIndex,
      String viewSuffix,
      String subcontrol,
      String logicId,
      String label,
      String role) {

    ControlInstance control = registry.find(channelIndex, "kInputEQ", subcontrol);
    if (control == null) {
      return;
    }

    ViewControl shape =
        createControl(
            control, logicId, "input.eq", label, ControlType.TOGGLE, viewSuffix, role, null);
    result.add(shape);
  }

  private void addEqEnableControl(
      List<ViewControl> result,
      CanonicalRegistry registry,
      int channelIndex,
      String viewSuffix,
      String subcontrol,
      String logicId,
      String label,
      String role) {

    ControlInstance control = registry.find(channelIndex, "kInputEQ", subcontrol);
    if (control == null) {
      return;
    }

    result.add(
        createControl(
            control, logicId, "input.eq", label, ControlType.TOGGLE, viewSuffix, role, null));
  }

  private void addBusEqControls(
      List<ViewControl> result, List<ControlInstance> controls, String prefix, String viewSuffix) {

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
                  control, bandNumber, parameter, VIEW_TYPE, viewSuffix));
        }
      }
    }
  }

  // =================== UTILITY ===================

  private ControlInstance findFirstInGroup(List<ControlInstance> all, String group) {
    return all.stream().filter(ci -> group.equals(ci.getGroup())).findFirst().orElse(null);
  }

  private List<ChannelSource> directOutLocationOptions(ControlInstance location) {
    String[] labels = {"Pre HPF", "Pre Att", "Post Fader", "Post On"};
    List<ChannelSource> options = new ArrayList<>();
    for (int value = location.getMin();
        value <= location.getMax() && value < labels.length;
        value++) {
      ChannelSource option = new ChannelSource();
      option.source = value;
      option.name = labels[value];
      options.add(option);
    }
    return options;
  }

  private ViewControl createControl(
      ControlInstance ci,
      String logicId,
      String uiGroup,
      String label,
      ControlType type,
      String viewSuffix,
      String role,
      Integer sendIndex) {

    return new ViewControl(
        logicId,
        uiGroup,
        label,
        type,
        0,
        ci.getMin(),
        ci.getMax(),
        ci.getValue(),
        ci.getSysex().getDefault_value(),
        ci.getGroup(),
        ci.getSubcontrol(),
        ci.getInstanceIndex(),
        VIEW_TYPE,
        viewSuffix,
        role,
        sendIndex,
        ci.getInstanceIndex());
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
    if (result != null) return result;
    return findInstance(instances, group2, sub2);
  }

  private boolean isSendLevel(String sub) {
    return SEND_PATTERN.matcher(sub).matches();
  }

  private int extractSendIndex(String sub) {
    Matcher m = SEND_PATTERN.matcher(sub);
    if (m.matches()) {
      return Integer.parseInt(m.group(2));
    }
    return Integer.MAX_VALUE;
  }
}
