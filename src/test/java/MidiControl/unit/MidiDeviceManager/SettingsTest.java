package MidiControl.unit.MidiDeviceManager;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.MidiDeviceManager.ServerSettings;
import MidiControl.MidiDeviceManager.Settings;
import MidiControl.MidiDeviceManager.TransportMode;
import MidiControl.SysexUtils.MappingFiles;
import com.google.gson.*;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
public class SettingsTest {
  @TempDir Path tempDir;
  private String originalSavePath;

  @BeforeEach
  void isolateSettingsFile() {
    originalSavePath = ServerSettings.getSavePath();
    ServerSettings.setSavePathForTests(tempDir.resolve("settings.conf").toString());
  }

  @AfterEach
  void restoreSettingsFile() {
    ServerSettings.restoreSavePath(originalSavePath);
  }

  @Test
  public void testSettingsInstatiate() {
    Settings settings = new ServerSettings();
    assertInstanceOf(Settings.class, settings);
  }

  @Test
  public void testSettingsIsPopulated() {
    Settings settings = new ServerSettings();
    assertInstanceOf(Settings.class, settings);

    int mockInDeviceIndex = 0;
    int mockOutDeviceIndex = 1;
    String mockInDeviceName = "testinput";
    String mockOutDeviceName = "testoutput";
    String testConsoleName = "YAMAHA_01V96I";

    settings.newSettings(
        mockInDeviceIndex,
        mockInDeviceName,
        mockOutDeviceIndex,
        mockOutDeviceName,
        testConsoleName);

    String getSettings = settings.toJson();
    Gson gson = new Gson();
    JsonObject parsedJson = gson.fromJson(getSettings, JsonObject.class);

    assertEquals(mockInDeviceName, parsedJson.get("inputDeviceName").getAsString());
    assertEquals(mockOutDeviceName, parsedJson.get("outputDeviceName").getAsString());
    assertEquals(mockInDeviceIndex, parsedJson.get("inputDeviceIndex").getAsInt());
    assertEquals(mockOutDeviceIndex, parsedJson.get("outputDeviceIndex").getAsInt());
    assertEquals(testConsoleName, parsedJson.get("consoleName").getAsString());
    assertEquals(
        MappingFiles.getFilePathByKey(testConsoleName),
        parsedJson.get("consoleMappingsPath").getAsString());
  }

  @Test
  public void testTransportModePersistsInSettings() {
    ServerSettings settings = new ServerSettings();
    settings.newSettings(
        0, "testinput", 1, "testoutput", "YAMAHA_M7CL");
    settings.setTransportMode(TransportMode.NRPN);

    assertTrue(settings.saveSettings());

    ServerSettings reloaded = new ServerSettings();
    assertEquals(TransportMode.NRPN.name(), reloaded.getTransportMode());
  }

  @Test
  public void testSaveWhenEmptyFails() {
    ServerSettings.clearCache();
    File file = new File(ServerSettings.getSavePath());
    if (file.exists()) {
      file.delete();
      System.out.println("file deleted " + file.getAbsolutePath());
    }

    assertFalse(new ServerSettings().saveSettings());
  }

  @Test
  public void testSaveWhenPopulatedSucceeds() {
    Settings settings = new ServerSettings();
    assertInstanceOf(Settings.class, settings);

    int mockInDeviceIndex = 0;
    int mockOutDeviceIndex = 1;
    String mockInDeviceName = "testinput";
    String mockOutDeviceName = "testoutput";
    String testConsoleName = "testConsole";

    File testFile = new File(ServerSettings.getSavePath());

    settings.newSettings(
        mockInDeviceIndex,
        mockInDeviceName,
        mockOutDeviceIndex,
        mockOutDeviceName,
        testConsoleName);
    if (testFile.exists()) {
      testFile.delete();
    }
    assertTrue(settings.saveSettings());
  }

  @Test
  public void testGetSavePath() {
    assertDoesNotThrow(() -> ServerSettings.getSavePath());
  }

