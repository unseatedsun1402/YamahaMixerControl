package MidiControl.Routing;

import MidiControl.Access.AccessPolicy;
import MidiControl.Access.Authenticate;
import MidiControl.Access.PasswordManager;
import MidiControl.ContextModel.BankContext;
import MidiControl.Server.DiagnosticsHistory;
import MidiControl.Server.EventStream.EventObject;
import MidiControl.Server.MidiServer;
import MidiControl.Server.MidiServerListener;
import MidiControl.Server.Protocol.NotifyClients;
import MidiControl.Server.Protocol.ServerEvent;
import MidiControl.Server.SubscriptionManager;
import MidiControl.UserInterface.DTO.UiBankDTO;
import MidiControl.UserInterface.UiBankFactory;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerEndpoint;
import java.net.InetAddress;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

@ServerEndpoint(value = "/endpoint")
public class WebSocketEndpoint {

  private static final Set<Session> sessions = ConcurrentHashMap.newKeySet();
  private static final Map<Session, ConnectionState> connectionStates = new ConcurrentHashMap<>();
  private static final Map<Session, OutboundDeliveryState> outboundDeliveryStates =
      new ConcurrentHashMap<>();
  private static final Logger logger = Logger.getLogger(WebSocketEndpoint.class.getName());
  private static final Gson gson = new Gson();
  private static boolean debug = false;
  private static final long TIMEOUT = 3000;
  private static final int MAX_PENDING_MESSAGES = 256;
  public static String lastSent;

  private MidiServer server;
  private SubscriptionManager subscriptions;
  private static final Map<String, Long> logTimes = new ConcurrentHashMap<>();

  private static final long LOG_DEBOUNCE_MS = 5000;
  private static final int MAX_AUTHENTICATION_ATTEMPTS = 5;
  private static final long SESSION_TIMEOUT_MS = 5 * 60 * 1000L;
  private static final long SESSION_SCAN_MS = 30 * 1000L;
  private static final Set<String> READ_ONLY_REQUEST_TYPES =
      Set.of(
          "get-ui-bank",
          "get-ui-model",
          "subscribe-context",
          "unsubscribe-context",
          "list-midi-devices",
          "get-settings",
          "request-meters",
          "meter-keep-alive",
          "request-channel-names",
          "register-session");

  private static final class LogicalSession {
    private volatile Session activeSession;
    private volatile long lastHeartbeatEpochMs;
  }

  private static final Map<String, LogicalSession> logicalSessions = new ConcurrentHashMap<>();
  private static final Map<Session, String> sessionResumeIds = new ConcurrentHashMap<>();
  private static volatile SubscriptionManager sharedSubscriptions;
  private static final ScheduledExecutorService sessionExpiryScheduler =
      Executors.newSingleThreadScheduledExecutor(
          task -> {
            Thread thread = new Thread(task, "websocket-session-expiry");
            thread.setDaemon(true);
            return thread;
          });

  static {
    sessionExpiryScheduler.scheduleWithFixedDelay(
        WebSocketEndpoint::expireStaleLogicalSessions,
        SESSION_SCAN_MS,
        SESSION_SCAN_MS,
        TimeUnit.MILLISECONDS);
  }

  private static final class ConnectionState {
    private final boolean remote;
    private final String salt;
    private final String passwordHash;
    private volatile boolean authenticated;
    private volatile String accessRole;
    private int failedAttempts;

    private ConnectionState(
        boolean remote, String salt, String passwordHash, boolean authenticated) {
      this.remote = remote;
      this.salt = salt;
      this.passwordHash = passwordHash;
      this.authenticated = authenticated;
      this.accessRole = authenticated ? AccessPolicy.POWER_ROLE : null;
    }
  }

  private static final class OutboundDeliveryState {
    private final ArrayDeque<String> pendingMessages = new ArrayDeque<>();
    private String pendingMeterMessage;
    private boolean sending;
    private boolean failed;
  }

