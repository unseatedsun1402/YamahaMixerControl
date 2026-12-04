package MidiControl.Server;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

public class ColoredMessageConverter extends ClassicConverter {

  private static final String RESET = "\u001B[0m";

  @Override
  public String convert(ILoggingEvent event) {
    String color;
    switch (event.getLevel().toInt()) {
      case Level.ERROR_INT:
        color = "\u001B[31m";
        break;
      case Level.WARN_INT:
        color = "\u001B[33m";
        break;
      case Level.INFO_INT:
        color = "\u001B[36m";
        break;
      case Level.DEBUG_INT:
        color = "\u001B[32m";
        break;
      case Level.TRACE_INT:
        color = "\u001B[45m";
        break;
      default:
        color = RESET;
        break;
    }

    return color + event.getLevel() + ": " + event.getFormattedMessage() + RESET;
  }
}