  @Test
  public void testLoadingPreviousSettings() {
    Settings settings = new ServerSettings();
    assertInstanceOf(Settings.class, settings);

    int mockInDeviceIndex = 0;
    int mockOutDeviceIndex = 1;
    String mockInDeviceName = "testinput";
    String mockOutDeviceName = "testoutput";
    String testConsoleName = "testConsole";

    settings.newSettings(
        mockInDeviceIndex,
        mockInDeviceName,
        mockOutDeviceIndex,
        mockOutDeviceName,
        testConsoleName);
    settings.saveSettings();

    assertDoesNotThrow(
        () -> new Gson().fromJson(new ServerSettings().getSettings(), JsonObject.class));
  }

  @Test
  public void testCheckSettingsAreTheSame() {
    Settings settings = new ServerSettings();
    assertInstanceOf(Settings.class, settings);

    int mockInDeviceIndex = 0;
    int mockOutDeviceIndex = 1;
    String mockInDeviceName = "testinput";
    String mockOutDeviceName = "testoutput";
    String testConsoleName = "testConsole";

    settings.newSettings(
        mockInDeviceIndex,
        mockInDeviceName,
        mockOutDeviceIndex,
        mockOutDeviceName,
        testConsoleName);
    settings.saveSettings();
    assertTrue(settings.evalSettings(settings.toJson()));
  }

  @Test
  public void testCheckSettingsAreDifferent() {
    Settings settings = new ServerSettings();
    assertInstanceOf(Settings.class, settings);

    int mockInDeviceIndex = 0;
    int mockOutDeviceIndex = 1;
    String mockInDeviceName = "testinput";
    String mockOutDeviceName = "testoutput";
    String testConsoleName = "testConsole";

    String testJson =
        "{\"timestamp\":\"notImportant\",\"inputDeviceName\":\"Yamaha 01V96i-1\",\"inputDeviceIndex\":13,"
            + "\"outputDeviceName\":\"Yamaha 01V96i-1\",\"outputDeviceIndex\":4,\"consoleName\":"
            + "\"YAMAHA_01V96I\",\"consoleMappingsPath\":\"MidiControl/01v96i_sysex_mappings.json\"}";

    settings.newSettings(
        mockInDeviceIndex,
        mockInDeviceName,
        mockOutDeviceIndex,
        mockOutDeviceName,
        testConsoleName);
    assertFalse(settings.evalSettings(testJson));
  }

  @Test
  public void testDeviceGetters() {
    Settings settings = new ServerSettings();
    assertInstanceOf(Settings.class, settings);

    int mockInDeviceIndex = 0;
    int mockOutDeviceIndex = 1;
    String mockInDeviceName = "testinput";
    String mockOutDeviceName = "testoutput";
    String testConsoleName = "testConsole";

    File testFile = new File(ServerSettings.getSavePath());

    settings.newSettings(
        mockInDeviceIndex,
        mockInDeviceName,
        mockOutDeviceIndex,
        mockOutDeviceName,
        testConsoleName);
    if (testFile.exists()) {
      testFile.delete();
    }
    assertTrue(settings.saveSettings());

    settings = new ServerSettings();
    assertEquals(mockInDeviceIndex, settings.getInputDeviceIndex());
    assertEquals(mockOutDeviceIndex, settings.getOutputDeviceIndex());
    assertEquals(mockInDeviceName, settings.getInputDeviceName());
    assertEquals(mockOutDeviceName, settings.getOutputDeviceName());
    assertEquals(testConsoleName, settings.getConsoleName());
    assertEquals("empty", settings.getConsoleMappingsFilePath());
  }

  @Test
  public void testMidiChannelsPersist() {
    Settings settings = new ServerSettings();
    settings.newSettings(
        0, "input", 1, "output", "YAMAHA_01V96I");
    settings.setMidiChannels(7, 12);

    assertTrue(settings.saveSettings());

    ServerSettings loaded = new ServerSettings();
    assertEquals(7, loaded.getInputMidiChannel());
    assertEquals(12, loaded.getOutputMidiChannel());
  }

  @Test
  public void testLoadWithMissingFile() {
    ServerSettings.clearCache();

    File file = new File(ServerSettings.getSavePath());
    if (file.exists()) {
      file.delete();
    }

    ServerSettings settings = assertDoesNotThrow(ServerSettings::new);
    assertEquals(-1, settings.getInputDeviceIndex());
    assertEquals(-1, settings.getOutputDeviceIndex());
  }