  private static void warningDebounced(String key, String message) {

    long now = System.currentTimeMillis();

    Long last = logTimes.get(key);

    if (last != null && (now - last) < LOG_DEBOUNCE_MS) {
      return;
    }

    logTimes.put(key, now);

    logger.warning(message);
  }

  private static void errorDebounced(String key, String message) {

    long now = System.currentTimeMillis();

    Long last = logTimes.get(key);

    if (last != null && (now - last) < LOG_DEBOUNCE_MS) {
      return;
    }

    logTimes.put(key, now);

    logger.severe(message);
  }

  public static void enabledebug() {
    debug = true;
  }

  private static String encode(String type, Object payload, String requestId) {
    Map<String, Object> envelope = new HashMap<>();
    envelope.put("type", type);
    if (requestId != null) envelope.put("requestId", requestId);
    envelope.put("payload", payload);
    return gson.toJson(envelope);
  }

  @OnOpen
  public void onOpen(Session session) {
    server = (MidiServer) MidiServerListener.CONTEXT.getAttribute("midiServer");
    subscriptions = server.getSubscriptionManager();
    sharedSubscriptions = subscriptions;

    String connectionId = null;
    try {
      java.util.List<String> values = session.getRequestParameterMap().get("connectionId");
      if (values != null && !values.isEmpty()) {
        connectionId = values.get(0);
      }
    } catch (UnsupportedOperationException exception) {
      logger.warning(
          "WebSocket session does not expose handshake parameters; requiring authentication");
    }

    boolean remote = !isLoopbackAddress(WebSocketPeerAddressRegistry.consume(connectionId));
    if (!remote) {
      connectionStates.put(session, new ConnectionState(false, null, null, true));
      sessions.add(session);
      sendAuthenticationMessage(session, "auth-status", true, false);
      NotifyClients.publish(
          ServerEvent.info(
              "ACCESS",
              String.format("Session %s  is connected", session.getId()),
              jsonDetails("Connection established")));
      return;
    }

    try {
      Optional<String> passwordHash = PasswordManager.getStoredPasswordHash();
      if (passwordHash.isEmpty()) {
        connectionStates.put(session, new ConnectionState(true, null, null, true));
        sessions.add(session);
        sendAuthenticationMessage(session, "auth-status", true, false);
        NotifyClients.publish(
            ServerEvent.info(
                "ACCESS",
                String.format("Session %s  is connected", session.getId()),
                jsonDetails("Connection established")));
        return;
      }

      String salt = Authenticate.createSalt();
      connectionStates.put(session, new ConnectionState(true, salt, passwordHash.get(), false));
      sessions.add(session);
      JsonObject challenge = new JsonObject();
      challenge.addProperty("salt", salt);
      challenge.addProperty("sessionId", session.getId());
      challenge.add(
          "roles", gson.toJsonTree(AccessPolicy.availableRoles(server.getCanonicalRegistry())));
      sendAuthenticationMessage(session, "auth-challenge", challenge);
      NotifyClients.publish(
          ServerEvent.info(
              "AUTH",
              "Remote session awaiting authentication",
              jsonDetails("Password challenge sent")));
    } catch (java.io.IOException exception) {
      logger.severe(
          "Unable to load system password hash for remote authentication: "
              + exception.getMessage());
      connectionStates.put(session, new ConnectionState(true, null, null, false));
      sessions.add(session);
      sendAuthenticationMessage(session, "auth-result", false, true);
      try {
        session.close();
        NotifyClients.publish(
            ServerEvent.info(
                "ACCESS",
                String.format("Session %s  was rejected", session.getId()),
                jsonDetails("Authentication failed")));
      } catch (java.io.IOException closeException) {
        logger.warning(
            "Unable to close session after authentication setup failed: "
                + closeException.getMessage());
      }
    }
  }

