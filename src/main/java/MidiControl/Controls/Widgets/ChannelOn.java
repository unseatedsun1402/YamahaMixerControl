package MidiControl.Controls.Widgets;

import MidiControl.ContextModel.ControlType;
import MidiControl.ContextModel.ViewControl;
import MidiControl.Controls.ControlInstance;

public class ChannelOn {
  public static ViewControl createBusChannelOn(
      ControlInstance ci, String viewType, String viewSuffix) {
    return new ViewControl(
        "CHANNEL_ON",
        "bus.on",
        "On",
        ControlType.TOGGLE,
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
        "CHANNEL_ON",
        null,
        ci.getInstanceIndex());
  }

  public static ViewControl createChannelOn(
      ControlInstance ci, String viewType, String viewSuffix, int channelIndex) {
    return new ViewControl(
        "CHANNEL_ON",
        "input.control",
        "On",
        ControlType.TOGGLE,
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
        "INPUT_CHANNEL_ON",
        null,
        channelIndex);
  }

  public static ViewControl createDcaOn(
      ControlInstance ci, String viewType, String viewSuffix, int dcaIndex) {

    return new ViewControl(
        "DCA_MUTE",
        "dca.control",
        "Mute",
        ControlType.TOGGLE,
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
        "DCA_MUTE",
        null,
        dcaIndex);
  }
}
