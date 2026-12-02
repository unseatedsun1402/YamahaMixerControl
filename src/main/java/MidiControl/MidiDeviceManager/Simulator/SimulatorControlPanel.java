package MidiControl.MidiDeviceManager.Simulator;

import java.util.logging.Logger;

/**
 * Control panel for MIDI device simulator testing modes.
 *
 * <p>Usage: SimulatorControlPanel.setM7clMode(SimulationMode.OPERATOR_ACTIONS);
 * SimulatorControlPanel.setO1v96iMode(SimulationMode.REHYDRATION_PERFORMANCE_TEST);
 *
 * <p>This allows testing various system behaviors: - METERS_ONLY: Normal meter stream updates -
 * OPERATOR_ACTIONS: Simulates realistic operator fader/control movement -
 * REHYDRATION_PERFORMANCE_TEST: Blasts rehydration requests to stress-test sync
 */
public class SimulatorControlPanel {
  private static final Logger logger = Logger.getLogger(SimulatorControlPanel.class.getName());

  public static void setM7clMode(M7CLSimulatorMidiDevice.SimulationMode mode) {
    logger.info("Setting M7CL simulator to mode: " + mode);
    M7CLSimulatorMidiDevice.setSimulationMode(mode);
  }

  public static void setO1v96iMode(O1V96iSimulatorMidiDevice.SimulationMode mode) {
    logger.info("Setting 01V96i simulator to mode: " + mode);
    O1V96iSimulatorMidiDevice.setSimulationMode(mode);
  }
}
