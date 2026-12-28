package MidiControl.MidiDeviceManager;

import MidiControl.SysexUtils.MappingFiles;
import MidiControl.SystemTools.ConfigDirectoryProvider;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Logger;

public class ServerSettings implements Settings {
  private static Logger logger = Logger.getLogger(ServerSettings.class.getName());
  private static final String SETTINGS_DIR = "MidiControl";
  private static String savePath;
  private static String backupSavePath;
  private static String cache = null;
  private static final Object SETTINGS_LOCK = new Object();

  public int inputDeviceIndex = -1;
  public String inputDeviceName;
  public int outputDeviceIndex = -1;
  public String outputDeviceName;

  public String consoleMappingsPath;
  private String consoleName;
  public String preferredHostAddress;
  public String oscHostAddress;
  public int oscPort = 10023;
  public int inputMidiChannel = -1;
  public int outputMidiChannel = -1;
  public String transportMode = TransportMode.SYSEX.name();

  public ServerSettings() {
    loadSettings();
  }

  static {
    String configPath = ConfigDirectoryProvider.getConfigPath(SETTINGS_DIR);
    String settingsName = "settings.conf";
    savePath = configPath + "\\" + settingsName;
    if (System.getProperty("os.name").toLowerCase().contains("win"))
      savePath = configPath + "\\" + settingsName;
    backupSavePath = savePath + ".bak";
    logger.info(String.format("Save path for settings.conf: %s", savePath));
  }

  public static String getSavePath() {
    return savePath;
  }

  public static void setSavePathForTests(String path) {
    synchronized (SETTINGS_LOCK) {
      savePath = path;
      backupSavePath = path + ".bak";
      cache = null;
    }
  }

  public static void restoreSavePath(String path) {
    setSavePathForTests(path);
  }

  @Override
  public synchronized String getSettings() {
    synchronized (SETTINGS_LOCK) {
      logger.info(String.format("Reading settings from save path: %s", savePath));
      try {
        Path path = Path.of(savePath);
        if (Files.isRegularFile(path) && Files.size(path) > 0) {
          String contents = Files.readString(path, StandardCharsets.UTF_8).trim();
          if (!contents.isEmpty()) {
            return contents;
          }
        }

        Path backup = Path.of(backupSavePath);
        if (Files.isRegularFile(backup) && Files.size(backup) > 0) {
          String contents = Files.readString(backup, StandardCharsets.UTF_8).trim();
          if (!contents.isEmpty()) {
            logger.warning("Primary settings file is empty; recovered settings from backup");
            return contents;
          }
        }

        if (cache != null && !cache.isBlank()) {
          logger.warning("Settings file is empty; using in-memory settings cache");
          return cache;
        }
        return "";
      } catch (IOException e) {
        logger.warning("Failed to open " + savePath);
        return "empty";
      }
    }
  }

  public synchronized void loadSettings() {
    synchronized (SETTINGS_LOCK) {
      inputDeviceIndex = -1;
      inputDeviceName = null;
      outputDeviceIndex = -1;
      outputDeviceName = null;
      consoleName = null;
      preferredHostAddress = null;
      oscHostAddress = null;
      oscPort = 10023;
      consoleMappingsPath = null;
      inputMidiChannel = -1;
      outputMidiChannel = -1;
      transportMode = TransportMode.SYSEX.name();

      String json = getSettings();

      if ("empty".equals(json)) {
        logger.warning("Loading settings failed");
        cache = null;
        return;
      }

      if (json == null || json.trim().isEmpty()) {
        logger.warning("Settings file is empty");
        cache = null;
        return;
      }

      cache = json;

      try {

        JsonObject loadedSettings = new Gson().fromJson(cache, JsonObject.class);

        if (loadedSettings == null) {
          logger.warning("Settings file contains no JSON object");
          return;
        }

        inputDeviceIndex =
            loadedSettings.has("inputDeviceIndex")
                ? loadedSettings.get("inputDeviceIndex").getAsInt()
                : -1;

        outputDeviceIndex =
            loadedSettings.has("outputDeviceIndex")
                ? loadedSettings.get("outputDeviceIndex").getAsInt()
                : -1;

        inputDeviceName =
            loadedSettings.has("inputDeviceName")
                ? loadedSettings.get("inputDeviceName").getAsString()
                : null;

        outputDeviceName =
            loadedSettings.has("outputDeviceName")
                ? loadedSettings.get("outputDeviceName").getAsString()
                : null;

        consoleName =
            loadedSettings.has("consoleName")
                ? loadedSettings.get("consoleName").getAsString()
                : null;

        preferredHostAddress =
            loadedSettings.has("preferredHostAddress")
                ? loadedSettings.get("preferredHostAddress").getAsString()
                : null;
        oscHostAddress =
            loadedSettings.has("oscHostAddress")
                ? loadedSettings.get("oscHostAddress").getAsString()
                : null;
        oscPort =
            loadedSettings.has("oscPort")
                ? loadedSettings.get("oscPort").getAsInt()
                : 10023;

        consoleMappingsPath =
            loadedSettings.has("consoleMappingsPath")
                ? loadedSettings.get("consoleMappingsPath").getAsString()
                : null;

        inputMidiChannel =
            loadedSettings.has("inputMidiChannel")
                ? normalizeInputChannel(loadedSettings.get("inputMidiChannel").getAsInt())
                : -1;

        outputMidiChannel =
            loadedSettings.has("outputMidiChannel")
                ? normalizeOutputChannel(loadedSettings.get("outputMidiChannel").getAsInt())
                : -1;
        transportMode =
            loadedSettings.has("transportMode")
                ? normalizeTransportMode(loadedSettings.get("transportMode").getAsString())
                : TransportMode.SYSEX.name();

      } catch (Exception e) {

        logger.warning(String.format("Failed to parse settings file: %s", e.getMessage()));

        cache = null;
      }
    }
  }

