package MidiControl.ContextModel.ViewBuilders;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import MidiControl.ContextModel.Context;
import MidiControl.ContextModel.ContextFilter;
import MidiControl.ContextModel.ChannelMapLoader;
import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.ViewBuilder;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;

/**
 * Channel Detail ViewBuilder
 *
 * Produces a comprehensive single-channel editing view by combining the control
 * sets from {@link InputChannelStripViewBuilder} (all sends + fader),
 * {@link InputChannelSendsOnFaderViewBuilder} (on, pan, EQ, dynamics), and
 * {@link MixAuxBusViewBuilder} (bus fader, pan, comp, EQ) — plus additional
 * per-channel controls (mute, pair, attenuation) that the existing builders
 * omit.
 *
 * <p>For input channels ({@code channel.N}):
 * <ul>
 *   <li>CHANNEL_ON toggle</li>
 *   <li>MUTE toggle</li>
 *   <li>PAIR toggle</li>
 *   <li>PAN horizontal slider</li>
 *   <li>ATTENUATION knob and input patch selector</li>
 *   <li>EQ — 4 bands x G/F/Q</li>
 *   <li>GATE / DYNAMICS1 toggle</li>
 *   <li>COMPRESSOR / DYNAMICS2 — on toggle, ratio, threshold</li>
 *   <li>Mix/aux send levels, on and pre/post controls, and bus assignments</li>
 *   <li>Mute-group assignments</li>
 *   <li>FADER</li>
 * </ul>
 *
 * <p>For output buses ({@code mix.N}, {@code aux.N}, {@code stereo.0}):
 * <ul>
 *   <li>BUS_FADER</li>
 *   <li>PAN</li>
 *   <li>COMPRESSOR — on toggle, ratio, threshold</li>
 *   <li>EQ — 4 bands x G/F/Q</li>
 *   <li>Mute-group assignments</li>
 * </ul>
 *
 * <p>Registered under the key {@code "channel-detail-view"} in
 * {@link MidiControl.Server.MidiServer}. The frontend requests this view via
 * {@code ws.requestUiModel(contextId, "channel-detail-view")}.
 */
public class ChannelDetailViewBuilder implements ViewBuilder {

    private static final Logger logger =
            Logger.getLogger(ChannelDetailViewBuilder.class.getName());

