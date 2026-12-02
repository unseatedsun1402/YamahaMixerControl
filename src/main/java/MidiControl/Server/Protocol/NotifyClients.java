package MidiControl.Server.Protocol;

import MidiControl.Routing.WebSocketEndpoint;
import MidiControl.Server.DiagnosticsHistory;
import MidiControl.Server.EventStream.EventObject;
import com.google.gson.JsonObject;

public class NotifyClients implements ServerEventPublisher {

  public static void publish(ServerEvent event) {
    JsonObject json = EventObject.fromServerEvent(event);
    DiagnosticsHistory.addEvent(json);
    WebSocketEndpoint.broadcast(json.toString());
  }
}
