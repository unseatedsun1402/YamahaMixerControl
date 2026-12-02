package MidiControl.TestUtilities;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.MidiUnavailableException;
import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.SysexMessage;
import javax.sound.midi.Transmitter;

/**
 * Stand-alone MIDI capture utility for reverse engineering Studio Manager sync traffic.
 *
 * Run with:
 *   .\gradlew.bat studioManagerSyncLearn --args="--list"
 *   .\gradlew.bat studioManagerSyncLearn --args="--index 3 --log studio-manager-sync.log"
 */
public final class StudioManagerSyncLearn {
    private StudioManagerSyncLearn() {}

    public static void main(String[] args) throws Exception {
        Options options = Options.parse(args);
        MidiDevice.Info[] infos = MidiSystem.getMidiDeviceInfo();

        if (options.listOnly) {
            printDevices(infos);
            return;
        }

        MidiDevice.Info deviceInfo = resolveDevice(infos, options);
        if (deviceInfo == null) {
            printDevices(infos);
            return;
        }

        MidiDevice device = MidiSystem.getMidiDevice(deviceInfo);
        if (device.getMaxTransmitters() == 0) {
            throw new MidiUnavailableException(
                    "Device \"" + deviceInfo.getName() + "\" is output-only and cannot be listened to.");
        }

        device.open();
        Transmitter transmitter = device.getTransmitter();
        MidiDevice outputDevice = null;
        Receiver outbound = null;
        if (!options.sendHexes.isEmpty()) {
            MidiDevice.Info outputInfo = resolveOutputDevice(infos, options);
            outputDevice = MidiSystem.getMidiDevice(outputInfo);
            outputDevice.open();
            outbound = openReceiver(outputDevice);
        }

        BufferedWriter log = options.logPath == null
                ? null
                : Files.newBufferedWriter(
                        options.logPath,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);

        AtomicLong sequence = new AtomicLong();
        long startedNanos = System.nanoTime();
        Receiver receiver = new Receiver() {
            @Override
            public void send(MidiMessage message, long timeStamp) {
                if (message == null) {
                    return;
                }

                boolean sysex = message instanceof SysexMessage
                        || (message.getStatus() & 0xF8) == 0xF0;
                if (options.sysexOnly && !sysex) {
                    return;
                }

                byte[] data = message.getMessage();
                long elapsedMicros = (System.nanoTime() - startedNanos) / 1_000;
                String line = String.format(
                        Locale.ROOT,
                        "%s | +%dus | seq=%d | IN | %s | %s | %s | %s",
                        Instant.now(),
                        elapsedMicros,
                        sequence.incrementAndGet(),
                        messageType(message),
                        messageStatus(message),
                        describeSysex(data),
                        formatHex(data));

                System.out.println(line);
                if (log != null) {
                    try {
                        log.write(line);
                        log.newLine();
                        log.flush();
                    } catch (IOException exception) {
                        System.err.println("Could not write MIDI log: " + exception.getMessage());
                    }
                }
            }

            @Override
            public void close() {}
        };
        transmitter.setReceiver(receiver);
        final Receiver outgoingReceiver = outbound;
        final MidiDevice outgoingDevice = outputDevice;

        if (!options.sendHexes.isEmpty()) {
            Thread sender = new Thread(() -> {
                try {
                    TimeUnit.MILLISECONDS.sleep(options.sendDelayMillis);
                    for (int repeat = 0; repeat < options.sendRepeats; repeat++) {
                        if (repeat > 0) {
                            TimeUnit.MILLISECONDS.sleep(options.sendIntervalMillis);
                        }
                        boolean firstInRepeat = true;
                        for (byte[] bytes : options.sendHexes) {
                            if (!firstInRepeat) {
                                TimeUnit.MILLISECONDS.sleep(options.sendIntervalMillis);
                            }
                            firstInRepeat = false;

                            MidiMessage outboundMessage = new SysexMessage(bytes, bytes.length);
                            outgoingReceiver.send(outboundMessage, -1);

                            long elapsedMicros = (System.nanoTime() - startedNanos) / 1_000;
                            String line = String.format(
                                    Locale.ROOT,
                                    "%s | +%dus | seq=%d | OUT | SYSEX | status=0xF0 | %s | %s",
                                    Instant.now(),
                                    elapsedMicros,
                                    sequence.incrementAndGet(),
                                    describeSysex(bytes),
                                    formatHex(bytes));
                            System.out.println(line);
                            if (log != null) {
                                try {
                                    log.write(line);
                                    log.newLine();
                                    log.flush();
                                } catch (IOException exception) {
                                    System.err.println("Could not write MIDI log: " + exception.getMessage());
                                }
                            }
                        }
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (Exception exception) {
                    System.err.println("Outbound MIDI probe failed: " + exception.getMessage());
                }
            }, "studio-manager-sync-probe");
            sender.setDaemon(true);
            sender.start();
        }

        CountDownLatch waiting = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            waiting.countDown();
            try {
                transmitter.close();
            } finally {
                if (outgoingReceiver != null) {
                    outgoingReceiver.close();
                }
                if (outgoingDevice != null && outgoingDevice.isOpen()) {
                    outgoingDevice.close();
                }
                device.close();
                if (log != null) {
                    try {
                        log.close();
                    } catch (IOException ignored) {
                        // Best-effort cleanup during JVM shutdown.
                    }
                }
            }
        }, "studio-manager-sync-learn-shutdown"));

