package MidiControl.MidiDeviceManager.Simulator;

import MidiControl.NrpnUtils.NrpnMapping;
import MidiControl.NrpnUtils.NrpnMappingLoader;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.SysexMessage;
import javax.sound.midi.Transmitter;

public final class M7CLSimulatorMidiDevice implements MidiDevice {

  public static final String DEVICE_NAME = "M7CL SIL Simulator";
  private static final int MODEL_NUMBER = 0x11;
  private static final int MAX_CHANNELS = 128;
  private static final long METER_INTERVAL_MS = 200;
  private static final Logger logger = Logger.getLogger(M7CLSimulatorMidiDevice.class.getName());
  private static final DeviceInfo DEVICE_INFO = new DeviceInfo();
  private static final List<Receiver> inputReceivers = new CopyOnWriteArrayList<>();
  private static final List<NrpnMapping> NRPN_MAPPINGS =
      NrpnMappingLoader.loadFromResource("MidiControl/nrpn/m7cl_nrpn_mappings.json");
  private static final SimulatorTransport.Configuration NORMAL_TRANSPORT =
      new SimulatorTransport.Configuration(
          32, 32, 1_000_000L, 2, 2, 0, SimulatorTransport.MIDI_DIN_BITS_PER_BYTE);
  private static final SimulatorTransport.Configuration WEAK_TRANSPORT =
      new SimulatorTransport.Configuration(
          4,
          4,
          4_000_000L,
          1,
          1,
          SimulatorTransport.MIDI_DIN_BITS_PER_SECOND,
          SimulatorTransport.MIDI_DIN_BITS_PER_BYTE);
  private static final SimulatorTransport transport =
      new SimulatorTransport(
          "M7CL",
          NORMAL_TRANSPORT,
          M7CLSimulatorMidiDevice::processOutput,
          M7CLSimulatorMidiDevice::publishMessageDirect);
  private static final ScheduledExecutorService meterScheduler =
      Executors.newSingleThreadScheduledExecutor(
          task -> {
            Thread thread = new Thread(task, "M7CLSimulatorMeters");
            thread.setDaemon(true);
            return thread;
          });

  private static volatile MeterRequest activeRequest;
  private static ScheduledFuture<?> meterTask;
  private static ScheduledFuture<?> operatorSimulationTask;

  // Simulation modes
  public enum SimulationMode {
    METERS_ONLY, // Default: only meter updates
    OPERATOR_ACTIONS, // Simulate random fader/control changes
    REHYDRATION_PERFORMANCE_TEST // Blast rehydration requests
  }

  private static volatile SimulationMode simulationMode = SimulationMode.METERS_ONLY;

  private final List<Receiver> deviceReceivers = new CopyOnWriteArrayList<>();
  private final List<Transmitter> deviceTransmitters = new CopyOnWriteArrayList<>();
  private volatile boolean open;

  public static MidiDevice.Info getSimulatorInfo() {
    return DEVICE_INFO;
  }

  public static boolean isSimulatorInfo(MidiDevice.Info info) {
    return info == DEVICE_INFO;
  }

  public static void setSimulationMode(SimulationMode mode) {
    simulationMode = mode;
    stopOperatorSimulation();
    if (mode == SimulationMode.OPERATOR_ACTIONS) {
      configureTransport(NORMAL_TRANSPORT);
      startOperatorSimulation();
    } else if (mode == SimulationMode.REHYDRATION_PERFORMANCE_TEST) {
      configureTransport(WEAK_TRANSPORT);
      startRehydrationPerformanceTest();
    } else {
      configureTransport(NORMAL_TRANSPORT);
    }
  }

  public static void configureTransport(
      int incomingCapacity,
      int outgoingCapacity,
      long tickMicros,
      int incomingPerTick,
      int outgoingPerTick) {
    configureTransport(
        incomingCapacity,
        outgoingCapacity,
        tickMicros,
        incomingPerTick,
        outgoingPerTick,
        SimulatorTransport.MIDI_DIN_BITS_PER_SECOND);
  }

