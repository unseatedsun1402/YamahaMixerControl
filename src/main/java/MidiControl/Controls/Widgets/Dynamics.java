package MidiControl.Controls.Widgets;

import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.ControlInstance;

public class Dynamics {
  public static ViewControl createOn(ControlInstance ci, String viewType, String viewSuffix) {
    return create(
        ci, "DYN2_ON", "DYN2 On", ControlType.TOGGLE,
        "DYNAMICS2_ON", viewType, viewSuffix);
  }

  public static ViewControl createRatio(ControlInstance ci, String viewType, String viewSuffix) {
    return create(
        ci, "DYN2_RATIO", "DYN2 Ratio", ControlType.SLIDER_HORIZONTAL,
        "DYNAMICS2_RATIO", viewType, viewSuffix);
  }

  public static ViewControl createThreshold(ControlInstance ci, String viewType, String viewSuffix) {
    return create(
        ci, "DYN2_THRESHOLD", "Threshold", ControlType.SLIDER_HORIZONTAL,
        "DYNAMICS2_THRESHOLD", viewType, viewSuffix);
  }

  public static ViewControl createAttack(ControlInstance ci, String viewType, String viewSuffix) {
    return create(
        ci, "DYN2_ATTACK", "Attack", ControlType.SLIDER_HORIZONTAL,
        "DYNAMICS2_ATTACK", viewType, viewSuffix);
  }

  public static ViewControl createRelease(ControlInstance ci, String viewType, String viewSuffix) {
    return create(
        ci, "DYN2_RELEASE", "Release", ControlType.SLIDER_HORIZONTAL,
        "DYNAMICS2_RELEASE", viewType, viewSuffix);
  }

  public static ViewControl createGain(ControlInstance ci, String viewType, String viewSuffix) {
    return create(
        ci, "DYN2_GAIN", "Makeup Gain", ControlType.SLIDER_HORIZONTAL,
        "DYNAMICS2_GAIN", viewType, viewSuffix);
  }

  public static ViewControl createKnee(ControlInstance ci, String viewType, String viewSuffix) {
    return create(
        ci, "DYN2_KNEE", "Knee", ControlType.SLIDER_HORIZONTAL,
        "DYNAMICS2_KNEE", viewType, viewSuffix);
  }

  private static ViewControl create(
      ControlInstance ci,
      String logicalId,
      String label,
      ControlType type,
      String role,
      String viewType,
      String viewSuffix) {
    return new ViewControl(
        logicalId,
        "input.dynamics",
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
        viewType,
        viewSuffix,
        role,
        null,
        ci.getInstanceIndex());
  }
}
