package MidiControl.ControlServer;

import MidiControl.Routing.HardwareOutputRouter;
import java.util.logging.Logger;

public class GuiInputHandler {

  private final HardwareOutputRouter router;
  private final Logger logger = Logger.getLogger("GuiInputHandler");
  private static boolean debug = false;

  public static void enableDebug() {
    debug = true;
  }

  public GuiInputHandler(HardwareOutputRouter router) {
    this.router = router;
  }

  public void handleGuiChange(String canonicalId, int value) {
    router.applyChange(canonicalId, value);
    if (debug) {
      logger.info("Handled Change from " + canonicalId + " val: " + value);
    }
  }

  public void handleGuiRequest(String canonicalId) {
    router.applyRequest(canonicalId);
  }
}