        System.out.printf(
                "Listening on: %s%n",
                deviceInfo.getName());
        if (outgoingDevice != null) {
            System.out.printf(
                    "Outbound device: %s%n",
                    outgoingDevice.getDeviceInfo().getName());
        }
        if (options.sysexOnly) {
            System.out.println("Filter: SysEx only");
        } else {
            System.out.println("Filter: all MIDI messages");
        }
        if (options.logPath != null) {
            System.out.println("Log file: " + options.logPath.toAbsolutePath());
        }
        if (!options.sendHexes.isEmpty()) {
            System.out.printf(
                    "Outbound probe: %d message(s), repeat=%d, delay=%dms, interval=%dms%n",
                    options.sendHexes.size(),
                    options.sendRepeats,
                    options.sendDelayMillis,
                    options.sendIntervalMillis);
        }
        System.out.println("Open or trigger Studio Manager sync now. Press Ctrl+C to stop.");
        waiting.await();
    }

    private static Receiver openReceiver(MidiDevice device) throws MidiUnavailableException {
        if (device.getMaxReceivers() == 0) {
            throw new MidiUnavailableException(
                    "Device \"" + device.getDeviceInfo().getName()
                            + "\" is input-only and cannot send outbound probes.");
        }
        return device.getReceiver();
    }

    private static MidiDevice.Info resolveDevice(MidiDevice.Info[] infos, Options options)
            throws MidiUnavailableException {
        if (infos.length == 0) {
            throw new MidiUnavailableException("No MIDI devices are available.");
        }

        if (options.deviceIndex != null) {
            if (options.deviceIndex < 0 || options.deviceIndex >= infos.length) {
                throw new IllegalArgumentException(
                        "MIDI device index " + options.deviceIndex + " is outside the range "
                                + "0-" + (infos.length - 1) + ".");
            }
            return infos[options.deviceIndex];
        }

        if (options.deviceName != null) {
            String wanted = options.deviceName.toLowerCase(Locale.ROOT);
            for (MidiDevice.Info info : infos) {
                if (info.getName().toLowerCase(Locale.ROOT).contains(wanted)) {
                    MidiDevice device = MidiSystem.getMidiDevice(info);
                    if (device.getMaxTransmitters() != 0) {
                        return info;
                    }
                }
            }
            throw new MidiUnavailableException(
                    "No input-capable MIDI device name contains: " + options.deviceName);
        }

        throw new IllegalArgumentException(
                "Choose an input device with --index or --name. Use --list to see MIDI devices.");
    }

    private static MidiDevice.Info resolveOutputDevice(MidiDevice.Info[] infos, Options options)
            throws MidiUnavailableException {
        if (infos.length == 0) {
            throw new MidiUnavailableException("No MIDI devices are available.");
        }

        if (options.outputDeviceIndex != null) {
            int index = options.outputDeviceIndex;
            if (index < 0 || index >= infos.length) {
                throw new IllegalArgumentException(
                        "MIDI output device index " + index + " is outside the range "
                                + "0-" + (infos.length - 1) + ".");
            }
            return resolveOutputInfo(infos[index]);
        }

        String wanted = options.outputDeviceName != null
                ? options.outputDeviceName
                : options.deviceName;
        if (wanted != null) {
            String wantedLower = wanted.toLowerCase(Locale.ROOT);
            for (MidiDevice.Info info : infos) {
                if (info.getName().toLowerCase(Locale.ROOT).contains(wantedLower)) {
                    try {
                        if (MidiSystem.getMidiDevice(info).getMaxReceivers() != 0) {
                            return info;
                        }
                    } catch (MidiUnavailableException exception) {
                        // Try the next matching device.
                    }
                }
            }
            throw new MidiUnavailableException(
                    "No output-capable MIDI device name contains: " + wanted);
        }

        throw new IllegalArgumentException(
                "Choose an output device with --output-index or --output-name.");
    }

    private static MidiDevice.Info resolveOutputInfo(MidiDevice.Info info)
            throws MidiUnavailableException {
        MidiDevice device = MidiSystem.getMidiDevice(info);
        if (device.getMaxReceivers() == 0) {
            throw new MidiUnavailableException(
                    "Device \"" + info.getName() + "\" is input-only and cannot receive outbound probes.");
        }
        return info;
    }

    private static void printDevices(MidiDevice.Info[] infos) {
        System.out.println("Available MIDI devices:");
        if (infos.length == 0) {
            System.out.println("  (none)");
            return;
        }

        for (int index = 0; index < infos.length; index++) {
            MidiDevice.Info info = infos[index];
            try {
                MidiDevice device = MidiSystem.getMidiDevice(info);
                String input = device.getMaxTransmitters() == 0 ? "" : " INPUT";
                String output = device.getMaxReceivers() == 0 ? "" : " OUTPUT";
                System.out.printf(
                        Locale.ROOT,
                        "  [%d] %s [%s%s] - %s%n",
                        index,
                        info.getName(),
                        input.trim(),
                        output,
                        info.getDescription());
            } catch (MidiUnavailableException exception) {
                System.out.printf(
                        Locale.ROOT,
                        "  [%d] %s [UNAVAILABLE] - %s%n",
                        index,
                        info.getName(),
                        exception.getMessage());
            }
        }
    }

    private static String messageType(MidiMessage message) {
        if (message instanceof SysexMessage) {
            return "SYSEX";
        }
        if (message instanceof ShortMessage) {
            return "SHORT";
        }
        return message.getClass().getSimpleName();
    }

    private static String messageStatus(MidiMessage message) {
        int status = message.getStatus() & 0xFF;
        if (message instanceof ShortMessage) {
            ShortMessage shortMessage = (ShortMessage) message;
            int channel = status >= 0x80 && status <= 0xEF
                    ? (status & 0x0F) + 1
                    : 0;
            if (channel > 0) {
                return String.format(Locale.ROOT, "status=0x%02X channel=%d", status, channel);
            }
        }
        return String.format(Locale.ROOT, "status=0x%02X", status);
    }

    private static String formatHex(byte[] data) {
        if (data.length == 0) {
            return "";
        }
        StringBuilder hex = new StringBuilder(data.length * 3);
        for (byte value : data) {
            if (hex.length() > 0) {
                hex.append(' ');
            }
            hex.append(String.format(Locale.ROOT, "%02X", value & 0xFF));
        }
        return hex.toString();
    }

    private static String describeSysex(byte[] data) {
        if (data.length < 7
                || (data[0] & 0xFF) != 0xF0
                || (data[1] & 0xFF) != 0x43
                || (data[data.length - 1] & 0xFF) != 0xF7) {
            return "decode=n/a";
        }

        int deviceChannel = (data[2] & 0x0F) + 1;
        int model = data[4] & 0xFF;

        if ((data[3] & 0xFF) == 0x3E
                && model == 0x1A
                && (data[5] & 0xFF) == 0x21
                && data.length >= 12) {
            int category = data[6] & 0x7F;
            int source = data[7] & 0x7F;
            int start = data[8] & 0x7F;
            int count = ((data[9] & 0x7F) << 7) | (data[10] & 0x7F);
            return String.format(
                    Locale.ROOT,
                    "decode=meter-request deviceChannel=%d model=0x1A category=%d source=%d start=%d count=%d",
                    deviceChannel,
                    category,
                    source,
                    start,
                    count);
        }

        return String.format(
                Locale.ROOT,
                "decode=other-yamaha deviceChannel=%d model=0x%02X subcommand=0x%02X",
                deviceChannel,
                model,
                data.length > 5 ? data[5] & 0xFF : 0);
    }

    private static final class Options {
        private final boolean listOnly;
        private final boolean sysexOnly;
        private final Integer deviceIndex;
        private final String deviceName;
        private final Integer outputDeviceIndex;
        private final String outputDeviceName;
        private final Path logPath;
        private final List<byte[]> sendHexes;
        private final int sendRepeats;
        private final int sendDelayMillis;
        private final int sendIntervalMillis;

        private Options(
                boolean listOnly,
                boolean sysexOnly,
                Integer deviceIndex,
                String deviceName,
                Integer outputDeviceIndex,
                String outputDeviceName,
                Path logPath,
                List<byte[]> sendHexes,
                int sendRepeats,
                int sendDelayMillis,
                int sendIntervalMillis) {
            this.listOnly = listOnly;
            this.sysexOnly = sysexOnly;
            this.deviceIndex = deviceIndex;
            this.deviceName = deviceName;
            this.outputDeviceIndex = outputDeviceIndex;
            this.outputDeviceName = outputDeviceName;
            this.logPath = logPath;
            this.sendHexes = sendHexes;
            this.sendRepeats = sendRepeats;
            this.sendDelayMillis = sendDelayMillis;
            this.sendIntervalMillis = sendIntervalMillis;
        }

        private static Options parse(String[] args) {
            boolean listOnly = false;
            boolean sysexOnly = false;
            Integer deviceIndex = null;
            String deviceName = null;
            Integer outputDeviceIndex = null;
            String outputDeviceName = null;
            Path logPath = null;
            List<byte[]> sendHexes = new ArrayList<>();
            int sendRepeats = 1;
            int sendDelayMillis = 0;
            int sendIntervalMillis = 250;
            List<String> positionals = new ArrayList<>();

            for (int index = 0; index < args.length; index++) {
                switch (args[index]) {
                    case "--list":
                    case "-l":
                        listOnly = true;
                        break;
                    case "--sysex-only":
                        sysexOnly = true;
                        break;
                    case "--index":
                    case "-i":
                        deviceIndex = Integer.parseInt(requireValue(args, ++index, "MIDI device index"));
                        break;
                    case "--name":
                    case "-n":
                        deviceName = requireValue(args, ++index, "MIDI device name");
                        break;
                    case "--output-index":
                        outputDeviceIndex = Integer.parseInt(
                                requireValue(args, ++index, "MIDI output device index"));
                        break;
                    case "--output-name":
                        outputDeviceName = requireValue(args, ++index, "MIDI output device name");
                        break;
                    case "--log":
                        logPath = Path.of(requireValue(args, ++index, "log file"));
                        break;
                    case "--send-hex":
                        sendHexes.add(parseHexBytes(requireValue(args, ++index, "SysEx hex")));
                        break;
                    case "--send-repeats":
                        sendRepeats = parsePositiveInt(
                                requireValue(args, ++index, "send repeat count"),
                                "send repeat count");
                        break;
                    case "--send-delay-ms":
                        sendDelayMillis = parseNonNegativeInt(
                                requireValue(args, ++index, "send delay"),
                                "send delay");
                        break;
                    case "--send-interval-ms":
                        sendIntervalMillis = parseNonNegativeInt(
                                requireValue(args, ++index, "send interval"),
                                "send interval");
                        break;
                    case "--help":
                    case "-h":
                        printUsage();
                        System.exit(0);
                        break;
                    default:
                        positionals.add(args[index]);
                        break;
                }
            }

            if (deviceIndex == null && deviceName == null && positionals.size() == 1) {
                try {
                    deviceIndex = Integer.parseInt(positionals.get(0));
                } catch (NumberFormatException ignored) {
                    deviceName = positionals.get(0);
                }
            } else if (positionals.size() > 1) {
                throw new IllegalArgumentException(
                        "Expected at most one positional MIDI device index or name.");
            }

            return new Options(
                    listOnly,
                    sysexOnly,
                    deviceIndex,
                    deviceName,
                    outputDeviceIndex,
                    outputDeviceName,
                    logPath,
                    sendHexes,
                    sendRepeats,
                    sendDelayMillis,
                    sendIntervalMillis);
        }

        private static String requireValue(String[] args, int index, String label) {
            if (index >= args.length) {
                throw new IllegalArgumentException("Missing value for " + label + ".");
            }
            return args[index];
        }
    }

    private static byte[] parseHexBytes(String text) {
        String[] tokens = text.trim().split("[\\s,]+");
        if (tokens.length == 0 || tokens[0].isEmpty()) {
            throw new IllegalArgumentException("SysEx hex cannot be empty.");
        }

        byte[] bytes = new byte[tokens.length];
        for (int index = 0; index < tokens.length; index++) {
            String token = tokens[index];
            if (token.startsWith("0x") || token.startsWith("0X")) {
                token = token.substring(2);
            }
            int value;
            try {
                value = Integer.parseInt(token, 16);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(
                        "Invalid SysEx hex byte: " + tokens[index],
                        exception);
            }
            if (value < 0 || value > 0xFF) {
                throw new IllegalArgumentException(
                        "SysEx hex byte is outside 0x00-0xFF: " + tokens[index]);
            }
            bytes[index] = (byte) value;
        }

        if ((bytes[0] & 0xFF) != 0xF0 || (bytes[bytes.length - 1] & 0xFF) != 0xF7) {
            throw new IllegalArgumentException(
                    "Outbound probe must be a complete SysEx message beginning with F0 and ending with F7.");
        }
        return bytes;
    }

    private static int parsePositiveInt(String text, String label) {
        int value = parseInt(text, label);
        if (value < 1) {
            throw new IllegalArgumentException(label + " must be at least 1.");
        }
        return value;
    }

    private static int parseNonNegativeInt(String text, String label) {
        int value = parseInt(text, label);
        if (value < 0) {
            throw new IllegalArgumentException(label + " cannot be negative.");
        }
        return value;
    }

    private static int parseInt(String text, String label) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid " + label + ": " + text, exception);
        }
    }

    private static void printUsage() {
        System.out.println("""
                StudioManagerSyncLearn - capture incoming MIDI for reverse engineering

                Usage:
                  StudioManagerSyncLearn --list
                  StudioManagerSyncLearn --index 3 [--sysex-only] [--log studio-manager-sync.log]
                  StudioManagerSyncLearn --name "loopMIDI" [--sysex-only] [--log studio-manager-sync.log]
                  StudioManagerSyncLearn --name "loopMIDI" --send-hex "F0 43 30 3E 1A 04 24 00 00 F7"

                Options:
                  --list, -l             List MIDI input/output devices
                  --index, -i <number>   Open device by index
                  --name, -n <text>      Open the first input-capable device whose name contains text
                  --output-index <number> Open a separate output-capable device by index
                  --output-name <text>   Open a separate output-capable device whose name contains text
                  --sysex-only           Ignore channel and control MIDI; log only SysEx
                  --log <file>           Append timestamped captured messages to a file
                  --send-hex <hex>       Send one complete F0...F7 probe; may be repeated
                  --send-repeats <n>     Repeat the outbound probe sequence (default: 1)
                  --send-delay-ms <n>    Delay before the first outbound probe (default: 0)
                  --send-interval-ms <n> Interval between/after outbound probes (default: 250)
                  --help, -h             Print this help
                """);
    }
}
