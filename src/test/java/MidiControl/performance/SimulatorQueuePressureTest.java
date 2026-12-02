package MidiControl.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import MidiControl.MidiDeviceManager.MidiDeviceUtils;
import MidiControl.MidiDeviceManager.MidiSendEngine;
import MidiControl.MidiDeviceManager.ReceiverWrapper;
import MidiControl.MidiDeviceManager.Simulator.M7CLSimulatorMidiDevice;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import javax.sound.midi.MidiDevice;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Tag("stress")
class SimulatorQueuePressureTest {
  @Test
  @Timeout(value = 80, unit = TimeUnit.SECONDS)
  void sustainedSafeRehydrationDoesNotAccumulatePressure() throws Exception {
    long durationSeconds =
        Long.parseLong(System.getenv().getOrDefault("MIDI_PRESSURE_SECONDS", "3"));
    MidiDevice simulator = MidiDeviceUtils.getDevice(M7CLSimulatorMidiDevice.getSimulatorInfo());
    ReceiverWrapper simulatorOutput = new ReceiverWrapper(simulator);
    M7CLSimulatorMidiDevice.setSimulationMode(
        M7CLSimulatorMidiDevice.SimulationMode.REHYDRATION_PERFORMANCE_TEST);
    M7CLSimulatorMidiDevice.configureTransport(4, 4, 4_000, 1, 1, 33_125L);

    MidiSendEngine engine = new MidiSendEngine(simulatorOutput, 128, 128);
    engine.setThroughputProfile(MidiSendEngine.ThroughputProfile.SAFE_DIN);
    engine.start();

    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(durationSeconds);
    long nextOffer = System.nanoTime();
    long intervalNanos =
        TimeUnit.MILLISECONDS.toNanos(MidiSendEngine.ThroughputProfile.SAFE_DIN.getPollDelayMs());
    long offered = 0;
    try {
      while (System.nanoTime() < deadline) {
        if (engine.offerPriority(faderRequest((int) offered))) {
          offered++;
        }
        nextOffer += intervalNanos;
        long remaining = nextOffer - System.nanoTime();
        if (remaining > 0) {
          LockSupport.parkNanos(remaining);
        }
      }

      LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(100));
      var snapshot = M7CLSimulatorMidiDevice.getTransportSnapshot();
      System.out.printf(
          "sustained_seconds=%d,offered=%d,accepted=%d,rejected=%d,"
              + "rateRejected=%d,queued=%d%n",
          durationSeconds,
          offered,
          snapshot.incomingAccepted(),
          snapshot.incomingRejected(),
          snapshot.incomingRateRejected(),
          engine.getQueuedMessageCount());
      assertEquals(0, snapshot.incomingRejected());
      assertEquals(0, snapshot.incomingRateRejected());
      assertEquals(0, engine.getTelemetry().snapshotAndResetPeriod().getMessagesDropped());
    } finally {
      engine.stop();
      simulatorOutput.close();
      M7CLSimulatorMidiDevice.setSimulationMode(M7CLSimulatorMidiDevice.SimulationMode.METERS_ONLY);
      M7CLSimulatorMidiDevice.resetTransport();
    }
  }

  @Test
  @Timeout(value = 10, unit = TimeUnit.SECONDS)
  void weakM7clSimulatorExposesSendEngineQueuePressure() throws Exception {
    System.out.println(
        "profile,wireBitsPerSecond,offered,simulatorAccepted,simulatorRejected,"
            + "rateRejected,engineDropped,queued,simulatorRxCapacity");
    for (int capacity : new int[] {1, 128}) {
      runProfile(MidiSendEngine.ThroughputProfile.SAFE_DIN, 33_125L, capacity);
      runProfile(MidiSendEngine.ThroughputProfile.FAST_USB, 320_000L, capacity);
      runProfile(MidiSendEngine.ThroughputProfile.FAST_RTP, 640_000L, capacity);
    }
  }

  private void runProfile(
      MidiSendEngine.ThroughputProfile profile, long wireBitsPerSecond, int simulatorRxCapacity)
      throws Exception {
    MidiDevice simulator = MidiDeviceUtils.getDevice(M7CLSimulatorMidiDevice.getSimulatorInfo());
    ReceiverWrapper simulatorOutput = new ReceiverWrapper(simulator);
    M7CLSimulatorMidiDevice.setSimulationMode(
        M7CLSimulatorMidiDevice.SimulationMode.REHYDRATION_PERFORMANCE_TEST);
    M7CLSimulatorMidiDevice.configureTransport(
        simulatorRxCapacity, 1, 1_000_000, 128, 1, wireBitsPerSecond);

    MidiSendEngine engine = new MidiSendEngine(simulatorOutput, 128, 128);
    engine.setThroughputProfile(profile);
    engine.start();

    try {
      int offered = 100;
      for (int i = 0; i < offered; i++) {
        engine.offerPriority(faderRequest(i));
      }
      LockSupport.parkNanos(TimeUnit.SECONDS.toNanos(1));

      var simulatorSnapshot = M7CLSimulatorMidiDevice.getTransportSnapshot();
      var telemetry = engine.getTelemetry().snapshotAndResetPeriod();
      System.out.printf(
          "%s,%d,%d,%d,%d,%d,%d,%d,%d%n",
          profile,
          wireBitsPerSecond,
          offered,
          simulatorSnapshot.incomingAccepted(),
          simulatorSnapshot.incomingRejected(),
          simulatorSnapshot.incomingRateRejected(),
          telemetry.getMessagesDropped(),
          engine.getQueuedMessageCount(),
          simulatorRxCapacity);
      if (simulatorRxCapacity > 1) {
        assertEquals(
            0,
            simulatorSnapshot.incomingRateRejected(),
            profile + " exceeded its configured protocol rate");
      }
    } finally {
      engine.stop();
      simulatorOutput.close();
      M7CLSimulatorMidiDevice.setSimulationMode(M7CLSimulatorMidiDevice.SimulationMode.METERS_ONLY);
      M7CLSimulatorMidiDevice.resetTransport();
    }
  }

  private static byte[] faderRequest(int sequence) {
    return new byte[] {
      (byte) 0xF0,
      0x43,
      0x30,
      0x3E,
      0x11,
      0x01,
      0x00,
      0x32,
      0x00,
      0x00,
      (byte) ((sequence >> 7) & 0x7F),
      (byte) (sequence & 0x7F),
      (byte) 0xF7
    };
  }
}
