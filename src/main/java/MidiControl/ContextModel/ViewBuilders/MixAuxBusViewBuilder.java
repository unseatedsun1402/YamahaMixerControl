package MidiControl.ContextModel.ViewBuilders;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import MidiControl.ContextModel.Context;
import MidiControl.ContextModel.ContextFilter;
import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.ViewBuilder;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;

public class MixAuxBusViewBuilder implements ViewBuilder {
    private static Logger logger = Logger.getLogger(MixAuxBusViewBuilder.class.getName());

    public MixAuxBusViewBuilder() {}

    @Override
    public List<ViewControl> build(
            Context context,
            CanonicalRegistry registry,
            String suffix) {

        List<ViewControl> result =
                new ArrayList<>();

        if (!supports(context)) {
            return result;
        }

        String contextId =
                context.getId();

        String family =
                contextId.split("\\.")[0];

        String prefix =
                switch (family) {
                    case "mix" -> "kMix";
                    case "aux" -> "kAUX";
                    case "bus" -> "kBus";
                    case "matrix" -> "kMatrix";
                    case "mono" -> "kStereo";
                    case "stereo" -> "kStereo";
                    case "edit" -> "kInput";
                    default -> null;
                };

                
        logger.fine("Building " + contextId);


        if (prefix == null) {
            return result;
        }

        String viewType =
                "mix-bus-view";

        String viewSuffix =suffix != null? suffix: contextId;
        
        
        List<ControlInstance> all = new ArrayList<>();

        for (ContextFilter filter : context.getFilters()) {
                all.addAll(registry.getInstancesForFilter(filter));
        }


        ControlInstance fader =findInstance(all,prefix + "Fader","kFader");
        
        if (context.getId().startsWith("stereo.")) {
        fader = findInstance(
                all,
                "kStereoFader",
                "kFader");
        }

        if (fader != null) {
            result.add(
                    MidiControl.Controls.Widgets.Fader.createBusFader(fader,viewType,viewSuffix));
        }

        addChannelOn(result, all, family, prefix, viewType, viewSuffix);

        ControlInstance pan =
            findFirst(
                all,
                prefix + "Pan", "kPan",
                prefix + "Balance", "kBalance");

        if (pan != null) {
            result.add(MidiControl.Controls.Widgets.Pan.createBusPan(
                    pan, viewType, viewSuffix));
        }

        addDynamicsControls(result, all, prefix, viewType, viewSuffix);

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
                    channelOn, viewType, viewSuffix));
        }
    }

    private void addDynamicsControls(
            List<ViewControl> result,
            List<ControlInstance> controls,
            String prefix,
            String viewType,
            String viewSuffix) {

        addDynamicsControl(
                result, controls, prefix,
                "kCompOn", "kDynaOn",
                "DYN2_ON", "DYN2 On", ControlType.TOGGLE,
                "DYNAMICS2_ON", viewType, viewSuffix);
        addDynamicsControl(
                result, controls, prefix,
                "kCompRatio", "kDynaRatio",
                "DYN2_RATIO", "DYN2 Ratio", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_RATIO", viewType, viewSuffix);
        addDynamicsControl(
                result, controls, prefix,
                "kCompThreshold", "kDynaThreshold",
                "DYN2_THRESHOLD", "Threshold", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_THRESHOLD", viewType, viewSuffix);
        addDynamicsControl(
                result, controls, prefix,
                "kCompAttack", "kDynaAttack",
                "DYN2_ATTACK", "Attack", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_ATTACK", viewType, viewSuffix);
        addDynamicsControl(
                result, controls, prefix,
                "kCompRelease", "kDynaRelease",
                "DYN2_RELEASE", "Release", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_RELEASE", viewType, viewSuffix);
        addDynamicsControl(
                result, controls, prefix,
                "kCompGain", "kDynaGain",
                "DYN2_GAIN", "Makeup Gain", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_GAIN", viewType, viewSuffix);
        addDynamicsControl(
                result, controls, prefix,
                "kCompKnee", "kDynaKnee",
                "DYN2_KNEE", "Knee", ControlType.SLIDER_HORIZONTAL,
                "DYNAMICS2_KNEE", viewType, viewSuffix);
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
            String viewType,
            String viewSuffix) {

        ControlInstance control = findFirst(
                controls,
                prefix + "Comp", compSubcontrol,
                prefix + "Dynamics", dynamicsSubcontrol);

        if (control != null) {
            ViewControl output = switch (logicalId) {
                case "DYN2_ON" -> MidiControl.Controls.Widgets.Dynamics.createOn(
                        control, viewType, viewSuffix);
                case "DYN2_RATIO" -> MidiControl.Controls.Widgets.Dynamics.createRatio(
                        control, viewType, viewSuffix);
                case "DYN2_THRESHOLD" -> MidiControl.Controls.Widgets.Dynamics.createThreshold(
                        control, viewType, viewSuffix);
                case "DYN2_ATTACK" -> MidiControl.Controls.Widgets.Dynamics.createAttack(
                        control, viewType, viewSuffix);
                case "DYN2_RELEASE" -> MidiControl.Controls.Widgets.Dynamics.createRelease(
                        control, viewType, viewSuffix);
                case "DYN2_GAIN" -> MidiControl.Controls.Widgets.Dynamics.createGain(
                        control, viewType, viewSuffix);
                case "DYN2_KNEE" -> MidiControl.Controls.Widgets.Dynamics.createKnee(
                        control, viewType, viewSuffix);
                default -> null;
            };
            if (output != null) {
                result.add(output);
            }
        }
    }

    private void addEqControls(
		List<ViewControl> result,
		List<ControlInstance> controls,
		String prefix,
		String viewType,
		String viewSuffix
    ) {
        String[] legacyBandNames = {"kEQLow", "kEQLowMid", "kEQHiMid", "kEQHi"};

        for (int band = 0; band < legacyBandNames.length; band++) {
            int bandNumber = band + 1;
            String canonicalPrefix = "kEQ" + bandNumber;
            String legacyPrefix = legacyBandNames[band];

            for (char parameter : new char[] {'G', 'F', 'Q'}) {
                ControlInstance control = findFirst(
					controls,
					prefix + "EQ",
					canonicalPrefix + parameter,
					"kAUXEQ",
					legacyPrefix + parameter);

                if (control != null) {
                    result.add(MidiControl.Controls.Widgets.EQ.createEqBandControl(
						control,
						bandNumber,
						parameter,
						viewType,
						viewSuffix));
                }
            }
        }
    }

    private ControlInstance findInstance(
        List<ControlInstance> instances,
        String group,
        String subcontrol) {

        return instances.stream()
                .filter(ci -> group.equals(ci.getGroup()) && subcontrol.equals(ci.getSubcontrol()))
                .findFirst()
                .orElse(null);
        }

        private ControlInstance findFirst(
			List<ControlInstance> instances,
			String group1,
			String sub1,
			String group2,
			String sub2) {

                ControlInstance result = findInstance(instances,	group1, sub1);

                if (result != null) {return result;}

                return findInstance(instances,group2,sub2);
        }
}