  public void reloadSettings() {
    loadSettings();
  }

  public String getOutputDeviceName() {
    return (this.outputDeviceName != null) ? this.outputDeviceName : "empty";
  }

  public String getInputDeviceName() {
    return (this.inputDeviceName != null) ? this.inputDeviceName : "empty";
  }

  public int getOutputDeviceIndex() {
    return (this.outputDeviceIndex != -1) ? this.outputDeviceIndex : -1;
  }

  public int getInputDeviceIndex() {
    return (this.inputDeviceIndex != -1) ? this.inputDeviceIndex : -1;
  }

  public String getConsoleMappingsFilePath() {
    return (this.consoleMappingsPath != null) ? this.consoleMappingsPath : "empty";
  }

  public String getConsoleName() {
    return (this.consoleName != null) ? this.consoleName : "empty";
  }

  public String getOscHostAddress() {
    return oscHostAddress;
  }

  public int getOscPort() {
    return oscPort;
  }

  public void setOscHostAddress(String oscHostAddress) {
    this.oscHostAddress = oscHostAddress;
  }

  public void setOscPort(int oscPort) {
    this.oscPort = oscPort;
  }

  public String getPreferredHostAddress() {
    return preferredHostAddress;
  }

  public int getInputMidiChannel() {
    return inputMidiChannel;
  }

  public int getOutputMidiChannel() {
    return outputMidiChannel;
  }

  public String getTransportMode() {
    return transportMode;
  }

  public void setTransportMode(TransportMode transportMode) {
    this.transportMode = transportMode == null ? TransportMode.SYSEX.name() : transportMode.name();
  }

  private String normalizeTransportMode(String value) {
    try {
      return TransportMode.valueOf(value.trim().toUpperCase()).name();
    } catch (RuntimeException error) {
      return TransportMode.SYSEX.name();
    }
  }

  public void setMidiChannels(int inputMidiChannel, int outputMidiChannel) {
    this.inputMidiChannel = normalizeInputChannel(inputMidiChannel);
    this.outputMidiChannel = normalizeOutputChannel(outputMidiChannel);
  }

  private int normalizeInputChannel(int channel) {
    return channel < 0 ? -1 : Math.min(15, Math.max(0, channel));
  }

  private int normalizeOutputChannel(int channel) {
    return channel < 0 ? -1 : Math.min(15, Math.max(0, channel));
  }

  public void setPreferredHostAddress(String preferredHostAddress) {
    this.preferredHostAddress = preferredHostAddress;
  }

  public void newSettings(
      int inputIndex, String inputName, int outputIndex, String outputName, String consoleName) {
    this.inputDeviceIndex = inputIndex;
    this.inputDeviceName = inputName;
    this.outputDeviceIndex = outputIndex;
    this.outputDeviceName = outputName;
    this.consoleName = consoleName;
    String path;
    if ("behringer.x32.osc".equals(consoleName)) {
      path = "MidiControl/profiles/behringer_x32_osc.json";
    } else {
      path =
          (MappingFiles.getFilePathByKey(consoleName) != null)
              ? MappingFiles.getFilePathByKey(consoleName)
              : "empty";
    }
    this.consoleMappingsPath = path;
  }