  @OnMessage
  public void onMessage(String message, Session session) {
    try {

      JsonElement root = JsonParser.parseString(message);

      if (!root.isJsonObject()) {
        errorDebounced("json-message", "Invalid WebSocket message (not an object)");
        return;
      }

      JsonObject json = root.getAsJsonObject();

      String type = json.get("type").getAsString();

      if ("authenticate".equals(type)) {
        JsonElement payload = json.get("payload");
        handleAuthentication(
            session, payload != null && payload.isJsonObject() ? payload.getAsJsonObject() : null);
        return;
      }

      ConnectionState state = connectionStates.get(session);
      if (state == null || !state.authenticated) {
        return;
      }

      if ("resume-session".equals(type)) {
        handleResumeSession(session, json.getAsJsonObject("payload"));
        return;
      }

      if ("heartbeat".equals(type)) {
        handleHeartbeat(session);
        return;
      }

      if (!AccessPolicy.POWER_ROLE.equals(state.accessRole)
          && !"set-control-value".equals(type)
          && !READ_ONLY_REQUEST_TYPES.contains(type)) {
        sendAuthorizationError(session, json, "This access role cannot change server settings");
        return;
      }

      switch (type) {
        case "get-ui-bank":
          { // mixing responsabilities, must move
            String bankId = json.getAsJsonObject("payload").get("bankId").getAsString();
            String requestId = json.has("requestId") ? json.get("requestId").getAsString() : null;
            UiBankFactory bankFactory = server.getUiBankFactory();
            BankContext bankCtx = server.getBankCatalog().getBank(bankId);
            UiBankDTO bankDto = bankFactory.buildBank(bankId, bankCtx);
            send(session, encode("ui-bank", bankDto, requestId));
            break;
          }

        default:
          try {
            server
                .getServerRouter()
                .handleMessage(
                    session,
                    message); // inefficent to get the serverrouter each message, swap to a dynamic
            // reference
          } catch (Exception e) {
            logger.log(Level.SEVERE, "Failed to process routed WebSocket message", e);
          }

          break;
      }

    } catch (Exception e) {
      logger.severe("Failed to process message: " + e.getMessage());
    }
  }

  private void handleAuthentication(Session session, JsonObject payload) {
    ConnectionState state = connectionStates.get(session);
    if (state == null || !state.remote || state.salt == null) {
      sendAuthenticationMessage(session, "auth-result", false, false);
      return;
    }

    String token =
        payload != null && payload.has("token") && payload.get("token").isJsonPrimitive()
            ? payload.get("token").getAsString()
            : null;
    String role =
        payload != null && payload.has("role") && payload.get("role").isJsonPrimitive()
            ? payload.get("role").getAsString()
            : AccessPolicy.POWER_ROLE;
    String pin =
        payload != null && payload.has("pin") && payload.get("pin").isJsonPrimitive()
            ? payload.get("pin").getAsString()
            : null;

    boolean accepted;
    try {
      accepted =
          AccessPolicy.POWER_ROLE.equals(role)
              ? Authenticate.verifyChallengeToken(
                  state.salt, state.passwordHash, session.getId(), token)
              : AccessPolicy.verifyPin(role, pin);
    } catch (java.io.IOException exception) {
      logger.severe("Unable to validate access role: " + exception.getMessage());
      sendAuthenticationMessage(session, "auth-result", false, true);
      return;
    }
    if (accepted) {
      state.authenticated = true;
      state.accessRole = role;
      JsonObject result = new JsonObject();
      result.addProperty("authenticated", true);
      result.addProperty("passwordRequired", false);
      result.addProperty("role", role);
      sendAuthenticationMessage(session, "auth-result", result);
      NotifyClients.publish(
          ServerEvent.info(
              "AUTH",
              String.format("Session %s authenticated", session.getId()),
              jsonDetails("Access role authenticated: " + role)));
      return;
    }

    state.failedAttempts++;
    int remainingAttempts = Math.max(0, MAX_AUTHENTICATION_ATTEMPTS - state.failedAttempts);
    JsonObject failure = new JsonObject();
    failure.addProperty("authenticated", false);
    failure.addProperty("passwordRequired", true);
    failure.addProperty("attempt", state.failedAttempts);
    failure.addProperty("attemptsUsed", state.failedAttempts);
    failure.addProperty("attemptsRemaining", remainingAttempts);
    failure.addProperty("maximumAttempts", MAX_AUTHENTICATION_ATTEMPTS);
    failure.addProperty("rejected", state.failedAttempts >= MAX_AUTHENTICATION_ATTEMPTS);
    sendAuthenticationMessage(session, "auth-result", failure);

    ServerEvent authEvent =
        state.failedAttempts >= MAX_AUTHENTICATION_ATTEMPTS
            ? ServerEvent.error(
                "AUTH",
                "Authentication rejected after five failed attempts",
                jsonDetails("Session closed"))
            : ServerEvent.warning(
                "AUTH",
                "Authentication attempt failed",
                jsonDetails(
                    String.format(
                        "Attempt %d of %d", state.failedAttempts, MAX_AUTHENTICATION_ATTEMPTS)));
    NotifyClients.publish(authEvent);

    if (state.failedAttempts >= MAX_AUTHENTICATION_ATTEMPTS) {
      try {
        session.close();
      } catch (java.io.IOException exception) {
        logger.warning(
            "Unable to close session after failed authentication: " + exception.getMessage());
      }
    }
  }

