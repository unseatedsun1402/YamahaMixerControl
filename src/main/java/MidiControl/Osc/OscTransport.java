package MidiControl.Osc;

import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import MidiControl.DeskDiscovery.DeskProfile;
import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class OscTransport implements AutoCloseable {
  private static final Logger logger = Logger.getLogger(OscTransport.class.getName());
  private static final Pattern ADDRESS_PLACEHOLDER =
      Pattern.compile("\\{([A-Za-z][A-Za-z0-9_]*)\\}");

  private final DeskProfile profile;
  private volatile CanonicalRegistry registry;
  private DatagramSocket socket;
  private InetAddress remoteAddress;
  private int remotePort;
  private Thread receiveThread;
  private ScheduledExecutorService leaseExecutor;
  private volatile ConnectionStatus connectionStatus = ConnectionStatus.DISCONNECTED;
  private final Object connectionLock = new Object();
  private String lastXinfoResponse;
  private long lastXinfoTimestamp;

  public OscTransport(DeskProfile profile, CanonicalRegistry registry) {
    this.profile = profile;
    this.registry = registry;
  }

  public enum ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    VERIFIED,
    UNREACHABLE
  }

  public synchronized void open(String host, Integer port) throws IOException {
    close();
    synchronized (connectionLock) {
      connectionStatus = ConnectionStatus.CONNECTING;
      lastXinfoResponse = null;
      lastXinfoTimestamp = 0;
    }

    remoteAddress = InetAddress.getByName(host);
    remotePort = port == null ? profile.protocol.port : port;
    socket = new DatagramSocket();
    socket.setSoTimeout(1000);

    receiveThread = new Thread(this::receiveLoop, "X32-OSC-Receive");
    receiveThread.setDaemon(true);
    receiveThread.start();

    // Send initial /xinfo to verify connection
    try {
      sendMessage(profile.protocol.serverExtendedInfoAddress, List.of());
      synchronized (connectionLock) {
        connectionStatus = ConnectionStatus.CONNECTED;
      }
      logger.info(
          "OSC connection opened to " + host + ":" + remotePort + ", waiting for /xinfo response");
    } catch (IOException exception) {
      synchronized (connectionLock) {
        connectionStatus = ConnectionStatus.UNREACHABLE;
      }
      throw new IOException("Failed to send initial /xinfo to verify X32 connection", exception);
    }

    leaseExecutor = Executors.newSingleThreadScheduledExecutor();
    leaseExecutor.scheduleAtFixedRate(
        () -> {
          try {
            sendMessage(profile.protocol.remoteUpdates.address, List.of());
          } catch (IOException exception) {
            logger.log(Level.WARNING, "Failed to renew OSC remote updates", exception);
          }
        },
        0,
        Math.max(1, profile.protocol.remoteUpdates.leaseSeconds / 2),
        TimeUnit.SECONDS);
  }

  public synchronized boolean isOpen() {
    return socket != null && !socket.isClosed();
  }

  public ConnectionStatus getConnectionStatus() {
    return connectionStatus;
  }

  public String getLastXinfoResponse() {
    return lastXinfoResponse;
  }

  public long getLastXinfoTimestamp() {
    return lastXinfoTimestamp;
  }

  public boolean waitForVerification(long timeoutMs) throws InterruptedException {
    long deadline = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < deadline) {
      synchronized (connectionLock) {
        if (connectionStatus == ConnectionStatus.VERIFIED) {
          return true;
        }
        if (connectionStatus == ConnectionStatus.UNREACHABLE) {
          return false;
        }
      }
      Thread.sleep(100);
    }
    return false;
  }

  public void setRegistry(CanonicalRegistry registry) {
    this.registry = registry;
  }

  public synchronized void close() {
    synchronized (connectionLock) {
      connectionStatus = ConnectionStatus.DISCONNECTED;
      lastXinfoResponse = null;
      lastXinfoTimestamp = 0;
    }
    if (leaseExecutor != null) {
      leaseExecutor.shutdownNow();
      leaseExecutor = null;
    }
    if (socket != null) {
      socket.close();
      socket = null;
    }
    remoteAddress = null;
  }

  public synchronized void sendMessage(String address, List<Object> arguments) throws IOException {
    if (!isOpen()) {
      throw new IOException("OSC connection is not open");
    }
    byte[] packet = encodePacket(address, arguments);
    DatagramPacket datagram = new DatagramPacket(packet, packet.length, remoteAddress, remotePort);
    socket.send(datagram);
  }

  public void sendControl(ControlInstance control, int value) {
    if (!isOpen()) {
      return;
    }

    String canonicalId = control.getCanonicalId();
    JsonObject binding = findBinding(canonicalId);
    if (binding == null) {
      return;
    }

    AddressValues addressValues = resolveAddress(binding, canonicalId);
    if (addressValues == null) {
      return;
    }

    JsonObject write = binding.getAsJsonObject("write");
    String typeTag = write.get("typeTag").getAsString();
    try {
      if ("i".equals(typeTag)) {
        sendMessage(addressValues.address, List.of(value == 0 ? 0 : 1));
      } else {
        sendMessage(addressValues.address, List.of(normalizeControlValue(control, value)));
      }
    } catch (IOException exception) {
      logger.log(Level.WARNING, "Failed to send OSC control " + canonicalId, exception);
    }
  }

  public void requestControl(ControlInstance control) {
    if (!isOpen()) {
      return;
    }

    JsonObject binding = findBinding(control.getCanonicalId());
    if (binding == null) {
      logger.warning("No OSC binding for requested control " + control.getCanonicalId());
      return;
    }

    AddressValues addressValues = resolveAddress(binding, control.getCanonicalId());
    if (addressValues == null) {
      logger.warning("Could not resolve OSC read address for " + control.getCanonicalId());
      return;
    }

    try {
      sendMessage(addressValues.address, List.of());
    } catch (IOException exception) {
      logger.log(
          Level.WARNING, "Failed to request OSC control " + control.getCanonicalId(), exception);
    }
  }

  public static float normalizeControlValue(ControlInstance control, int value) {
    int minimum = control.getMin();
    int maximum = control.getMax();
    if (maximum == minimum) {
      return 0.0f;
    }
    double normalized = (double) (value - minimum) / (maximum - minimum);
    return (float) Math.max(0.0d, Math.min(1.0d, normalized));
  }

  public static int denormalizeControlValue(ControlInstance control, float value) {
    double normalized = Math.max(0.0d, Math.min(1.0d, value));
    int result =
        (int)
            Math.round(
                control.getMin() + normalized * (control.getMax() - control.getMin()) + 0.000001d);
    return Math.max(control.getMin(), Math.min(control.getMax(), result));
  }

  public static byte[] encodePacket(String address, List<Object> arguments) {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    writeBytes(output, address.getBytes(StandardCharsets.UTF_8));

    StringBuilder typeTags = new StringBuilder(",");
    for (Object argument : arguments) {
      if (argument instanceof Integer) {
        typeTags.append('i');
      } else if (argument instanceof Float || argument instanceof Double) {
        typeTags.append('f');
      } else if (argument instanceof String) {
        typeTags.append('s');
      } else {
        throw new IllegalArgumentException("Unsupported OSC argument: " + argument);
      }
    }
    writeBytes(output, typeTags.toString().getBytes(StandardCharsets.US_ASCII));

    for (Object argument : arguments) {
      if (argument instanceof Integer) {
        output.write(ByteBuffer.allocate(4).putInt((Integer) argument).array(), 0, 4);
      } else if (argument instanceof Float) {
        output.write(ByteBuffer.allocate(4).putFloat((Float) argument).array(), 0, 4);
      } else if (argument instanceof Double) {
        output.write(
            ByteBuffer.allocate(4).putFloat(((Double) argument).floatValue()).array(), 0, 4);
      } else if (argument instanceof String) {
        writeBytes(output, ((String) argument).getBytes(StandardCharsets.UTF_8));
      }
    }
    return output.toByteArray();
  }

  private void receiveLoop() {
    byte[] buffer = new byte[65535];
    while (isOpen()) {
      DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
      try {
        socket.receive(packet);
        decodePacket(packet.getData(), packet.getLength());
      } catch (java.net.SocketTimeoutException ignored) {
      } catch (IOException exception) {
        if (isOpen()) {
          logger.log(Level.WARNING, "OSC receive failed", exception);
        }
      }
    }
  }

  private void decodePacket(byte[] data, int length) {
    try {
      DecodedPacket packet = decodePacketBytes(data, length);
      if (packet.address == null) {
        return;
      }

      // Handle /xinfo responses for connection verification
      if (profile.protocol.serverExtendedInfoAddress.equals(packet.address)) {
        synchronized (connectionLock) {
          connectionStatus = ConnectionStatus.VERIFIED;
          lastXinfoResponse = packet.arguments.toString();
          lastXinfoTimestamp = System.currentTimeMillis();
          logger.info("Received /xinfo response from X32: " + lastXinfoResponse);
        }
        return;
      }

      ControlInstance control = resolveControl(packet.address);
      if (control == null || packet.arguments.isEmpty()) {
        return;
      }
      Object argument = packet.arguments.get(0);
      if (argument instanceof Integer) {
        control.beginProbeResponse();
        try {
          control.updateValue((Integer) argument);
        } finally {
          control.endProbeResponse();
        }
      } else if (argument instanceof Float) {
        int value = denormalizeControlValue(control, (Float) argument);
        control.beginProbeResponse();
        try {
          control.updateValue(value);
        } finally {
          control.endProbeResponse();
        }
      }
    } catch (IllegalArgumentException exception) {
      logger.log(Level.FINE, "Ignored OSC packet: " + exception.getMessage());
    }
  }

  public static DecodedPacket decodePacketBytes(byte[] data, int length) {
    if (length < 4) {
      throw new IllegalArgumentException("OSC packet is too short");
    }
    ByteBuffer buffer = ByteBuffer.wrap(data, 0, length);
    String address = readString(buffer);
    String typeTags = readString(buffer);
    if (!typeTags.startsWith(",")) {
      throw new IllegalArgumentException("OSC type tags are missing");
    }

    List<Object> arguments = new ArrayList<>();
    for (int index = 1; index < typeTags.length(); index++) {
      char type = typeTags.charAt(index);
      if (type == 'i') {
        arguments.add(buffer.getInt());
      } else if (type == 'f') {
        arguments.add(buffer.getFloat());
      } else if (type == 's') {
        arguments.add(readString(buffer));
      } else {
        throw new IllegalArgumentException("Unsupported OSC type tag: " + type);
      }
    }
    return new DecodedPacket(address, arguments);
  }

  private ControlInstance resolveControl(String address) {
    for (JsonObject binding : profile.bindings) {
      AddressValues values = matchAddress(binding, address);
      if (values == null) {
        continue;
      }
      return registry.resolveCanonicalId(buildCanonicalId(binding, values.channel, values.send));
    }
    return null;
  }

  private JsonObject findBinding(String canonicalId) {
    for (JsonObject binding : profile.bindings) {
      AddressValues values = resolveAddress(binding, canonicalId);
      if (values != null) {
        return binding;
      }
    }
    return null;
  }

  private AddressValues resolveAddress(JsonObject binding, String canonicalId) {
    String canonicalTemplate = binding.get("canonicalIdTemplate").getAsString();
    Matcher matcher = matchTemplate(canonicalTemplate, canonicalId);
    if (matcher == null) {
      return null;
    }

    int channel = -1;
    Integer send = null;
    Matcher placeholders = ADDRESS_PLACEHOLDER.matcher(canonicalTemplate);
    int capture = 0;
    while (placeholders.find()) {
      int value = Integer.parseInt(matcher.group(++capture));
      if ("channel".equals(placeholders.group(1))) {
        channel = value;
      } else if ("send".equals(placeholders.group(1))) {
        send = value;
      }
    }
    if (channel < 0) {
      return null;
    }

    String address = binding.get("addressTemplate").getAsString();
    address = address.replace("{channel}", formatDimension("channel", channel));
    if (send != null) {
      address = address.replace("{send}", formatDimension("send", send));
    }

    return new AddressValues(address, channel, send);
  }

  private Matcher matchTemplate(String template, String value) {
    Matcher placeholders = ADDRESS_PLACEHOLDER.matcher(template);
    StringBuilder regex = new StringBuilder("^");
    int start = 0;
    while (placeholders.find()) {
      regex.append(Pattern.quote(template.substring(start, placeholders.start())));
      regex.append("(\\d+)");
      start = placeholders.end();
    }
    regex.append(Pattern.quote(template.substring(start))).append("$");
    Matcher matcher = Pattern.compile(regex.toString()).matcher(value);
    return matcher.matches() ? matcher : null;
  }

  private String formatDimension(String name, int sourceValue) {
    DeskProfile.Dimension dimension = profile.dimensions.get(name);
    int targetValue = sourceValue + dimension.offset;
    if ("02d".equals(dimension.format)) {
      return String.format(Locale.ROOT, "%02d", targetValue);
    }
    return Integer.toString(targetValue);
  }

  private AddressValues matchAddress(JsonObject binding, String address) {
    String template = binding.get("addressTemplate").getAsString();
    Pattern pattern =
        Pattern.compile(
            template.replace("{channel}", "(\\d{1,2})").replace("{send}", "(\\d{1,2})") + "$");
    Matcher matcher = pattern.matcher(address);
    if (!matcher.matches()) {
      return null;
    }

    int placeholderCount = 0;
    int channel = 0;
    Integer send = null;
    if (template.contains("{channel}")) {
      channel = Integer.parseInt(matcher.group(++placeholderCount));
    }
    if (template.contains("{send}")) {
      send = Integer.parseInt(matcher.group(++placeholderCount));
    }
    return new AddressValues(address, channel, send);
  }

  private String buildCanonicalId(JsonObject binding, int channel, Integer send) {
    if (channel < 1) {
      return null;
    }
    String canonicalTemplate = binding.get("canonicalIdTemplate").getAsString();
    String canonicalId = canonicalTemplate.replace("{channel}", Integer.toString(channel - 1));
    if (send != null) {
      canonicalId = canonicalId.replace("{send}", Integer.toString(send));
    }
    return ADDRESS_PLACEHOLDER.matcher(canonicalId).find() ? null : canonicalId;
  }

  private static void writeBytes(ByteArrayOutputStream output, byte[] bytes) {
    output.write(bytes, 0, bytes.length);
    output.write(0);
    int paddedLength = bytes.length + 1;
    int padding = (4 - (paddedLength % 4)) % 4;
    for (int index = 0; index < padding; index++) {
      output.write(0);
    }
  }

  private static String readString(ByteBuffer buffer) {
    int start = buffer.position();
    int end = start;
    while (end < buffer.limit() && buffer.get(end) != 0) {
      end++;
    }
    byte[] bytes = new byte[end - start];
    if (bytes.length > 0) {
      buffer.position(start);
      buffer.get(bytes);
    }
    int nextPosition = end + 1;
    nextPosition = (nextPosition + 3) & ~3;
    buffer.position(Math.min(nextPosition, buffer.limit()));
    return new String(bytes, StandardCharsets.UTF_8);
  }

  public static final class DecodedPacket {
    public final String address;
    public final List<Object> arguments;

    DecodedPacket(String address, List<Object> arguments) {
      this.address = address;
      this.arguments = arguments;
    }
  }

  private static final class AddressValues {
    final String address;
    final int channel;
    final Integer send;

    AddressValues(String address, int channel, Integer send) {
      this.address = address;
      this.channel = channel;
      this.send = send;
    }
  }
}
