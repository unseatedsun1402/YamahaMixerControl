package MidiControl.unit.MidiDeviceManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.MidiDeviceManager.MidiDeviceDTO;
import MidiControl.MidiDeviceManager.MidiDeviceUtils;
import MidiControl.MidiDeviceManager.MidiIOManager;
import MidiControl.MidiDeviceManager.Simulator.M7CLSimulatorMidiDevice;
import MidiControl.MidiDeviceManager.Simulator.SimulatorTransportSnapshot;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.Receiver;
import javax.sound.midi.SysexMessage;
import javax.sound.midi.Transmitter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class M7CLSimulatorMidiDeviceTest {
  @AfterEach
  void resetSimulator() {
    M7CLSimulatorMidiDevice.setSimulationMode(M7CLSimulatorMidiDevice.SimulationMode.METERS_ONLY);
    M7CLSimulatorMidiDevice.resetTransport();
  }

  @Test
  void simulatorAppearsInMidiCatalogAndStreamsMeterSysEx() throws Exception {
    MidiDevice.Info[] infos = MidiDeviceUtils.getDeviceInfos();
    int simulatorIndex = -1;
    for (int i = 0; i < infos.length; i++) {
      if (M7CLSimulatorMidiDevice.DEVICE_NAME.equals(infos[i].getName())) {
        simulatorIndex = i;
        break;
      }
    }

    assertTrue(simulatorIndex >= 0, "Simulator must be discoverable as a MIDI device");
    MidiDeviceDTO listedSimulator =
        new MidiIOManager()
            .listDeviceDTOs().stream()
                .filter(device -> M7CLSimulatorMidiDevice.DEVICE_NAME.equals(device.name))
                .findFirst()
                .orElseThrow();
    assertTrue(listedSimulator.canInput);
    assertTrue(listedSimulator.canOutput);

    MidiDevice input = MidiDeviceUtils.getDevice(simulatorIndex);
    MidiDevice output = MidiDeviceUtils.getDevice(simulatorIndex);
    LinkedBlockingQueue<byte[]> received = new LinkedBlockingQueue<>();
    input.open();
    output.open();

    Transmitter transmitter = input.getTransmitter();
    Receiver inputReceiver =
        new Receiver() {
          @Override
          public void send(MidiMessage message, long timeStamp) {
            received.offer(message.getMessage().clone());
          }

          @Override
          public void close() {}
        };
    transmitter.setReceiver(inputReceiver);

    Receiver outputReceiver = output.getReceiver();
    try {
      SysexMessage request = new SysexMessage();
      byte[] requestBytes = {
        (byte) 0xF0, 0x43, 0x30, 0x3E, 0x11, 0x21, 0x00, 0x00, 0x00, 0x00, 0x20, (byte) 0xF7
      };
      request.setMessage(requestBytes, requestBytes.length);
      outputReceiver.send(request, -1);

      byte[] response = received.poll(2, TimeUnit.SECONDS);
      assertNotNull(response, "Meter request should produce simulated meter SysEx");
      assertEquals(42, response.length);
      assertEquals(0x10, response[2] & 0xFF);
      assertEquals(0x0F, response[4] & 0xFF);
      assertEquals(0x21, response[5] & 0xFF);
      assertEquals(0x00, response[6] & 0xFF);
      assertEquals(0x00, response[7] & 0xFF);
      assertEquals(0x00, response[8] & 0xFF);
      assertEquals(0xF7, response[response.length - 1] & 0xFF);
      for (int i = 9; i < response.length - 1; i++) {
        assertTrue((response[i] & 0x80) == 0, "SysEx meter data must be 7-bit");
      }

      SysexMessage livenessProbe = new SysexMessage();
      byte[] livenessProbeBytes = {
        (byte) 0xF0, 0x43, 0x30, 0x3E, 0x11, 0x01, 0x00, 0x32, 0x00, 0x00, 0x00, 0x00, (byte) 0xF7
      };
      livenessProbe.setMessage(livenessProbeBytes, livenessProbeBytes.length);
      outputReceiver.send(livenessProbe, -1);

      byte[] livenessResponse = received.poll(2, TimeUnit.SECONDS);
      assertNotNull(livenessResponse, "M7CL liveness probe should receive a parameter response");
      assertEquals(18, livenessResponse.length);
      assertEquals(0x10, livenessResponse[2] & 0xFF);
      assertEquals(0x3E, livenessResponse[3] & 0xFF);
      assertEquals(0x11, livenessResponse[4] & 0xFF);
      assertEquals(0x32, livenessResponse[7] & 0xFF);
      assertEquals(0xF7, livenessResponse[livenessResponse.length - 1] & 0xFF);
      for (int i = 12; i < livenessResponse.length - 1; i++) {
        assertEquals(
            0,
            livenessResponse[i] & 0x7F,
            "Simulated fader response should encode the minimum fader value");
      }
    } finally {
      transmitter.close();
      inputReceiver.close();
      outputReceiver.close();
      input.close();
      output.close();
    }
  }

  @Test
  void boundedIncomingTransportReportsTxBufferPressure() throws Exception {
    MidiDevice output = MidiDeviceUtils.getDevice(M7CLSimulatorMidiDevice.getSimulatorInfo());
    output.open();
    Receiver receiver = output.getReceiver();
    M7CLSimulatorMidiDevice.configureTransport(2, 2, 1_000_000, 1, 1, 0);

    try {
      SysexMessage request = faderRequest();
      receiver.send(request, -1);
      receiver.send(request, -1);
      assertThrows(IllegalStateException.class, () -> receiver.send(request, -1));

      SimulatorTransportSnapshot snapshot = M7CLSimulatorMidiDevice.getTransportSnapshot();
      assertEquals(2, snapshot.incomingAccepted());
      assertEquals(1, snapshot.incomingRejected());
    } finally {
      receiver.close();
      output.close();
    }
  }

  @Test
  void rejectsMessagesThatExceedMidiWireRate() throws Exception {
    MidiDevice output = MidiDeviceUtils.getDevice(M7CLSimulatorMidiDevice.getSimulatorInfo());
    output.open();
    Receiver receiver = output.getReceiver();
    M7CLSimulatorMidiDevice.configureTransport(8, 8, 1_000_000, 8, 8, 33_125);

    try {
      SysexMessage request = faderRequest();
      int rejected = 0;
      for (int i = 0; i < 100; i++) {
        try {
          receiver.send(request, -1);
        } catch (IllegalStateException exception) {
          rejected++;
        }
      }
      assertTrue(rejected > 0);
    } finally {
      receiver.close();
      output.close();
    }
  }

  @Test
  void resetTransportClearsWireRateDeadline() throws Exception {
    MidiDevice output = MidiDeviceUtils.getDevice(M7CLSimulatorMidiDevice.getSimulatorInfo());
    output.open();
    Receiver receiver = output.getReceiver();
    M7CLSimulatorMidiDevice.configureTransport(8, 8, 1_000_000, 8, 8, 33_125);

    try {
      SysexMessage request = faderRequest();
      receiver.send(request, -1);
      M7CLSimulatorMidiDevice.resetTransport();
      receiver.send(request, -1);
      assertEquals(1, M7CLSimulatorMidiDevice.getTransportSnapshot().incomingAccepted());
      assertEquals(0, M7CLSimulatorMidiDevice.getTransportSnapshot().incomingRateRejected());
    } finally {
      receiver.close();
      output.close();
    }
  }

  @Test
  void operatorModePublishesControlTrafficThroughOutgoingDrain() throws Exception {
    MidiDevice input = MidiDeviceUtils.getDevice(M7CLSimulatorMidiDevice.getSimulatorInfo());
    LinkedBlockingQueue<byte[]> received = new LinkedBlockingQueue<>();
    input.open();
    Transmitter transmitter = input.getTransmitter();
    transmitter.setReceiver(
        new Receiver() {
          @Override
          public void send(MidiMessage message, long timeStamp) {
            received.offer(message.getMessage().clone());
          }

          @Override
          public void close() {}
        });

    try {
      M7CLSimulatorMidiDevice.setSimulationMode(
          M7CLSimulatorMidiDevice.SimulationMode.OPERATOR_ACTIONS);
      byte[][] action = new byte[4][];
      for (int i = 0; i < action.length; i++) {
        byte[] message = received.poll(3, TimeUnit.SECONDS);
        assertNotNull(message);
        action[i] = message;
      }
      assertEquals(0xB0, action[0][0] & 0xFF);
      assertEquals(99, action[0][1] & 0xFF);
      assertEquals(98, action[1][1] & 0xFF);
      assertEquals(6, action[2][1] & 0xFF);
      assertEquals(38, action[3][1] & 0xFF);
      assertTrue(M7CLSimulatorMidiDevice.getTransportSnapshot().outgoingProcessed() > 0);
    } finally {
      transmitter.close();
      input.close();
    }
  }

  private static SysexMessage faderRequest() throws Exception {
    SysexMessage request = new SysexMessage();
    byte[] bytes = {
      (byte) 0xF0, 0x43, 0x30, 0x3E, 0x11, 0x01, 0x00, 0x32, 0x00, 0x00, 0x00, 0x00, (byte) 0xF7
    };
    request.setMessage(bytes, bytes.length);
    return request;
  }
}
