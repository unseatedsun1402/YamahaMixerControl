package MidiControl.DeskDiscovery;

import MidiControl.Controls.CanonicalControlDefinition;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;

public class DeskProfile {
  public String schemaVersion;
  public String profileId;
  public String displayName;
  public Device device;
  public Protocol protocol;
  public Map<String, Dimension> dimensions;
  public Map<String, ValueCodec> valueCodecs;
  public List<CanonicalControlDefinition> canonicalControls;
  public List<JsonObject> bindings;

  public static class Device {
    public String manufacturer;
    public String model;
    public List<String> compatibleFamilies;
    public String minimumFirmware;
  }

  public static class Protocol {
    public String name;
    public String transport;
    public int port;
    public String oscVersion;
    public String serverInfoAddress;
    public String serverExtendedInfoAddress;
    public RemoteUpdates remoteUpdates;
  }

  public static class RemoteUpdates {
    public String address;
    public int leaseSeconds;
    public int maximumClients;
  }

  public static class Dimension {
    public String sourceField;
    public int sourceMinimum;
    public int sourceMaximum;
    public int offset;
    public int targetMinimum;
    public int targetMaximum;
    public String format;
  }

  public static class ValueCodec {
    public String oscTypeTag;
    public String input;
    public List<Double> clamp;
    public Integer falseValue;
    public Integer trueValue;
    public String targetQuantization;
  }
}