  private static void sendAuthenticationMessage(
      Session session, String type, boolean accepted, boolean unavailable) {
    JsonObject payload = new JsonObject();
    payload.addProperty("authenticated", accepted);
    payload.addProperty("passwordRequired", !accepted);
    if (unavailable) {
      payload.addProperty("message", "System password is unavailable");
    }
    sendAuthenticationMessage(session, type, payload);
  }

  private static void sendAuthenticationMessage(Session session, String type, JsonObject payload) {
    String message =
        EventObject.envelope(EventObject.Classification.RESPONSE, type, Optional.empty(), payload)
            .toString();
    queueMessage(session, message);
  }

  private static void sendAuthorizationError(Session session, JsonObject request, String message) {
    JsonObject payload = new JsonObject();
    payload.addProperty("code", "ACCESS_DENIED");
    payload.addProperty("message", message);
    String requestId = request.has("requestId") ? request.get("requestId").getAsString() : null;
    queueMessage(
        session,
        EventObject.envelope(
                EventObject.Classification.ERROR, "error", Optional.ofNullable(requestId), payload)
            .toString());
  }

  private void handleResumeSession(Session session, JsonObject payload) {
    String resumeId =
        payload != null && payload.has("resumeId") && payload.get("resumeId").isJsonPrimitive()
            ? payload.get("resumeId").getAsString()
            : null;
    if (resumeId == null || !resumeId.matches("[A-Za-z0-9_-]{1,128}")) {
      warningDebounced("invalid-resume-id", "Rejected invalid WebSocket resume session ID");
      return;
    }

    String sessionType =
        payload != null
                && payload.has("sessionType")
                && payload.get("sessionType").isJsonPrimitive()
            ? payload.get("sessionType").getAsString()
            : "unknown";
    if (sessionType.length() > 64) {
      sessionType = "unknown";
    }

    LogicalSession logical = logicalSessions.computeIfAbsent(resumeId, id -> new LogicalSession());
    logical.lastHeartbeatEpochMs = System.currentTimeMillis();

    Session previous = logical.activeSession;
    logical.activeSession = session;
    sessionResumeIds.put(session, resumeId);
    subscriptions.registerSessionType(session, sessionType);

    if (previous == null) {
      NotifyClients.publish(
          ServerEvent.info(
              "SESSION",
              "Logical session resumed",
              jsonDetails(String.format("View changed to %s", sessionType))));
    }

    if (previous != null && previous != session) {
      subscriptions.removeSession(previous);
      NotifyClients.publish(
          ServerEvent.info(
              "SESSION",
              "Resumed session replaced the previous socket",
              jsonDetails(String.format("View changed to %s", sessionType))));
      try {
        previous.close();
      } catch (java.io.IOException exception) {
        logger.fine("Unable to close superseded resumed WebSocket: " + exception.getMessage());
      }
    }

    JsonObject history = DiagnosticsHistory.snapshot();
    sendAuthenticationMessage(session, "diagnostics-history", history);
  }