  public static void configureTransport(
      int incomingCapacity,
      int outgoingCapacity,
      long tickMicros,
      int incomingPerTick,
      int outgoingPerTick,
      long incomingBitsPerSecond) {
    configureTransport(
        new SimulatorTransport.Configuration(
            incomingCapacity,
            outgoingCapacity,
            TimeUnit.MICROSECONDS.toNanos(tickMicros),
            incomingPerTick,
            outgoingPerTick,
            incomingBitsPerSecond,
            incomingBitsPerSecond == SimulatorTransport.MIDI_DIN_BITS_PER_SECOND
                ? SimulatorTransport.MIDI_DIN_BITS_PER_BYTE
                : 8));
  }

  public static SimulatorTransportSnapshot getTransportSnapshot() {
    SimulatorTransport.Snapshot snapshot = transport.snapshot();
    return new SimulatorTransportSnapshot(
        snapshot.incomingAccepted(),
        snapshot.incomingRejected(),
        snapshot.incomingRateRejected(),
        snapshot.outgoingAccepted(),
        snapshot.outgoingRejected(),
        snapshot.incomingQueued(),
        snapshot.outgoingQueued(),
        snapshot.incomingProcessed(),
        snapshot.outgoingProcessed());
  }

  public static void resetTransport() {
    transport.reset();
  }

  private static void configureTransport(SimulatorTransport.Configuration configuration) {
    transport.configure(configuration);
  }

  public M7CLSimulatorMidiDevice() {}

  @Override
  public MidiDevice.Info getDeviceInfo() {
    return DEVICE_INFO;
  }

  @Override
  public void open() {
    open = true;
  }

  @Override
  public void close() {
    for (Transmitter transmitter : deviceTransmitters) {
      transmitter.close();
    }
    for (Receiver receiver : deviceReceivers) {
      receiver.close();
    }
    open = false;
  }

  @Override
  public boolean isOpen() {
    return open;
  }

  @Override
  public long getMicrosecondPosition() {
    return -1;
  }

  @Override
  public int getMaxReceivers() {
    return -1;
  }

  @Override
  public int getMaxTransmitters() {
    return -1;
  }

  @Override
  public Receiver getReceiver() {
    DeviceReceiver receiver = new DeviceReceiver();
    deviceReceivers.add(receiver);
    return receiver;
  }

  @Override
  public List<Receiver> getReceivers() {
    return List.copyOf(deviceReceivers);
  }

  @Override
  public Transmitter getTransmitter() {
    DeviceTransmitter transmitter = new DeviceTransmitter();
    deviceTransmitters.add(transmitter);
    return transmitter;
  }

  @Override
  public List<Transmitter> getTransmitters() {
    return List.copyOf(deviceTransmitters);
  }

  private static void processOutput(byte[] bytes) {
    if (isM7clFaderRequest(bytes)) {
      publishM7clFaderResponse(bytes);
      return;
    }

    if (bytes.length < 12
        || (bytes[0] & 0xFF) != 0xF0
        || (bytes[1] & 0xFF) != 0x43
        || (bytes[2] & 0xF0) != 0x30
        || (bytes[3] & 0xFF) != 0x3E
        || (bytes[4] & 0x7F) != MODEL_NUMBER
        || (bytes[5] & 0x7F) != 0x21
        || (bytes[bytes.length - 1] & 0xFF) != 0xF7) {
      return;
    }

    int start = bytes[8] & 0x7F;
    int count = ((bytes[9] & 0x7F) << 7) | (bytes[10] & 0x7F);
    int supportedCount = Math.min(count, MAX_CHANNELS - start);
    if (supportedCount < 1) {
      return;
    }

    activeRequest =
        new MeterRequest(
            bytes[2] & 0x0F,
            bytes[4] & 0x7F,
            bytes[6] & 0x7F,
            bytes[7] & 0x7F,
            start,
            supportedCount);
    startMeterStream();
    publishMeters();
  }

