package MidiControl.MidiDeviceManager.Simulator;

import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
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

import MidiControl.UserInterface.Meter.MeterCategory;
import MidiControl.UserInterface.Meter.MeterSource;
import MidiControl.NrpnUtils.NrpnMapping;
import MidiControl.NrpnUtils.NrpnMappingLoader;

public final class O1V96iSimulatorMidiDevice implements MidiDevice {
    public static final String DEVICE_NAME = "01V96i SIL Simulator";
    private static final Logger logger = Logger.getLogger(O1V96iSimulatorMidiDevice.class.getName());
    private static final DeviceInfo INFO = new DeviceInfo();
    private static final List<Receiver> inputs = new CopyOnWriteArrayList<>();
    private static final MeterStream meterStream = new MeterStream();
    private static final List<NrpnMapping> NRPN_MAPPINGS =
        NrpnMappingLoader.loadFromResource(
            "MidiControl/nrpn/01v96i_nrpn_mappings.json");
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
            "01V96i",
            NORMAL_TRANSPORT,
            O1V96iSimulatorMidiDevice::respond,
            O1V96iSimulatorMidiDevice::publishMessageDirect);
    private final List<Receiver> receivers = new CopyOnWriteArrayList<>();
    private final List<Transmitter> transmitters = new CopyOnWriteArrayList<>();
    private volatile boolean open;
    
    // Simulation modes
    public enum SimulationMode {
        METERS_ONLY,                    // Default: only meter updates
        OPERATOR_ACTIONS,               // Simulate random fader/control changes
        REHYDRATION_PERFORMANCE_TEST    // Blast rehydration requests
    }
    
    private static volatile SimulationMode simulationMode = SimulationMode.METERS_ONLY;
    private static java.util.concurrent.ScheduledFuture<?> operatorSimulationTask;
    private static final ScheduledExecutorService operatorScheduler =
        Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "O1V96iOperatorSimulation");
            thread.setDaemon(true);
            return thread;
        });

    public static MidiDevice.Info getSimulatorInfo() { return INFO; }
    public static boolean isSimulatorInfo(MidiDevice.Info info) { return info == INFO; }
    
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
        configureTransport(new SimulatorTransport.Configuration(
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
    
    @Override public MidiDevice.Info getDeviceInfo() { return INFO; }
    @Override public void open() { open = true; }
    @Override public boolean isOpen() { return open; }
    @Override public long getMicrosecondPosition() { return -1; }
    @Override public int getMaxReceivers() { return -1; }
    @Override public int getMaxTransmitters() { return -1; }
    @Override public List<Receiver> getReceivers() { return List.copyOf(receivers); }
    @Override public List<Transmitter> getTransmitters() { return List.copyOf(transmitters); }

    @Override
    public void close() {
        transmitters.forEach(Transmitter::close);
        receivers.forEach(Receiver::close);
        open = false;
    }

    @Override
    public Receiver getReceiver() {
        Receiver receiver = new Receiver() {
            private boolean closed;
            @Override public void send(MidiMessage message, long timeStamp) {
                if (closed) throw new IllegalStateException("01V96i simulator receiver is closed");
                if (message instanceof SysexMessage) {
                    transport.offerIncoming(message.getMessage());
                }
            }
            @Override public void close() {
                closed = true;
                receivers.remove(this);
            }
        };
        receivers.add(receiver);
        return receiver;
    }

    @Override
    public Transmitter getTransmitter() {
        Transmitter transmitter = new Transmitter() {
            private Receiver receiver;
            private boolean closed;
            @Override public synchronized void setReceiver(Receiver replacement) {
                if (closed) throw new IllegalStateException("01V96i simulator transmitter is closed");
                if (receiver != null) inputs.remove(receiver);
                receiver = replacement;
                if (receiver != null) inputs.add(receiver);
                if (inputs.isEmpty()) meterStream.stop();
            }
            @Override public synchronized Receiver getReceiver() { return receiver; }
            @Override public synchronized void close() {
                if (receiver != null) inputs.remove(receiver);
                receiver = null;
                closed = true;
                transmitters.remove(this);
                if (inputs.isEmpty()) meterStream.stop();
            }
        };
        transmitters.add(transmitter);
        return transmitter;
    }

    private static void respond(byte[] request) {
        if (request.length == 10 && (request[0] & 0xFF) == 0xF0
                && request[1] == 0x43 && (request[2] & 0xF0) == 0x30
                && request[3] == 0x3E && request[4] == 0x7F && request[5] == 0x01
                && request[6] == 0x1C && request[7] == 0x00
                && (request[9] & 0xFF) == 0xF7) {
            byte[] response = new byte[14];
            System.arraycopy(request, 0, response, 0, 9);
            response[2] = (byte) (0x10 | (request[2] & 0x0F));
            response[13] = (byte) 0xF7;
            publishSysex(response);
            return;
        }
        if (request.length != 12 || (request[0] & 0xFF) != 0xF0
                || request[1] != 0x43 || (request[2] & 0xF0) != 0x30
                || request[3] != 0x3E || request[4] != 0x1A || request[5] != 0x21
                || (request[11] & 0xFF) != 0xF7) return;
        int category = request[6] & 0x7F;
        int source = request[7] & 0x7F;
        int start = request[8] & 0x7F;
        int count = ((request[9] & 0x7F) << 7) | (request[10] & 0x7F);
        if (!MeterCategory.isSupportedForModel(0x1A, category)
                || !MeterSource.isSupportedForRequest(0x1A, category, source)) return;
        if (source == 0x7F) {
            logger.warning("01V96i all-point response ordering is not implemented");
            return;
        }
        int channels = switch (category) {
            case 0 -> source == 2 || source == 3 ? 32 : 40;
            case 1, 2 -> 8;
            case 4 -> 2;
            case 5 -> 10;
            case 6 -> 4;
            default -> 0;
        };
        if (start == 0x7F && count == 0) {
            start = 0;
            count = channels;
        } else if (count < 1 || start >= channels || count > channels - start) {
            return;
        }
        int selectedStart = start;
        int selectedCount = count;
        meterStream.start(() -> publishMeters(request, selectedStart, selectedCount));
    }

    private static void publishMeters(byte[] request, int start, int count) {
        byte[] response = new byte[10 + count * 2];
        System.arraycopy(request, 0, response, 0, 9);
        response[2] = (byte) (0x10 | (request[2] & 0x0F));
        response[8] = (byte) start;
        long phase = System.nanoTime() / TimeUnit.MILLISECONDS.toNanos(100);
        for (int i = 0; i < count; i++) {
            int value = (int) Math.round((Math.sin((phase + i * 7) * 0.08) + 1) * 2184);
            response[9 + i * 2] = (byte) (value >> 7);
            response[10 + i * 2] = (byte) (value & 0x7F);
        }
        response[response.length - 1] = (byte) 0xF7;
        publishSysex(response);
    }

    private static void publishSysex(byte[] response) {
        transport.offerOutgoing(response);
    }

    private static void publishMessageDirect(byte[] response) {
        try {
            MidiMessage message =
                (response[0] & 0xFF) == 0xF0
                    ? new SysexMessage(response, response.length)
                    : new ShortMessage(
                        response[0] & 0xFF, response[1] & 0xFF, response[2] & 0xFF);
            for (Receiver input : inputs) {
                try {
                    input.send(message, -1);
                } catch (RuntimeException exception) {
                    logger.log(Level.WARNING, "01V96i simulator input receiver failed", exception);
                }
            }
        } catch (InvalidMidiDataException exception) {
            logger.log(Level.SEVERE, "Could not create simulated 01V96i SysEx", exception);
        }
    }

    // ========== OPERATOR SIMULATION: Random fader/control changes ==========
    
    private static void startOperatorSimulation() {
        if (operatorSimulationTask != null && !operatorSimulationTask.isDone()) {
            return; // Already running
        }
        logger.info("01V96i Simulator: Starting operator simulation mode");
        operatorSimulationTask = operatorScheduler.scheduleWithFixedDelay(
            O1V96iSimulatorMidiDevice::simulateOperatorAction,
            500,  // Initial delay
            800,  // Every 800ms a random action
            TimeUnit.MILLISECONDS);
    }

    private static void stopOperatorSimulation() {
        if (operatorSimulationTask != null) {
            operatorSimulationTask.cancel(false);
            operatorSimulationTask = null;
        }
    }

    private static void simulateOperatorAction() {
        if (inputs.isEmpty()) {
            return;
        }
        
        Random rand = new Random();
        int actionType = rand.nextInt(5);
        
        try {
            switch (actionType) {
                case 0, 1 -> simulateRandomChannelFader(rand);  // Input channel fader
                case 2 -> simulateRandomOutputFader(rand);      // Output fader
                case 3 -> simulateRandomSend(rand);             // Send level
                case 4 -> simulateRandomMute(rand);             // Mute toggle
            }
        } catch (InvalidMidiDataException e) {
            logger.log(Level.WARNING, "Error simulating operator action", e);
        }
    }

    private static void simulateRandomChannelFader(Random rand) throws InvalidMidiDataException {
        publishMapped(
            "kInputFader.kFader." + rand.nextInt(40),
            rand.nextInt(16384));
    }

    private static void simulateRandomOutputFader(Random rand) throws InvalidMidiDataException {
        if (rand.nextBoolean()) {
            publishMapped(
                "kAUXFader.kFader." + rand.nextInt(8),
                rand.nextInt(16384));
        } else {
            publishMapped(
                "kBusFader.kFader." + rand.nextInt(8),
                rand.nextInt(16384));
        }
    }

    private static void simulateRandomSend(Random rand) throws InvalidMidiDataException {
        int channel = rand.nextInt(40);
        int sendBus = rand.nextInt(8);  // 01V96i has 8 aux outputs
        publishMapped(
            "kInputAUX.kAUX" + (sendBus + 1) + "Level." + channel,
            rand.nextInt(16384));
    }

    private static void simulateRandomMute(Random rand) throws InvalidMidiDataException {
        int channel = rand.nextInt(40);
        int muteState = rand.nextInt(2);
        publishMapped(
            "kInputOn.kChannelOn." + channel,
            muteState);
    }

    private static void publishMapped(String canonicalId, int value) {
        NRPN_MAPPINGS.stream()
            .filter(mapping -> canonicalId.equals(mapping.getCanonicalId()))
            .findFirst()
            .ifPresent(mapping -> {
                for (byte[] cc : mapping.buildNrpnBytes(value)) {
                    transport.offerOutgoing(cc);
                }
            });
    }

    // ========== REHYDRATION PERFORMANCE TEST: Burst meter requests ==========
    
    private static void startRehydrationPerformanceTest() {
        if (operatorSimulationTask != null && !operatorSimulationTask.isDone()) {
            return;
        }
        logger.info("01V96i Simulator: Starting rehydration performance test mode");
        operatorSimulationTask = operatorScheduler.scheduleWithFixedDelay(
            O1V96iSimulatorMidiDevice::blastRehydrationRequests,
            100,   // Initial delay
            200,   // Every 200ms a burst
            TimeUnit.MILLISECONDS);
    }

    private static void blastRehydrationRequests() {
        if (inputs.isEmpty()) {
            return;
        }
        
        Random rand = new Random();
        
        // Randomly request rehydration of different meter categories
        int category = rand.nextInt(7);  // 0-6 on 01V96i
        int source = rand.nextInt(5);    // Different sources per category
        int start = 0;
        int count = rand.nextBoolean() ? 40 : 20;  // Full or partial range
        
        byte[] request = new byte[12];
        request[0] = (byte) 0xF0;
        request[1] = 0x43;
        request[2] = 0x30;  // Channel 0
        request[3] = 0x3E;
        request[4] = 0x1A;  // 01V96i model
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
        } catch (InvalidMidiDataException e) {
            logger.log(Level.SEVERE, "Could not create rehydration request", e);
        }
    }

    private static final class DeviceInfo extends MidiDevice.Info {
        private DeviceInfo() {
            super(DEVICE_NAME, "Yamaha", "Virtual 01V96i SysEx meter endpoint", "1.0");
        }
    }
}
