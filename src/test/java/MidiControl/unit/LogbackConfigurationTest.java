package MidiControl.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.Server.DebugController;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;

class LogbackConfigurationTest {

  @TempDir Path temporaryDirectory;

  @Test
  void writesAndArchivesLogFilesInTemporaryDirectory() throws Exception {
    Path logDirectory = temporaryDirectory.resolve("logs");
    Path archiveDirectory = logDirectory.resolve("archive");
    Files.createDirectories(archiveDirectory);

    String previousLogPath = System.getProperty("yamaha.log.path");
    String previousArchivePath = System.getProperty("yamaha.log.archive.path");
    System.setProperty(
        "yamaha.log.path", logDirectory.resolve("yamaha-mixer-control.log").toString());
    System.setProperty(
        "yamaha.log.archive.path",
        archiveDirectory.resolve("yamaha-mixer-control-%d{yyyy-MM-dd}.%i.log.gz").toString());

    LoggerContext context = new LoggerContext();
    List<String> logbackStatuses;
    try {
      context.setMDCAdapter(new LogbackMDCAdapter());
      JoranConfigurator configurator = new JoranConfigurator();
      configurator.setContext(context);
      context.reset();
      configurator.doConfigure(Path.of("src/main/resources/logback-spring.xml").toUri().toURL());

      Logger logger = context.getLogger("MidiControl.test.LogbackArchive");
      String payload = "x".repeat(2048);
      for (int i = 0; i < 800; i++) {
        logger.warn("Temporary warning {} {}", i, payload);
        if (i % 2 == 0) {
          logger.error("Temporary error {} {}", i, payload);
        }
      }
    } finally {
      context.stop();
      logbackStatuses =
          context.getStatusManager().getCopyOfStatusList().stream().map(Object::toString).toList();
      restoreProperty("yamaha.log.path", previousLogPath);
      restoreProperty("yamaha.log.archive.path", previousArchivePath);
    }

    Path currentLog = logDirectory.resolve("yamaha-mixer-control.log");
    assertTrue(Files.exists(currentLog));
    assertTrue(
        Files.size(currentLog) > 0,
        "Expected warnings and errors to be written to "
            + currentLog
            + "; Logback status="
            + logbackStatuses);
    try (Stream<Path> archives = Files.list(archiveDirectory)) {
      List<Path> archiveFiles = archives.toList();
      List<Path> gzipArchives =
          archiveFiles.stream()
              .filter(path -> path.getFileName().toString().endsWith(".log.gz"))
              .toList();
      assertTrue(
          !gzipArchives.isEmpty(),
          "Expected at least one compressed log archive in "
              + archiveDirectory
              + "; found "
              + archiveFiles
              + "; Logback status="
              + logbackStatuses);
    }
  }

  @Test
  void configuresWarningLevelAndSizeBasedRollingFile() throws Exception {
    String configuration = Files.readString(Path.of("src/main/resources/logback-spring.xml"));

    assertTrue(configuration.contains("<root level=\"WARN\">"));
    assertTrue(configuration.contains("<appender name=\"FILE\""));
    assertTrue(configuration.contains("<maxFileSize>1MB</maxFileSize>"));
    assertTrue(configuration.contains("<maxHistory>10</maxHistory>"));
    assertTrue(configuration.contains(".log.gz"));
    assertTrue(configuration.contains("${yamaha.log.path"));
    assertTrue(configuration.contains("${yamaha.log.archive.path"));
    assertTrue(configuration.contains("/MidiControl/logs/"));
  }

  @Test
  void debugFlagsRaiseJavaAndLogbackLoggingLevels() {
    java.util.logging.Logger julRoot = java.util.logging.Logger.getLogger("");

    DebugController.set("resolution", true);
    assertEquals(java.util.logging.Level.FINE, julRoot.getLevel());

    ch.qos.logback.classic.LoggerContext context =
        (ch.qos.logback.classic.LoggerContext) org.slf4j.LoggerFactory.getILoggerFactory();
    assertEquals(ch.qos.logback.classic.Level.DEBUG, context.getLogger("ROOT").getLevel());

    DebugController.set("resolution", false);
    assertEquals(java.util.logging.Level.WARNING, julRoot.getLevel());
    assertEquals(ch.qos.logback.classic.Level.WARN, context.getLogger("ROOT").getLevel());
  }

  private static void restoreProperty(String name, String previousValue) {
    if (previousValue == null) {
      System.clearProperty(name);
    } else {
      System.setProperty(name, previousValue);
    }
  }
}