  private static boolean isM7clFaderRequest(byte[] bytes) {
    return bytes.length == 13
        && (bytes[0] & 0xFF) == 0xF0
        && (bytes[1] & 0xFF) == 0x43
        && (bytes[2] & 0xF0) == 0x30
        && (bytes[3] & 0xFF) == 0x3E
        && (bytes[4] & 0x7F) == MODEL_NUMBER
        && (bytes[5] & 0x7F) == 0x01
        && (bytes[6] & 0x7F) == 0x00
        && (bytes[7] & 0x7F) == 0x32
        && (bytes[8] & 0x7F) == 0x00
        && (bytes[9] & 0x7F) == 0x00
        && (bytes[12] & 0xFF) == 0xF7;
  }

  private static void publishM7clFaderResponse(byte[] request) {
    byte[] response = new byte[request.length + 5];
    System.arraycopy(request, 0, response, 0, request.length - 1);
    response[2] = (byte) (0x10 | (request[2] & 0x0F));
    response[response.length - 1] = (byte) 0xF7;
    publishSysex(response);
  }

  private static synchronized void startMeterStream() {
    if (meterTask == null || meterTask.isDone()) {
      meterTask =
          meterScheduler.scheduleWithFixedDelay(
              M7CLSimulatorMidiDevice::publishMeters,
              METER_INTERVAL_MS,
              METER_INTERVAL_MS,
              TimeUnit.MILLISECONDS);
    }
  }

  private static void publishMeters() {
    MeterRequest request = activeRequest;
    if (request == null || inputReceivers.isEmpty()) {
      stopMeterStream();
      return;
    }

    byte[] response = new byte[10 + request.count()];
    response[0] = (byte) 0xF0;
    response[1] = 0x43;
    response[2] = (byte) (0x10 | request.channel());
    response[3] = 0x3E;
    response[4] = 0x0F;
    response[5] = 0x21;
    response[6] = (byte) request.category();
    response[7] = (byte) request.source();
    response[8] = (byte) request.start();

    long phase = System.nanoTime() / TimeUnit.MILLISECONDS.toNanos(100);
    for (int i = 0; i < request.count(); i++) {
      double level = Math.sin((phase + i * 7) * 0.08);
      response[9 + i] = (byte) Math.round((level + 1.0) * 55.0);
    }
    response[response.length - 1] = (byte) 0xF7;

    publishSysex(response);
  }

  private static void publishSysex(byte[] bytes) {
    transport.offerOutgoing(bytes);
  }

  private static void publishMessageDirect(byte[] bytes) {
    try {
      MidiMessage message =
          (bytes[0] & 0xFF) == 0xF0
              ? new SysexMessage(bytes, bytes.length)
              : new ShortMessage(bytes[0] & 0xFF, bytes[1] & 0xFF, bytes[2] & 0xFF);
      for (Receiver receiver : inputReceivers) {
        try {
          receiver.send(message, -1);
        } catch (RuntimeException exception) {
          logger.log(Level.WARNING, "M7CL simulator input receiver failed", exception);
        }
      }
    } catch (InvalidMidiDataException exception) {
      logger.log(Level.SEVERE, "Could not create valid simulated M7CL SysEx", exception);
    }
  }

  private static synchronized void stopMeterStream() {
    if (inputReceivers.isEmpty()) {
      activeRequest = null;
      if (meterTask != null) {
        meterTask.cancel(false);
        meterTask = null;
      }
    }
  }

  // ========== OPERATOR SIMULATION: Random fader/control changes ==========

  private static void startOperatorSimulation() {
    if (operatorSimulationTask != null && !operatorSimulationTask.isDone()) {
      return; // Already running
    }
    logger.info("M7CL Simulator: Starting operator simulation mode");
    operatorSimulationTask =
        meterScheduler.scheduleWithFixedDelay(
            M7CLSimulatorMidiDevice::simulateOperatorAction,
            500, // Initial delay
            800, // Every 800ms a random action
            TimeUnit.MILLISECONDS);
  }

  private static void stopOperatorSimulation() {
    if (operatorSimulationTask != null) {
      operatorSimulationTask.cancel(false);
      operatorSimulationTask = null;
    }
  }

  private static void simulateOperatorAction() {
    if (inputReceivers.isEmpty()) {
      return;
    }

    Random rand = new Random();

    try {
      simulateRandomFaderChange(rand);
    } catch (InvalidMidiDataException e) {
      logger.log(Level.WARNING, "Error simulating operator action", e);
    }
  }