  public synchronized boolean saveSettings() {
    synchronized (SETTINGS_LOCK) {
      String toSave = toJson();
      try {
        new Gson().fromJson(toSave, JsonObject.class);
      } catch (JsonSyntaxException e) {
        logger.severe(String.format("Settings json is invalid %e", e));
        return false;
      }

      logger.info(String.format("Saving settings: %s", toSave));
      if (consoleName == null && preferredHostAddress == null) {
        logger.warning("Cannot save settings - console name and preferred host are empty");
        return false;
      }

      if (evalSettings(toSave)) {
        logger.info("Settings have the same data, nothing new to write");
        return true;
      }

      logger.info(String.format("Writing settings to %s", savePath));

      Path destination = Path.of(savePath);
      Path temporary = null;
      try {
        Files.createDirectories(destination.getParent());
        temporary = Files.createTempFile(destination.getParent(), "settings-", ".tmp");
        Files.writeString(temporary, toSave, StandardCharsets.UTF_8);
        try {
          Files.move(
              temporary,
              destination,
              StandardCopyOption.REPLACE_EXISTING,
              StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
          Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
      } catch (IOException e) {
        logger.severe("An io error occurred while writing to the settings file: " + e.getMessage());
        return false;
      } finally {
        if (temporary != null) {
          try {
            Files.deleteIfExists(temporary);
          } catch (IOException ignored) {
            // The temporary file is already best-effort cleaned up.
          }
        }
      }

      String written = getSettings();

      if (!toSave.equals(written)) {
        logger.severe("Settings save verification failed");
        logger.severe("Expected: " + toSave);
        logger.severe("Actual  : " + written);
        return false;
      }

      cache = toSave;
      try {
        Files.copy(destination, Path.of(backupSavePath), StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException e) {
        logger.warning("Failed to create settings backup: " + e.getMessage());
      }
      logger.info("Written new settings to: " + savePath);
      return true;
    }
  }

  public String toJson() {
    JsonObject json = new JsonObject();
    json.addProperty("timestamp", java.time.Instant.now().toString());
    if (inputDeviceName != null) {
      json.addProperty("inputDeviceName", inputDeviceName);
    }
    json.addProperty("inputDeviceIndex", inputDeviceIndex);
    if (outputDeviceName != null) {
      json.addProperty("outputDeviceName", outputDeviceName);
    }
    json.addProperty("outputDeviceIndex", outputDeviceIndex);
    if (consoleName != null) {
      json.addProperty("consoleName", consoleName);
    }
    if (consoleMappingsPath != null) {
      json.addProperty("consoleMappingsPath", consoleMappingsPath);
    }
    if (preferredHostAddress != null) {
      json.addProperty("preferredHostAddress", preferredHostAddress);
    }
    if (oscHostAddress != null) {
      json.addProperty("oscHostAddress", oscHostAddress);
    }
    json.addProperty("oscPort", oscPort);
    json.addProperty("inputMidiChannel", inputMidiChannel);
    json.addProperty("outputMidiChannel", outputMidiChannel);
    json.addProperty("transportMode", transportMode);
    return new Gson().toJson(json);
  }

  public synchronized boolean evalSettings(String json) {
    synchronized (SETTINGS_LOCK) {
      try {
        Gson gson = new Gson();
        JsonObject expected = gson.fromJson(json, JsonObject.class); // evaluate
        String actualJson = getSettings();
        if (actualJson == null || actualJson.isBlank() || "empty".equals(actualJson)) {
          return false;
        }
        JsonObject actual = gson.fromJson(actualJson, JsonObject.class);
        if (expected == null || actual == null) {
          return false;
        }
        expected.remove("timestamp");
        actual.remove("timestamp");
        return expected.equals(actual);

      } catch (Exception e) {
        logger.warning(
            "Json comparision check to see if current settings have changed has failed" + e);
        return false;
      }
    }
  }

  public static void clearCache() {
    synchronized (SETTINGS_LOCK) {
      cache = null;
      logger.info("Cache cleared manually");
    }
  }
}
