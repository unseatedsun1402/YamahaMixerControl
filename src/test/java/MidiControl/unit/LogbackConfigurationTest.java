package MidiControl.unit;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LogbackConfigurationTest {

  @Test
  void configuresWarningLevelAndSizeBasedRollingFile() throws Exception {
    String configuration =
        Files.readString(Path.of("src/main/resources/logback-spring.xml"));

    assertTrue(configuration.contains("<root level=\"WARN\">"));
    assertTrue(configuration.contains("<appender name=\"FILE\""));
    assertTrue(configuration.contains("<maxFileSize>1MB</maxFileSize>"));
    assertTrue(configuration.contains("<maxHistory>10</maxHistory>"));
    assertTrue(configuration.contains(".log.gz"));
  }
}