    private static final Pattern SEND_PATTERN =
            Pattern.compile("^k(Mix|AUX)(\\d+)Level$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MUTE_GROUP_PATTERN =
            Pattern.compile("^k(?:MuteAssign|InGroupMute|BusGroupMute)(\\d+)$");
    private static final Pattern BUS_ROUTING_PATTERN =
            Pattern.compile("^kRoutingBus(\\d+)$");

    private static final String VIEW_TYPE = "channel-detail-view";

    public ChannelDetailViewBuilder() {}

    @Override
    public List<ViewControl> build(Context context,
                                    CanonicalRegistry registry,
                                    String suffix) {

        String contextId = context.getId();
        String family = contextId.contains(".")
                ? contextId.split("\\.")[0]
                : "";

        return switch (family) {
            case "channel" -> buildInputChannelDetail(context, registry, suffix);
            case "mix", "aux", "stereo", "bus", "matrix", "mono" ->
                    buildBusDetail(context, registry, suffix);
            default -> {
                logger.warning("ChannelDetailViewBuilder: unsupported context: " + contextId);
                yield new ArrayList<>();
            }
        };
    }

    // =================== INPUT CHANNEL ===================

    private List<ViewControl> buildInputChannelDetail(
            Context context,
            CanonicalRegistry registry,
            String suffix) {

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
            result.add(MidiControl.Controls.Widgets.ChannelOn.createChannelOn(
                    channelOn, VIEW_TYPE, viewSuffix, channelIndex));
        }

        // --- Mute ---
        ControlInstance mute = findInstance(all, "kInputMute", "kMute");
        if (mute != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    mute, "MUTE", "channel.mute", "Mute",
                    ControlType.TOGGLE, VIEW_TYPE, viewSuffix,
                    "INPUT_MUTE", null));
        }

        ControlInstance solo = findFirst(all,
                "kSetupCueInput", "kCueOn",
                "kSetupSoloChOn", "kSoloChOn");
        if (solo != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    solo, "SOLO", "channel.solo", "Solo / Cue",
                    ControlType.TOGGLE, VIEW_TYPE, viewSuffix, "INPUT_SOLO", null));
        }

        // --- Pair ---
        ControlInstance pair = findFirstInGroup(all, "kInputPair");
        if (pair != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    pair, "PAIR", "channel.pair", "Pair",
                    ControlType.TOGGLE, VIEW_TYPE, viewSuffix,
                    "INPUT_PAIR", null));
        }

        // --- Pan ---
        ControlInstance pan = registry.find(channelIndex, "kInputPan", "kChannelPan");
        if (pan == null) {
            pan = registry.find(channelIndex, "kInputChannelPan", "kChannelPan");
        }
        if (pan != null) {
            result.add(MidiControl.Controls.Widgets.Pan.createPan(
                    pan, VIEW_TYPE, viewSuffix, channelIndex));
        }

        // --- Attenuation ---
        ControlInstance ha = findInstance(all, "kInputAttenuator", "kAtt");
        if (ha != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    ha, "ATTENUATION", "input.patch", "Attenuation",
                    ControlType.KNOB, VIEW_TYPE, viewSuffix,
                    "INPUT_ATTENUATION", null));
        }

        ControlInstance inputPatch = findFirst(all,
                "kChannelInput", "kChannelIn",
                "kPatchInInput", "kPatchIn");
        if (inputPatch != null) {
            ViewControl patch = createControl(inputPatch, "INPUT_PATCH", "input.patch",
                    "Input source", ControlType.SELECT, viewSuffix, "INPUT_PATCH", null);
            patch.options = ChannelMapLoader.loadSources(registry.getDeskType());
            result.add(patch);
        }

        ControlInstance haGain = registry.find(channelIndex, "kInputHA", "kHAGain");
        if (haGain != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    haGain, "HA_GAIN", "input.patch", "HA Gain",
                    ControlType.KNOB, VIEW_TYPE, viewSuffix,
                    "INPUT_HA_GAIN", null));
        }

        ControlInstance phantom = registry.find(channelIndex, "kInputHA", "kHAPhantom");
        if (phantom != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    phantom, "HA_PHANTOM", "input.patch", "48V",
                    ControlType.TOGGLE, VIEW_TYPE, viewSuffix,
                    "INPUT_HA_PHANTOM", null));
        }

        ControlInstance phase = findInstance(all, "kInputPhase", "kPhase");
        if (phase != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    phase, "HA_PHASE", "input.patch", "Phase",
                    ControlType.TOGGLE, VIEW_TYPE, viewSuffix,
                    "INPUT_PHASE", null));
        }

        addMuteGroups(result, all, "kInputMute", "kInputGroup", viewSuffix);

        // --- EQ (4 bands x G/F/Q) ---
        addInputEqControls(result, registry, channelIndex, viewSuffix);

        // --- Gate / Dynamics 1 ---
        ControlInstance gate = registry.find(channelIndex, "kInputDynamics1", "kDynaOn");
        if (gate == null) {
            gate = registry.find(channelIndex, "kInputGate", "kGateOn");
        }
        if (gate != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    gate, "GATE_ON", "input.dynamics", "Gate",
                    ControlType.TOGGLE, VIEW_TYPE, viewSuffix,
                    "DYNAMICS1_ON", null));
        }

        ControlInstance gateThreshold =
                registry.find(channelIndex, "kInputDynamics1", "kDynaThreshold");
        if (gateThreshold == null) {
            gateThreshold = registry.find(channelIndex, "kInputGate", "kGateThreshold");
        }
        if (gateThreshold != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    gateThreshold, "GATE_THRESHOLD", "input.dynamics", "Gate Threshold",
                    ControlType.SLIDER_HORIZONTAL, VIEW_TYPE, viewSuffix,
                    "DYNAMICS1_THRESHOLD", null));
        }

        // --- Compressor / Dynamics 2 ---
        ControlInstance compOn = registry.find(channelIndex, "kInputDynamics2", "kDynaOn");
        if (compOn == null) {
            compOn = registry.find(channelIndex, "kInputComp", "kCompOn");
        }
        if (compOn != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    compOn, "COMP_ON", "input.dynamics", "Comp",
                    ControlType.TOGGLE, VIEW_TYPE, viewSuffix,
                    "DYNAMICS2_ON", null));
        }

        ControlInstance compRatio = registry.find(channelIndex, "kInputDynamics2", "kDynaRatio");
        if (compRatio == null) {
            compRatio = registry.find(channelIndex, "kInputComp", "kCompRatio");
        }
        if (compRatio != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    compRatio, "COMP_RATIO", "input.dynamics", "Ratio",
                    ControlType.SLIDER_HORIZONTAL, VIEW_TYPE, viewSuffix,
                    "DYNAMICS2_RATIO", null));
        }

        ControlInstance compThresh = registry.find(channelIndex, "kInputDynamics2", "kDynaThreshold");
        if (compThresh == null) {
            compThresh = registry.find(channelIndex, "kInputComp", "kCompThreshold");
        }
        if (compThresh != null) {
            result.add(MidiControl.Controls.Widgets.Generic.createGenericControl(
                    compThresh, "COMP_THRESHOLD", "input.dynamics", "Threshold",
                    ControlType.SLIDER_HORIZONTAL, VIEW_TYPE, viewSuffix,
                    "DYNAMICS2_THRESHOLD", null));
        }

        // --- All Send Mix knobs (sorted by bus index) ---
        all.stream()
                .filter(ci -> "kInputToMix".equals(ci.getGroup())
                        || "kInputAUX".equals(ci.getGroup()))
                .filter(ci -> isSendLevel(ci.getSubcontrol()))
                .sorted(Comparator.comparingInt(ci -> extractSendIndex(ci.getSubcontrol())))
                .forEach(ci -> {
                    int send = extractSendIndex(ci.getSubcontrol());
                    String familyName = "kInputAUX".equals(ci.getGroup()) ? "Aux" : "Mix";
                    String subPrefix = "k" + ("Aux".equals(familyName) ? "AUX" : "Mix") + send;
                    ViewControl level = MidiControl.Controls.Widgets.SendMix.createSendMix(
                            ci, VIEW_TYPE, viewSuffix, channelIndex);
                    level.label = familyName + " " + send;
                    result.add(level);
                    addSendToggle(result, all, ci.getGroup(), subPrefix + "On",
                            "On", "INPUT_SEND_ON", send, viewSuffix);
                    addSendToggle(result, all, ci.getGroup(),
                            subPrefix + ("Aux".equals(familyName) ? "Pre" : "Pos"),
                            "Pre/Post", "INPUT_SEND_PRE", send, viewSuffix);
                    if ("Mix".equals(familyName)) {
                        all.stream()
                                .filter(type -> "kMixBusType".equals(type.getGroup())
                                        && "kBusType".equals(type.getSubcontrol())
                                        && type.getInstanceIndex() == send - 1)
                                .findFirst()
                                .ifPresent(type -> result.add(createControl(type,
                                        "SEND_TYPE_" + send, "input.send", "Mix type",
                                        ControlType.DATA, viewSuffix, "INPUT_SEND_TYPE", send)));
                    }
                });

        all.stream()
                .filter(ci -> "kInputRouting".equals(ci.getGroup()))
                .filter(ci -> BUS_ROUTING_PATTERN.matcher(ci.getSubcontrol()).matches())
                .sorted(Comparator.comparingInt(ci -> extractPatternIndex(
                        BUS_ROUTING_PATTERN, ci.getSubcontrol())))
                .forEach(ci -> {
                    int bus = extractPatternIndex(BUS_ROUTING_PATTERN, ci.getSubcontrol());
                    result.add(createControl(ci, "BUS_ROUTE_" + bus, "input.bus-routing",
                            "Bus " + bus, ControlType.TOGGLE, viewSuffix, "INPUT_BUS_ROUTE", bus));
                });

        // --- Fader ---
        all.stream()
                .filter(ci -> "kInputFader".equals(ci.getGroup()))
                .filter(ci -> "kFader".equals(ci.getSubcontrol()))
                .findFirst()
                .ifPresent(ci -> result.add(
                        MidiControl.Controls.Widgets.Fader.createFader(
                                ci, VIEW_TYPE, viewSuffix, channelIndex)));

        return result;
    }

    // =================== OUTPUT BUS ===================

    private List<ViewControl> buildBusDetail(
            Context context,
            CanonicalRegistry registry,
            String suffix) {

        List<ViewControl> result = new ArrayList<>();

        String contextId = context.getId();
        String family = contextId.split("\\.")[0];

        String prefix = switch (family) {
            case "mix"    -> "kMix";
            case "aux"    -> "kAUX";
            case "stereo" -> "kStereo";
            case "bus"    -> "kBus";
            case "matrix" -> "kMatrix";
            case "mono"   -> "kStereo";
            default       -> null;
        };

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
            result.add(MidiControl.Controls.Widgets.Fader.createBusFader(
                    fader, VIEW_TYPE, viewSuffix));
        }

        addChannelOn(result, all, family, prefix, viewSuffix);

        // --- Pan / Balance ---
        ControlInstance pan = findFirst(all,
                prefix + "Pan", "kPan",
                prefix + "Balance", "kBalance");
        if (pan != null) {
            result.add(MidiControl.Controls.Widgets.Pan.createBusPan(
                    pan, VIEW_TYPE, viewSuffix));
        }

        // --- Compressor / Dynamics 2 ---
        addDynamicsControls(result, all, prefix, viewSuffix);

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

        ControlInstance channelOn = switch (family) {
            case "mix" -> findInstance(controls, "kMixOn", "kChannelOn");
            case "matrix" -> findInstance(controls, "kMatrixOn", "kChannelOn");
            case "aux" -> findFirst(
                    controls,
                    "kAUXChannelOn", "kChannelOn",
                    "kAUXOn", "kChannelOn");
            case "bus" -> findFirst(
                    controls,
                    "kBusChannelOn", "kChannelOn",
                    "kBusOn", "kChannelOn");
            case "stereo" -> findFirst(
                    controls,
                    "kStereoOn", "kChannelOn",
                    "kStereoChannelOn", "kChannelOn");
            case "mono" -> findInstance(controls, "kStereoOn", "kChannelOn");
            default -> findInstance(controls, prefix + "On", "kChannelOn");
        };

        if (channelOn != null) {
            result.add(MidiControl.Controls.Widgets.ChannelOn.createBusChannelOn(
                    channelOn, VIEW_TYPE, viewSuffix));
        }
    }

    private void addDynamicsControls(
            List<ViewControl> result,
            List<ControlInstance> controls,
            String prefix,
            String viewSuffix) {

        addDynamicsControl(result, controls, prefix,
                "kCompOn", "kDynaOn",
                "DYN2_ON", "DYN2 On", ControlType.TOGGLE,
                "DYNAMICS2_ON", viewSuffix);
        addDynamicsControl(result, controls, prefix,
                "kCompRatio", "kDynaRatio",
                "DYN2_RATIO", "DYN2 Ratio", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_RATIO", viewSuffix);
        addDynamicsControl(result, controls, prefix,
                "kCompThreshold", "kDynaThreshold",
                "DYN2_THRESHOLD", "Threshold", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_THRESHOLD", viewSuffix);
        addDynamicsControl(result, controls, prefix,
                "kCompAttack", "kDynaAttack",
                "DYN2_ATTACK", "Attack", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_ATTACK", viewSuffix);
        addDynamicsControl(result, controls, prefix,
                "kCompRelease", "kDynaRelease",
                "DYN2_RELEASE", "Release", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_RELEASE", viewSuffix);
        addDynamicsControl(result, controls, prefix,
                "kCompGain", "kDynaGain",
                "DYN2_GAIN", "Makeup Gain", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_GAIN", viewSuffix);
        addDynamicsControl(result, controls, prefix,
                "kCompKnee", "kDynaKnee",
                "DYN2_KNEE", "Knee", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_KNEE", viewSuffix);
    }

    private void addDynamicsControl(
            List<ViewControl> result,
            List<ControlInstance> controls,
            String prefix,
            String compSubcontrol,
            String dynamicsSubcontrol,
            String logicalId,
            String label,
            ControlType type,
            String role,
            String viewSuffix) {

        ControlInstance control = findFirst(
                controls,
                prefix + "Comp", compSubcontrol,
                prefix + "Dynamics", dynamicsSubcontrol);

        if (control != null) {
            ViewControl output = switch (logicalId) {
                case "DYN2_ON" -> MidiControl.Controls.Widgets.Dynamics.createOn(
                        control, VIEW_TYPE, viewSuffix);
                case "DYN2_RATIO" -> MidiControl.Controls.Widgets.Dynamics.createRatio(
                        control, VIEW_TYPE, viewSuffix);
                case "DYN2_THRESHOLD" -> MidiControl.Controls.Widgets.Dynamics.createThreshold(
                        control, VIEW_TYPE, viewSuffix);
                case "DYN2_ATTACK" -> MidiControl.Controls.Widgets.Dynamics.createAttack(
                        control, VIEW_TYPE, viewSuffix);
                case "DYN2_RELEASE" -> MidiControl.Controls.Widgets.Dynamics.createRelease(
                        control, VIEW_TYPE, viewSuffix);
                case "DYN2_GAIN" -> MidiControl.Controls.Widgets.Dynamics.createGain(
                        control, VIEW_TYPE, viewSuffix);
                case "DYN2_KNEE" -> MidiControl.Controls.Widgets.Dynamics.createKnee(
                        control, VIEW_TYPE, viewSuffix);
                default -> null;
            };
            if (output != null) {
                result.add(output);
            }
        }
    }

    private void addSendToggle(List<ViewControl> result, List<ControlInstance> all,
            String group, String subcontrol, String label, String role, int send,
            String viewSuffix) {
        ControlInstance instance = findInstance(all, group, subcontrol);
        if (instance != null) {
            result.add(createControl(instance, role + "_" + send, "input.send", label,
                    ControlType.TOGGLE, viewSuffix, role, send));
        }
    }

    private void addMuteGroups(List<ViewControl> result, List<ControlInstance> all,
            String firstGroup, String secondGroup, String viewSuffix) {
        all.stream()
                .filter(ci -> firstGroup.equals(ci.getGroup()) || secondGroup.equals(ci.getGroup()))
                .filter(ci -> MUTE_GROUP_PATTERN.matcher(ci.getSubcontrol()).matches())
                .sorted(Comparator.comparingInt(ci -> extractPatternIndex(
                        MUTE_GROUP_PATTERN, ci.getSubcontrol())))
                .forEach(ci -> {
                    int group = extractPatternIndex(MUTE_GROUP_PATTERN, ci.getSubcontrol());
                    result.add(createControl(ci, "MUTE_GROUP_" + group, "channel.mute-groups",
                            "Mute " + group, ControlType.TOGGLE, viewSuffix,
                            "MUTE_GROUP_ASSIGN", null));
                });
    }

    private int extractPatternIndex(Pattern pattern, String value) {
        Matcher matcher = pattern.matcher(value);
        return matcher.matches() ? Integer.parseInt(matcher.group(1)) : Integer.MAX_VALUE;
    }

    // =================== EQ HELPERS ===================

    private void addInputEqControls(
            List<ViewControl> result,
            CanonicalRegistry registry,
            int channelIndex,
            String viewSuffix) {

        String[] legacyBandNames = {"kEQLow", "kEQLowMid", "kEQHiMid", "kEQHi"};

        for (int band = 0; band < legacyBandNames.length; band++) {
            int bandNumber = band + 1;
            String canonicalPrefix = "kEQ" + bandNumber;
            String legacyPrefix = legacyBandNames[band];

            for (char parameter : new char[]{'G', 'F', 'Q'}) {
                ControlInstance control = registry.find(
                        channelIndex, "kInputEQ",
                        canonicalPrefix + parameter);

                if (control == null) {
                    control = registry.find(
                            channelIndex, "kInputEQ",
                            legacyPrefix + parameter);
                }

                if (control != null) {
                    result.add(MidiControl.Controls.Widgets.EQ.createEqBandControl(
                            control, bandNumber, parameter,
                            VIEW_TYPE, viewSuffix));
                }
            }
        }

        ControlInstance hpf = registry.find(
                channelIndex, "kInputEQ", "kEQHPFOn");
        if (hpf == null) {
            hpf = registry.find(
                    channelIndex, "kInputHPF", "kEQHPFOn");
        }
        if (hpf != null) {
            result.add(createControl(hpf, "HIGHPASS_ON", "input.hpf",
                    "HPF", ControlType.TOGGLE, viewSuffix,
                    "INPUT_HPFON", null));
        }

        ControlInstance hpfFrequency = registry.find(
                channelIndex, "kInputHPF", "kEQHPFFreq");
        if (hpfFrequency != null) {
            result.add(createControl(hpfFrequency, "HIGHPASS_FREQ", "input.hpf",
                    "HPF Frequency", ControlType.KNOB, viewSuffix,
                    "INPUT_HPFFREQ", null));
        }

        ControlInstance lpf = registry.find(
                channelIndex, "kInputEQ", "kEQLPFOn");
        if (lpf != null) {
            result.add(createControl(lpf, "LOWPASS_ON", "input.lpf",
                    "LPF", ControlType.TOGGLE, viewSuffix,
                    "INPUT_LPF", null));
        }

        addEqEnableControl(result, registry, channelIndex, viewSuffix,
                "kEQ1HPFOn", "EQ1_HPF_ON", "Low Shelf",
                "INPUT_EQ1_HPF_ON");
        addEqShapeControl(result, registry, channelIndex, viewSuffix,
                "kEQ4Type", "EQ4_TYPE", "Shape",
                "INPUT_EQ4_TYPE");
        addEqEnableControl(result, registry, channelIndex, viewSuffix,
                "kEQ4LPFOn", "EQ4_LPF_ON", "Shape",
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

        ControlInstance control = registry.find(
                channelIndex, "kInputEQ", subcontrol);
        if (control == null) {
            return;
        }

        ViewControl shape = createControl(
                control, logicId, "input.eq", label,
                ControlType.TOGGLE, viewSuffix, role, null);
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

        ControlInstance control = registry.find(
                channelIndex, "kInputEQ", subcontrol);
        if (control == null) {
            return;
        }

        result.add(createControl(
                control, logicId, "input.eq", label,
                ControlType.TOGGLE, viewSuffix, role, null));
    }

    private void addBusEqControls(
            List<ViewControl> result,
            List<ControlInstance> controls,
            String prefix,
            String viewSuffix) {

        String[] legacyBandNames = {"kEQLow", "kEQLowMid", "kEQHiMid", "kEQHi"};

        for (int band = 0; band < legacyBandNames.length; band++) {
            int bandNumber = band + 1;
            String canonicalPrefix = "kEQ" + bandNumber;
            String legacyPrefix = legacyBandNames[band];

            for (char parameter : new char[]{'G', 'F', 'Q'}) {
                ControlInstance control = findFirst(
                        controls,
                        prefix + "EQ", canonicalPrefix + parameter,
                        "kAUXEQ", legacyPrefix + parameter);

                if (control != null) {
                    result.add(MidiControl.Controls.Widgets.EQ.createEqBandControl(
                            control, bandNumber, parameter,
                            VIEW_TYPE, viewSuffix));
                }
            }
        }
    }

    // =================== UTILITY ===================

    private ControlInstance findFirstInGroup(List<ControlInstance> all, String group) {
        return all.stream()
                .filter(ci -> group.equals(ci.getGroup()))
                .findFirst()
                .orElse(null);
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
                logicId, uiGroup, label, type, 0,
                ci.getMin(), ci.getMax(),
                ci.getValue(), ci.getSysex().getDefault_value(),
                ci.getGroup(), ci.getSubcontrol(), ci.getInstanceIndex(),
                VIEW_TYPE, viewSuffix, role, sendIndex,
                ci.getInstanceIndex());
    }

    private ControlInstance findInstance(
            List<ControlInstance> instances,
            String group,
            String subcontrol) {

        return instances.stream()
                .filter(ci -> group.equals(ci.getGroup())
                        && subcontrol.equals(ci.getSubcontrol()))
                .findFirst()
                .orElse(null);
    }

    private ControlInstance findFirst(
            List<ControlInstance> instances,
            String group1, String sub1,
            String group2, String sub2) {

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
