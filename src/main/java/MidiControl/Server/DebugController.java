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

    private DebugController() {}

    public static void set(String flag, boolean enabled) {

        switch(flag) {

            case "resolution" -> {
                resolution = enabled;

                if(enabled)
                    ControlInstance.enableDebug();
                else
                    ControlInstance.disableDebug();
            }

            case "canonical" -> {
                canonical = enabled;

                if(enabled)
                    HardwareInputHandler.enableDebug();
                else
                    HardwareInputHandler.disableDebug();
            }
        }

        applyLoggingLevel();
    }

    private static void applyLoggingLevel() {
        boolean debugEnabled = resolution || canonical;

        java.util.logging.Logger julRoot = Logger.getLogger("");
        julRoot.setLevel(debugEnabled
            ? java.util.logging.Level.FINE
            : java.util.logging.Level.WARNING);

        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext loggerContext) {
            loggerContext
                .getLogger("ROOT")
                .setLevel(debugEnabled ? Level.DEBUG : Level.WARN);
        }
    }

    public static boolean resolution() {
        return resolution;
    }

    public static boolean canonical() {
        return canonical;
    }
}
