package MidiControl.Controls.Widgets;

import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.ControlInstance;

public class Generic {
  public static ViewControl createGenericControl(
      ControlInstance ci,
      String logicalId,
      String uiGroup,
      String label,
      ControlType type,
      String viewType,
      String viewSuffix,
      String role,
      Integer sendIndex) {
    ViewControl control =
        new ViewControl(
            logicalId,
            uiGroup,
            label,
            type,
            0,
            ci.getMin(),
            ci.getMax(),
            ci.getValue(),
            ci.getDefaultValue(),
            ci.getGroup(),
            ci.getSubcontrol(),
            ci.getInstanceIndex(),
            viewType,
            viewSuffix,
            role,
            sendIndex,
            ci.getInstanceIndex());

    control.unit = ci.getUnit();
    control.unitMin = ci.getUnitMin();
    control.unitMax = ci.getUnitMax();

    if ("INPUT_ATTENUATION".equals(role) && control.unit == null) {
      control.unit = "dB";
      control.unitMin = ci.getMin() / 10.0;
      control.unitMax = ci.getMax() / 10.0;
    } else if ("INPUT_HA_GAIN".equals(role) && control.unit == null) {
      control.unit = "dB";
      control.unitMin = -10.0;
      control.unitMax = 62.0;
    }

    return control;
  }
}