  private static void simulateRandomFaderChange(Random rand) throws InvalidMidiDataException {
    String canonicalId = "kInputFader.kFader." + rand.nextInt(56);
    NRPN_MAPPINGS.stream()
        .filter(mapping -> canonicalId.equals(mapping.getCanonicalId()))
        .findFirst()
        .ifPresent(mapping -> publishNrpn(mapping, rand.nextInt(16384)));
  }

  private static void publishNrpn(NrpnMapping mapping, int value) {
    for (byte[] cc : mapping.buildNrpnBytes(value)) {
      transport.offerOutgoing(cc);
    }
  }

  // ========== REHYDRATION PERFORMANCE TEST: Burst requests ==========

  private static void startRehydrationPerformanceTest() {
    if (operatorSimulationTask != null && !operatorSimulationTask.isDone()) {
      return;
    }
    logger.info("M7CL Simulator: Starting rehydration performance test mode");
    operatorSimulationTask =
        meterScheduler.scheduleWithFixedDelay(
            M7CLSimulatorMidiDevice::blastRehydrationRequests,
            100, // Initial delay
            200, // Every 200ms a burst
            TimeUnit.MILLISECONDS);
  }

  private static void blastRehydrationRequests() {
    if (inputReceivers.isEmpty()) {
      return;
    }

    Random rand = new Random();

    // Randomly request full rehydration of different control categories
    int category = rand.nextInt(7); // Different categories on M7CL
    int source = rand.nextInt(8); // Different sources
    int start = 0;
    int count = 56; // All input channels

    byte[] request = new byte[12];
    request[0] = (byte) 0xF0;
    request[1] = 0x43;
    request[2] = 0x30; // Channel 0
    request[3] = 0x3E;
    request[4] = 0x0F; // M7CL model
    request[5] = 0x21;
    request[6] = (byte) category;
    request[7] = (byte) source;
    request[8] = (byte) start;
    request[9] = (byte) ((count >> 7) & 0x7F);
    request[10] = (byte) (count & 0x7F);
    request[11] = (byte) 0xF7;

    try {
      SysexMessage msg = new SysexMessage();
      msg.setMessage(request, request.length);
      transport.offerOutgoing(msg.getMessage());
      activeRequest = new MeterRequest(0, 0x0F, category, source, start, count);
      startMeterStream();
    } catch (InvalidMidiDataException e) {
      logger.log(Level.SEVERE, "Could not create rehydration request", e);
    }
  }

  private final class DeviceReceiver implements Receiver {
    private volatile boolean closed;

    @Override
    public void send(MidiMessage message, long timeStamp) {
      if (closed) {
        throw new IllegalStateException("M7CL simulator receiver is closed");
      }
      transport.offerIncoming(message.getMessage());
    }

    @Override
    public void close() {
      closed = true;
      deviceReceivers.remove(this);
    }
  }

  private final class DeviceTransmitter implements Transmitter {
    private volatile Receiver receiver;
    private volatile boolean closed;

    @Override
    public void setReceiver(Receiver receiver) {
      if (closed) {
        throw new IllegalStateException("M7CL simulator transmitter is closed");
      }
      Receiver previous = this.receiver;
      if (previous != null) {
        inputReceivers.remove(previous);
      }
      this.receiver = receiver;
      if (receiver != null) {
        inputReceivers.add(receiver);
      }
    }

    @Override
    public Receiver getReceiver() {
      return receiver;
    }

    @Override
    public void close() {
      closed = true;
      Receiver previous = receiver;
      receiver = null;
      if (previous != null) {
        inputReceivers.remove(previous);
      }
      deviceTransmitters.remove(this);
      stopMeterStream();
    }
  }

  private record MeterRequest(
      int channel, int model, int category, int source, int start, int count) {}

  private static final class DeviceInfo extends MidiDevice.Info {
    private DeviceInfo() {
      super(DEVICE_NAME, "Yamaha", "Virtual M7CL SysEx meter endpoint", "1.0");
    }
  }
}