  private void handleHeartbeat(Session session) {
    String resumeId = sessionResumeIds.get(session);
    if (resumeId == null) return;

    LogicalSession logical = logicalSessions.get(resumeId);
    if (logical != null) {
      logical.lastHeartbeatEpochMs = System.currentTimeMillis();
    }
  }

  private static void expireStaleLogicalSessions() {
    long now = System.currentTimeMillis();
    for (Map.Entry<String, LogicalSession> entry : logicalSessions.entrySet()) {
      LogicalSession logical = entry.getValue();
      if (now - logical.lastHeartbeatEpochMs <= SESSION_TIMEOUT_MS) continue;

      logicalSessions.remove(entry.getKey(), logical);
      Session active = logical.activeSession;
      if (active != null) {
        sessionResumeIds.remove(active);
        SubscriptionManager manager = sharedSubscriptions;
        if (manager != null) manager.removeSession(active);
        NotifyClients.publish(
            ServerEvent.warning(
                "SESSION",
                "Session expired after heartbeat timeout",
                jsonDetails("No heartbeat received for five minutes")));
        try {
          active.close();
        } catch (java.io.IOException exception) {
          logger.fine("Unable to close stale WebSocket session: " + exception.getMessage());
        }
      }
    }
  }

  public static void expireStaleSessionsNow() {
    expireStaleLogicalSessions();
  }

  private static boolean isLoopbackAddress(String remoteAddress) {
    if (remoteAddress == null || remoteAddress.isBlank()) {
      return false;
    }
    try {
      return InetAddress.getByName(remoteAddress).isLoopbackAddress();
    } catch (UnknownHostException exception) {
      return false;
    }
  }

  @OnClose
  public void onClose(Session session) {
    if (cleanupSession(session)) {
      publishClosedSession(session);
    }
  }

  @OnError
  public void onError(Session session, Throwable throwable) {
    if (cleanupSession(session)) {
      publishClosedSession(session);
    }

    String sessionId = session != null ? session.getId() : "unknown";
    if (isConnectionReset(throwable)) {
      warningDebounced(
          "websocket-reset-" + sessionId,
          "WebSocket connection reset by peer: " + sessionId);
      return;
    }

    logger.log(
        Level.WARNING,
        "WebSocket error for session "
            + sessionId
            + ": "
            + (throwable != null ? throwable.getMessage() : "unknown error"),
        throwable);
  }

  private boolean cleanupSession(Session session) {
    if (session == null) {
      return false;
    }
    SubscriptionManager activeSubscriptions =
        subscriptions != null ? subscriptions : sharedSubscriptions;
    if (activeSubscriptions != null) {
      activeSubscriptions.removeSession(session);
    }
    boolean removed = sessions.remove(session);
    connectionStates.remove(session);
    outboundDeliveryStates.remove(session);
    String resumeId = sessionResumeIds.remove(session);
    if (resumeId != null) {
      LogicalSession logical = logicalSessions.get(resumeId);
      if (logical != null && logical.activeSession == session) {
        logical.activeSession = null;
      }
    }
    return removed;
  }

  private void publishClosedSession(Session session) {
    NotifyClients.publish(
        ServerEvent.info(
            "ACCESS",
            String.format("Session %s  was closed", session.getId()),
            jsonDetails("Connection closed")));
  }