  @Test
  public void testLoadCorruptJson() throws IOException {

    ServerSettings.clearCache();

    File file = new File(ServerSettings.getSavePath());

    try (FileWriter writer = new FileWriter(file)) {
      writer.write("{not valid json");
    }

    ServerSettings settings = assertDoesNotThrow(ServerSettings::new);
    assertEquals(-1, settings.getInputDeviceIndex());
    assertEquals(-1, settings.getOutputDeviceIndex());
  }

  @Test
  public void testLoadEmptyFile() throws IOException {

    ServerSettings.clearCache();

    File file = new File(ServerSettings.getSavePath());

    try (FileWriter writer = new FileWriter(file)) {
      writer.write("");
    }

    ServerSettings settings = assertDoesNotThrow(ServerSettings::new);
    assertEquals(-1, settings.getInputDeviceIndex());
    assertEquals(-1, settings.getOutputDeviceIndex());
  }

  @Test
  public void testLoadHandlesEmptyMarker() {

    String value = new String("empty");

    assertFalse(value == "empty");
    assertTrue(value.equals("empty"));
  }

  @Test
  public void testSaveCreatesFile() {

    Settings settings = new ServerSettings();

    settings.newSettings(0, "input", 1, "output", "testConsole");

    assertTrue(settings.saveSettings());

    File file = new File(ServerSettings.getSavePath());

    assertTrue(file.exists());
    assertTrue(file.length() > 0);
  }

  @Test
  public void testSettingsRoundTrip() {

    ServerSettings.clearCache();

    ServerSettings original = new ServerSettings();

    original.newSettings(12, "InputA", 4, "OutputB", "YAMAHA_01V96I");

    assertTrue(original.saveSettings());

    ServerSettings.clearCache();

    ServerSettings loaded = new ServerSettings();

    assertEquals(12, loaded.getInputDeviceIndex());
    assertEquals(4, loaded.getOutputDeviceIndex());
    assertEquals("InputA", loaded.getInputDeviceName());
    assertEquals("OutputB", loaded.getOutputDeviceName());
  }

  @Test
  public void testEmptyFileDoesNotCrashSettingsComparison() throws IOException {
    ServerSettings.clearCache();

    File file = new File(ServerSettings.getSavePath());
    if (file.exists()) {
      try (FileWriter writer = new FileWriter(file, false)) {
        writer.write("");
      }
    }

    ServerSettings settings = new ServerSettings();
    assertFalse(settings.evalSettings(settings.toJson()));
  }

  @Test
  public void testReloadSettingsReadsRewrittenFile() throws IOException {
    ServerSettings.clearCache();

    ServerSettings settings = new ServerSettings();
    settings.newSettings(12, "InputA", 4, "OutputB", "YAMAHA_01V96I");
    assertTrue(settings.saveSettings());

    ServerSettings rewritten = new ServerSettings();
    rewritten.newSettings(3, "InputC", 7, "OutputD", "YAMAHA_M7CL");
    assertTrue(rewritten.saveSettings());

    settings.reloadSettings();
    assertEquals(3, settings.getInputDeviceIndex());
    assertEquals(7, settings.getOutputDeviceIndex());
    assertEquals("InputC", settings.getInputDeviceName());
    assertEquals("OutputD", settings.getOutputDeviceName());
    assertEquals("YAMAHA_M7CL", settings.getConsoleName());
  }

  @Test
  public void testEmptyPrimaryRecoversBackupSettings() throws IOException {
    ServerSettings.clearCache();

    ServerSettings original = new ServerSettings();
    original.newSettings(12, "InputA", 4, "OutputB", "YAMAHA_01V96I");
    assertTrue(original.saveSettings());

    File primary = new File(ServerSettings.getSavePath());
    try (FileWriter writer = new FileWriter(primary, false)) {
      writer.write("");
    }

    ServerSettings loaded = new ServerSettings();
    assertEquals(12, loaded.getInputDeviceIndex());
    assertEquals(4, loaded.getOutputDeviceIndex());
    assertEquals("InputA", loaded.getInputDeviceName());
    assertEquals("OutputB", loaded.getOutputDeviceName());
  }
}
