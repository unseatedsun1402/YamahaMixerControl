package MidiControl.functional;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.MidiDeviceManager.MidiDeviceUtils;
import MidiControl.MidiDeviceManager.Simulator.M7CLSimulatorMidiDevice;
import MidiControl.NrpnUtils.NrpnMappingLoader;
import MidiControl.Server.MidiServer;
import MidiControl.SysexUtils.SysexMapping;
import MidiControl.SysexUtils.SysexMappingLoader;
import MidiControl.SysexUtils.SysexParser;
import MidiControl.UserInterface.Frontend.GuiBroadcastListener;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.Receiver;
import javax.sound.midi.Transmitter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class SimulatorFrontendIntegrationTest {
  @AfterEach
  void resetSimulator() {
    M7CLSimulatorMidiDevice.setSimulationMode(M7CLSimulatorMidiDevice.SimulationMode.METERS_ONLY);
    M7CLSimulatorMidiDevice.resetTransport();
  }

  @Test
  void operatorModeDrivesResolvedControlUpdatesToFrontend() throws Exception {
    List<SysexMapping> mappings =
        SysexMappingLoader.loadMappingsFromResource("MidiControl/m7cl_sysex_mappings.json");
    CanonicalRegistry registry = new CanonicalRegistry(mappings, new SysexParser(mappings));
    registry.attachNrpnMappings(
        NrpnMappingLoader.loadFromResource("MidiControl/nrpn/m7cl_nrpn_mappings.json"));

    LinkedBlockingQueue<String> frontendUpdates = new LinkedBlockingQueue<>();
    MidiServer server = new MidiServer(registry);
    server.setGuiBroadcastListener(
        new GuiBroadcastListener(
            (json, contextId) -> frontendUpdates.offer(json),
            canonicalId -> "integration.context"));

    MidiDevice simulator = MidiDeviceUtils.getDevice(M7CLSimulatorMidiDevice.getSimulatorInfo());
    simulator.open();
    Transmitter transmitter = simulator.getTransmitter();
    transmitter.setReceiver(
        new Receiver() {
          @Override
          public void send(MidiMessage message, long timeStamp) {
            server.addtoinputqueue(message);
          }

          @Override
          public void close() {}
        });

    try {
      M7CLSimulatorMidiDevice.setSimulationMode(
          M7CLSimulatorMidiDevice.SimulationMode.OPERATOR_ACTIONS);

      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      String update = null;
      while (update == null && System.nanoTime() < deadline) {
        server.processIncomingMidiForTest();
        update = frontendUpdates.poll(20, TimeUnit.MILLISECONDS);
      }

      assertNotNull(update, "Mode 2 should produce a frontend control update");
      assertTrue(update.contains("\"canonicalId\""));
      assertTrue(update.contains("\"value\""));
    } finally {
      transmitter.close();
      simulator.close();
    }
  }
}