  private static boolean isConnectionReset(Throwable throwable) {
    Throwable current = throwable;
    while (current != null) {
      if (current instanceof SocketException
          && "Connection reset".equalsIgnoreCase(current.getMessage())) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }

  public static void send(Session session, String message) {
    lastSent = message;
    if (session == null) {
      return;
    }
    ConnectionState state = connectionStates.get(session);
    if ((state == null && sessions.contains(session)) || (state != null && !state.authenticated)) {
      return;
    }
    queueMessage(session, message);
  }

  public static void broadcast(String message) {
    lastSent = message;
    for (Session s : sessions) {
      ConnectionState state = connectionStates.get(s);
      if (state == null || state.authenticated) {
        queueMessage(s, message);
      }
    }
  }

  public static void broadcastMeterUpdates(String message) {
    lastSent = message;
    for (Session session : sessions) {
      ConnectionState state = connectionStates.get(session);
      if (state != null && !state.authenticated) {
        continue;
      }

      OutboundDeliveryState delivery =
          outboundDeliveryStates.computeIfAbsent(session, ignored -> new OutboundDeliveryState());
      boolean startSending;
      synchronized (delivery) {
        if (delivery.failed) {
          continue;
        }
        delivery.pendingMeterMessage = message;
        startSending = !delivery.sending;
        if (startSending) {
          delivery.sending = true;
        }
      }
      if (startSending) {
        sendNextMessage(session, delivery);
      }
    }
  }

  private static void queueMessage(Session session, String message) {
    OutboundDeliveryState delivery =
        outboundDeliveryStates.computeIfAbsent(session, ignored -> new OutboundDeliveryState());
    boolean startSending;
    synchronized (delivery) {
      if (delivery.failed) {
        return;
      }
      if (delivery.pendingMessages.size() >= MAX_PENDING_MESSAGES) {
        delivery.failed = true;
        delivery.pendingMessages.clear();
        delivery.pendingMeterMessage = null;
        logger.severe(
            "Stopping WebSocket sends for session "
                + session.getId()
                + " because its outbound queue exceeded "
                + MAX_PENDING_MESSAGES
                + " messages");
        return;
      }
      delivery.pendingMessages.addLast(message);
      startSending = !delivery.sending;
      if (startSending) {
        delivery.sending = true;
      }
    }
    if (startSending) {
      sendNextMessage(session, delivery);
    }
  }

  private static void sendNextMessage(Session session, OutboundDeliveryState delivery) {
    String message;
    synchronized (delivery) {
      if (delivery.failed) {
        delivery.sending = false;
        return;
      }
      message = delivery.pendingMessages.pollFirst();
      if (message == null) {
        message = delivery.pendingMeterMessage;
        delivery.pendingMeterMessage = null;
      }
      if (message == null) {
        delivery.sending = false;
        return;
      }
    }
    if (!session.isOpen()) {
      failDelivery(session, delivery, "WebSocket session is closed");
      return;
    }

    try {
      session.getAsyncRemote().setSendTimeout(TIMEOUT);
      session
          .getAsyncRemote()
          .sendText(
              message,
              result -> {
                if (!result.isOK()) {
                  failDelivery(
                      session, delivery, "WebSocket send failed: " + result.getException());
                  return;
                }
                sendNextMessage(session, delivery);
              });
    } catch (RuntimeException exception) {
      failDelivery(session, delivery, "WebSocket send failed: " + exception.getMessage());
    }
  }

  private static void failDelivery(Session session, OutboundDeliveryState delivery, String reason) {
    synchronized (delivery) {
      delivery.failed = true;
      delivery.sending = false;
      delivery.pendingMessages.clear();
      delivery.pendingMeterMessage = null;
    }
    warningDebounced(
        "websocket-send-" + session.getId(),
        "Stopping WebSocket sends for session " + session.getId() + ": " + reason);
  }

  public static void addTestSession(Session testSession) {
    sessions.add(testSession);
    connectionStates.put(testSession, new ConnectionState(false, null, null, true));
  }

  public static String getAccessRole(Session session) {
    ConnectionState state = connectionStates.get(session);
    if (state == null) {
      return AccessPolicy.POWER_ROLE;
    }
    return state.accessRole == null ? "" : state.accessRole;
  }

  private static JsonObject jsonDetails(String message) {
    JsonObject obj = new JsonObject();
    obj.addProperty("details", message);
    return obj;
  }
}
