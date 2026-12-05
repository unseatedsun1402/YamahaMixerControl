package MidiControl.UserInterface.Frontend;

import MidiControl.Routing.WebSocketEndpoint;
import MidiControl.Server.SubscriptionManager;
import MidiControl.Server.EventStream.EventObject;
import jakarta.websocket.Session;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;
import java.util.Optional;

public class WebSocketGuiBroadcaster implements GuiBroadcaster {

  private SubscriptionManager subscriptions;

  public WebSocketGuiBroadcaster(SubscriptionManager subscriptions) {
    this.subscriptions = subscriptions;
  }

  @Override
  public void broadcast(String json, String contextId) {
    broadcast(json, java.util.List.of(contextId));
  }

  @Override
  public void broadcast(String json, Collection<String> contextIds) {
    Set<Session> sessions = new HashSet<>();
    for (String contextId : contextIds) {
      sessions.addAll(subscriptions.getSubscribers(contextId));
    }
    for (Session s : sessions) {
      try {
        WebSocketEndpoint.send(s, json);
      } catch (Exception e) {
        Logger.getLogger("WebSocketGuiBroadcaster")
            .severe("Exception thrown sending update to subscriber " + s.getId());
      }
    }
  }

  @Override
  public void broadcastBankRefresh(String bankId) {
    com.google.gson.JsonObject payload = new com.google.gson.JsonObject();
    payload.addProperty("bankId", bankId);
    com.google.gson.JsonObject message =
        EventObject.envelope(
            EventObject.Classification.EVENT, "bank-refresh", Optional.empty(), payload);
    String json = message.toString();

    for (Session session : subscriptions.getAllSessions()) {
      try {
        WebSocketEndpoint.send(session, json);
      } catch (Exception error) {
        Logger.getLogger("WebSocketGuiBroadcaster")
            .warning("Exception thrown sending bank refresh to subscriber " + session.getId());
      }
    }
  }
}
