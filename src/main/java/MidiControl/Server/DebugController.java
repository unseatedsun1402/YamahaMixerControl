package MidiControl.Server;

import MidiControl.ControlServer.HardwareInputHandler;
import MidiControl.Controls.ControlInstance;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import java.util.logging.Logger;
import org.slf4j.LoggerFactory;

public final class DebugController {

    private static boolean resolution;
    private static boolean canonical;
    private static String loggingLevel = null;

    private DebugController() {}

    public static void set(String flag, boolean enabled) {

        switch(flag) {
            case "resolution":
                resolution = enabled;

                if(enabled)
                    ControlInstance.enableDebug();
                else
                    ControlInstance.disableDebug();
                break;
            case "canonical":
                canonical = enabled;

                if(enabled)
                    HardwareInputHandler.enableDebug();
                else
                    HardwareInputHandler.disableDebug();
                break;
        }

        applyLoggingLevel();
    }

    public static void setLoggingLevel(String level) {
        loggingLevel = level == null ? null : level.toLowerCase();
        applyLoggingLevel();
    }

    private static void applyLoggingLevel() {
        java.util.logging.Logger julRoot = Logger.getLogger("");
        ch.qos.logback.classic.Logger logbackRoot = null;

        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext loggerContext) {
            logbackRoot = loggerContext.getLogger("ROOT");
        }

        if (loggingLevel != null) {
            switch (loggingLevel) {
                case "error":
                    julRoot.setLevel(java.util.logging.Level.SEVERE);
                    if (logbackRoot != null) logbackRoot.setLevel(Level.ERROR);
                    break;
                case "warning":
                    julRoot.setLevel(java.util.logging.Level.WARNING);
                    if (logbackRoot != null) logbackRoot.setLevel(Level.WARN);
                    break;
                case "info":
                    julRoot.setLevel(java.util.logging.Level.INFO);
                    if (logbackRoot != null) logbackRoot.setLevel(Level.INFO);
                    break;
                case "debug":
                    julRoot.setLevel(java.util.logging.Level.FINE);
                    if (logbackRoot != null) logbackRoot.setLevel(Level.DEBUG);
                    break;
                case "trace":
                    julRoot.setLevel(java.util.logging.Level.FINEST);
                    if (logbackRoot != null) logbackRoot.setLevel(Level.TRACE);
                    break;
                default:
                    julRoot.setLevel(java.util.logging.Level.INFO);
                    if (logbackRoot != null) logbackRoot.setLevel(Level.INFO);
                    break;
            }
        } else {
            boolean debugEnabled = resolution || canonical;
            julRoot.setLevel(debugEnabled
                ? java.util.logging.Level.FINE
                : java.util.logging.Level.WARNING);
            if (logbackRoot != null) {
                logbackRoot.setLevel(debugEnabled ? Level.DEBUG : Level.WARN);
            }
        }
    }

    public static boolean resolution() {
        return resolution;
    }

    public static boolean canonical() {
        return canonical;
    }

    public static String getLoggingLevel() {
        return loggingLevel;
    }
}
