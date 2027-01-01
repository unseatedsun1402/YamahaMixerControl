package MidiControl.Server;

import MidiControl.Access.AccessPolicy;
import MidiControl.ControlServer.GuiInputHandler;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.Controls.ControlInstance;
import MidiControl.DeskDiscovery.DeskProfile;
import MidiControl.DeskDiscovery.DeskProfileLoader;
import MidiControl.MidiDeviceManager.CoalesceEngine;
import MidiControl.MidiDeviceManager.MidiDeviceDTO;
import MidiControl.MidiDeviceManager.MidiIOManager;
import MidiControl.MidiDeviceManager.ServerSettings;
import MidiControl.MidiDeviceManager.TransportMode;
import MidiControl.Osc.OscTransport;
import MidiControl.Routing.HardwareOutputRouter;
import MidiControl.Routing.WebSocketEndpoint;
import MidiControl.Server.EventStream.ServerEvents;
import MidiControl.Server.EventStream.ServerResponses;
import MidiControl.Server.Protocol.NotifyClients;
import MidiControl.Server.Protocol.ServerEvent;
import MidiControl.Server.Protocol.ServerRequest;
import MidiControl.Server.Protocol.ServerRequestParser;
import MidiControl.SysexUtils.MappingFiles;
import MidiControl.SysexUtils.SysexMapping;
import MidiControl.SysexUtils.SysexMappingLoader;
import MidiControl.SysexUtils.SysexParser;
import MidiControl.UserInterface.ChannelName.ChannelNameAssembler;
import MidiControl.UserInterface.ChannelName.ChannelNameBroadcaster;
import MidiControl.UserInterface.DTO.UiModelDTO;
import MidiControl.UserInterface.Meter.MeterCategory;
import MidiControl.UserInterface.Meter.MeterSource;
import MidiControl.UserInterface.UiModelService;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import jakarta.websocket.Session;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class ServerRouter {

  private final UiModelService uiModels;
  private final Gson gson = new Gson();
  private final SubscriptionManager subscriptions;
  private final GuiInputHandler guiInputHandler;
  private final HardwareOutputRouter outputRouter;
  private final ServerRequestParser requestParser;

  private long lastMeterRefreshNanos;
  private static final Logger logger = Logger.getLogger(ServerRouter.class.getName());
  private final MidiIOManager ioManager;
  private volatile CanonicalRegistry registry;
  private StateRehydrationService rehydrationService;
  private ServerSettings serverSettings = new ServerSettings();
  private OscTransport oscTransport;

  private static final long TIMEOUT_MS = 10_000;
  private static final long METER_REFRESH_INTERVAL_NANOS =
      TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
  private static boolean debug = false;

  public ServerRouter(
      UiModelService uiModels,
      SubscriptionManager subscriptions,
      CanonicalRegistry registry,
      MidiIOManager ioManager) {
    this.uiModels = uiModels;
    this.subscriptions = subscriptions;
    this.registry = registry;
    this.ioManager = ioManager;
    this.outputRouter = new HardwareOutputRouter(registry, this.ioManager);
    this.guiInputHandler = new GuiInputHandler(outputRouter);
    this.rehydrationService = null;
    this.requestParser = new ServerRequestParser(gson);
  }

  public void injectApp(StateRehydrationService serv) {
    this.rehydrationService = serv;
  }

  public void setRegistry(CanonicalRegistry registry) {
    this.registry = registry;
    outputRouter.setRegistry(registry);
  }

  public static void enableDebug() {
    debug = true;
  }

  public void handleMessage(Session session, String message) {
    ServerRequest req = requestParser.parse(message);

    String type = req.type();
    String requestId = req.requestId();
    JsonObject payload = req.payload();

    switch (type) {
      case "get-ui-model":
        handleGetUiModel(session, requestId, payload);
        break;
      case "set-control-value":
        handleSetControlValue(session, requestId, payload);
        break;
      case "subscribe-context":
        handleSubscribe(session, requestId, payload);
        break;
      case "unsubscribe-context":
        handleUnsubscribe(session, requestId, payload);
        break;
      case "list-midi-devices":
        handleListMidiDevices(session, requestId);
        break;
      case "set-midi-device":
        handleSetMidiDevice(session, requestId, payload);
        break;
      case "get-settings":
        handleGetSettings(session, requestId);
        break;
      case "apply-midi-settings":
        handleApplyMidiSettings(session, requestId, payload);
        break;
      case "save-midi-settings":
        handleSaveMidiSettings(session, requestId, payload);
        break;
      case "get-access-policy":
        handleGetAccessPolicy(session, requestId);
        break;
      case "save-access-policy":
        handleSaveAccessPolicy(session, requestId, payload);
        break;
      case "trigger-rehydration":
        handleTriggerRehydration(session, requestId);
        break;
      case "request-meters":
        handleRequestMeters(session, requestId, payload);
        break;
      case "meter-keep-alive":
        handleMeterKeepAlive();
        break;
      case "request-channel-names":
        handleRequestChannelNames(session, requestId, payload);
        break;
      case "register-session":
        handleRegisterSession(session, requestId, payload);
        break;
      case "set-debug-flag":
        handleSetDebugFlag(session, requestId, payload);
        break;
      default:
        ServerResponses.error(session, requestId, "UNKNOWN_TYPE", "Unknown message type: " + type);
        break;
    }
  }

  private boolean requirePowerUser(
      Session session, String requestId, String operation) {
    if (AccessPolicy.POWER_ROLE.equals(WebSocketEndpoint.getAccessRole(session))) {
      return true;
    }
    ServerResponses.error(
        session,
        requestId,
        "ACCESS_DENIED",
        "Only power users may " + operation);
    return false;
  }

  private void handleSetDebugFlag(Session session, String requestId, JsonObject payload) {
    if (!requirePowerUser(session, requestId, "change server diagnostics")) {
      return;
    }
    String flag = payload.has("flag") ? payload.get("flag").getAsString() : null;

    if ("logging-level".equals(flag)) {
      String level = payload.has("level") ? payload.get("level").getAsString() : "info";
      DebugController.setLoggingLevel(level);
      logger.info(String.format("Logging level set to: %s", level));
      ServerResponses.ackOk(session, requestId);
      return;
    }

    boolean enabled = payload.has("enabled") ? payload.get("enabled").getAsBoolean() : false;

    DebugController.set(flag, enabled);

    logger.info(String.format("Debug flag %s -> %s", flag, enabled));

    ServerResponses.ackOk(session, requestId);
  }

  private void handleRequestChannelNames(Session session, String requestId, JsonObject payload) {
    logger.info("Channel name request: " + requestId);
    Map<String, String> knownNames = ChannelNameAssembler.getChannelNames();
    Set<String> keys = knownNames.keySet();
    for (String key : keys) {
      WebSocketEndpoint.send(session, ChannelNameBroadcaster.toJson(key, knownNames.get(key)));
    }
  }

  private synchronized void handleMeterKeepAlive() {
    long now = System.nanoTime();
    if ((now - lastMeterRefreshNanos) > METER_REFRESH_INTERVAL_NANOS
        && rehydrationService != null) {
      lastMeterRefreshNanos = now;
      NotifyClients.publish(
          ServerEvent.warning("KEEP_ALIVE", "Meter keep-alive timeout – forcing meter refresh"));
      rehydrationService.requestMeters();
    }
  }

  private void handleRequestMeters(Session session, String requestId, JsonObject payload) {
    if (rehydrationService == null) {
      ServerResponses.error(
          session, requestId, "METERS_UNAVAILABLE", "Meter service is unavailable");
      return;
    }

    try {
      int categoryCode = parseMeterCategory(payload);
      int sourceCode = parseMeterSource(payload);
      int startChannel = payload.get("startChannel").getAsInt();
      int channelCount = payload.get("channelCount").getAsInt();
      rehydrationService.requestMeters(categoryCode, sourceCode, startChannel, channelCount);
      if (requestId != null) {
        ServerResponses.ackOk(session, requestId);
      }
    } catch (IllegalArgumentException | IllegalStateException exception) {
      ServerResponses.error(session, requestId, "INVALID_METER_REQUEST", exception.getMessage());
    } catch (NullPointerException exception) {
      ServerResponses.error(
          session,
          requestId,
          "INVALID_METER_REQUEST",
          "category, source, startChannel, and channelCount are required");
    }
  }

  private static int parseMeterCategory(JsonObject payload) {
    if (!payload.has("category")) {
      throw new IllegalArgumentException("category is required");
    }
    var value = payload.get("category");
    MeterCategory category =
        value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
            ? MeterCategory.fromInt(value.getAsInt())
            : MeterCategory.fromName(value.getAsString());
    if (category == MeterCategory.UNKNOWN || category == MeterCategory.DISABLE) {
      throw new IllegalArgumentException("Unsupported meter category");
    }
    return category.getCode();
  }

  private static int parseMeterSource(JsonObject payload) {
    if (!payload.has("source")) {
      throw new IllegalArgumentException("source is required");
    }
    var value = payload.get("source");
    if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
      int source = value.getAsInt();
      if (source >= 0 && source <= 127) {
        return source;
      }
    } else {
      MeterSource source = MeterSource.fromName(value.getAsString());
      if (source != MeterSource.UNKNOWN) {
        return source.getCode();
      }
    }
    throw new IllegalArgumentException("Unsupported meter source");
  }

  private void handleGetUiModel(Session session, String requestId, JsonObject payload) {

    String uiType =
        payload.has("uiType") ? payload.get("uiType").getAsString() : "basic-input-view";

    UiModelDTO model;
    JsonObject out = new JsonObject();

    String contextId = payload.get("contextId").getAsString();
    model = uiModels.buildUiModel(contextId, uiType);
    if (model == null) {
      ServerResponses.error(
          session, requestId, "UNKNOWN_UI_MODEL", "Unable to build UI model for " + contextId);
      return;
    }
    String accessRole = WebSocketEndpoint.getAccessRole(session);
    if (!AccessPolicy.POWER_ROLE.equals(accessRole)) {
      model.controls.forEach(
          control -> {
            ControlInstance instance = registry.resolveCanonicalId(control.canonicalId);
            control.readOnly =
                control.readOnly
                    || instance == null
                    || !AccessPolicy.canChange(accessRole, instance);
          });
    }
    out.addProperty("contextId", model.contextId);

    JsonObject response = new JsonObject();
    response.addProperty("type", "ui-model");
    if (requestId != null) response.addProperty("requestId", requestId);

    out.add("controls", gson.toJsonTree(model.controls));
    out.add("metadata", gson.toJsonTree(model.metadata));
    out.addProperty("viewType", uiType);
    response.add("payload", out);

    WebSocketEndpoint.send(session, response.toString());
  }

  private boolean isInputPatch(String canonicalId) {
    return canonicalId.startsWith("kPatchInInput.kPatchIn.")
        || canonicalId.startsWith("kChannelInput.kChannelIn.");
  }

  private void handleSetControlValue(Session session, String requestId, JsonObject payload) {
    String canonicalId = payload.get("canonicalId").getAsString();
    int value = payload.get("value").getAsInt();
    if (debug) logger.fine("Update from " + canonicalId + " val: " + value);

    ControlInstance ci = registry.resolveCanonicalId(canonicalId);
    if (ci != null) {
      if (!AccessPolicy.canChange(WebSocketEndpoint.getAccessRole(session), ci)) {
        ServerResponses.error(
            session,
            requestId,
            "ACCESS_DENIED",
            "This control is not enabled for the selected mix role");
        return;
      }
      int previousValue = ci.getValue();
      ci.updateValue(value);
      guiInputHandler.handleGuiChange(canonicalId, value);
      if (previousValue != value) {
        subscriptions.broadcastControlUpdate(canonicalId, value, session);
        if (isInputPatch(canonicalId)) {
          subscriptions.broadcastBankRefresh("bank.inputs");
        }
      }
      ServerResponses.ackOk(session, requestId);
    } else {
      logger.warning("Unknown canonicalId in set-control-value: " + canonicalId);

      NotifyClients.publish(
          ServerEvent.error("PROTOCOL", "Unknown canonicalId received: " + canonicalId, payload));

      ServerResponses.error(
          session,
          requestId,
          "UNKNOWN_CANONICAL_ID",
          "Unknown canonicalId in set-control-value: " + canonicalId);
    }
  }

  private void handleSubscribe(Session session, String requestId, JsonObject payload) {
    String contextId = payload.get("contextId").getAsString();
    subscriptions.subscribe(session, contextId);
    if (debug) logger.info("Session: " + session.getId() + " subscribed to " + contextId);
    ServerResponses.ackOk(session, requestId);
    logger.fine("Received subscribe request from " + session.getId());
  }

  private void handleUnsubscribe(Session session, String requestId, JsonObject payload) {
    String contextId = payload.get("contextId").getAsString();
    subscriptions.unsubscribe(session, contextId);
    ServerResponses.ackOk(session, requestId);
    logger.fine("Received unsubscribe request from " + session.getId());
  }

  private void handleListMidiDevices(Session session, String requestId) {
    List<MidiDeviceDTO> devices = ioManager.listDeviceDTOs();

    JsonObject response = new JsonObject();
    response.addProperty("type", "midi-device-list");
    if (requestId != null) response.addProperty("requestId", requestId);

    JsonArray arr = new JsonArray();
    for (MidiDeviceDTO d : devices) {
      JsonObject o = new JsonObject();
      o.addProperty("id", d.id);
      o.addProperty("name", d.name);
      o.addProperty("description", d.description);
      o.addProperty("vendor", d.vendor);
      o.addProperty("version", d.version);
      o.addProperty("canInput", d.canInput);
      o.addProperty("canOutput", d.canOutput);
      arr.add(o);
    }

    JsonObject payload = new JsonObject();
    payload.add("devices", arr);
    response.add("payload", payload);

    WebSocketEndpoint.send(session, response.toString());
  }

  private void handleGetSettings(Session session, String requestId) {
    logger.info("Getting current settings");
    serverSettings.reloadSettings();
    JsonObject response = new JsonObject();
    response.addProperty("inputDeviceId", serverSettings.getInputDeviceIndex());
    response.addProperty("inputDeviceName", serverSettings.getInputDeviceName());
    response.addProperty("outputDeviceId", serverSettings.getOutputDeviceIndex());
    response.addProperty("outputDeviceName", serverSettings.getOutputDeviceName());
    response.addProperty("consoleType", serverSettings.getConsoleName());
    response.addProperty("oscHostAddress", serverSettings.getOscHostAddress());
    response.addProperty("oscPort", serverSettings.getOscPort());
    response.addProperty("inputMidiChannel", serverSettings.getInputMidiChannel());
    response.addProperty("outputMidiChannel", serverSettings.getOutputMidiChannel());
    try {
      response.addProperty("throughputProfile", ioManager.getThroughputProfile().name());
      response.addProperty(
          "preferNrpn", ioManager.getTransportMode() == TransportMode.NRPN);
      response.addProperty(
          "preferNrpn", ioManager.getTransportMode() == TransportMode.NRPN);
    } catch (IllegalStateException | NullPointerException e) {
      response.addProperty("throughputProfile", "SAFE_DIN");
    }
    try {
      List<AccessPolicy.AccessRole> roles = AccessPolicy.availableRoles(registry);
      response.add("accessRoles", gson.toJsonTree(roles));
      if (AccessPolicy.POWER_ROLE.equals(WebSocketEndpoint.getAccessRole(session))) {
        Set<String> roleIds =
            roles.stream().map(role -> role.id()).collect(java.util.stream.Collectors.toSet());
        response.add("accessPins", gson.toJsonTree(AccessPolicy.pinsFor(roleIds)));
      }
    } catch (java.io.IOException exception) {
      logger.severe("Unable to include access policy in settings: " + exception.getMessage());
      response.addProperty("accessPolicyError", exception.getMessage());
    }
    ServerResponses.ack(session, requestId, response);
  }

  private void handleSetMidiDevice(Session session, String requestId, JsonObject payload) {
    if (!requirePowerUser(session, requestId, "select MIDI devices")) {
      return;
    }
    int index = payload.get("deviceId").getAsInt();
    boolean ok = ioManager.trySetOutputDevice(index);

    ServerResponses.ackStatus(session, requestId, ok);

    if (ok) {
      logger.info("Session[" + session.getId() + "] selected MIDI output device index " + index);

      NotifyClients.publish(
          ServerEvent.info("MIDI", "MIDI output device switched to index " + index));
    } else {
      logger.warning(
          "Session[" + session.getId() + "] failed to select MIDI output device index " + index);

      NotifyClients.publish(
          ServerEvent.error("MIDI", "Failed to select MIDI output device index " + index, payload));
    }
  }

  private int parseInputMidiChannel(JsonObject payload) {
    if (!payload.has("inputMidiChannel")) return -1;
    com.google.gson.JsonPrimitive value =
        payload.get("inputMidiChannel").getAsJsonPrimitive();
    if (value.isString()) {
      String text = value.getAsString();
      if ("omni".equalsIgnoreCase(text) || "-1".equals(text)) return -1;
      try {
        return value.getAsInt();
      } catch (NumberFormatException e) {
        return -1;
      }
    }
    int channel = value.getAsInt();
    return channel < 0 ? -1 : channel;
  }

  private boolean handleApplyMidiSettings(Session session, String requestId, JsonObject payload) {
    if (!requirePowerUser(session, requestId, "apply MIDI settings")) {
      return false;
    }
    logger.info("Applying new settings " + payload.toString());
    int newInput = payload.get("inputDeviceId").getAsInt();
    int newOutput = payload.get("outputDeviceId").getAsInt();
    String mappingString = payload.get("consoleType").getAsString();
    int inputMidiChannel = parseInputMidiChannel(payload);
    int outputMidiChannel =
        payload.has("outputMidiChannel") ? payload.get("outputMidiChannel").getAsInt() : -1;
    boolean safeprofile = payload.has("safeprofile") && payload.get("safeprofile").getAsBoolean();
    boolean mainprofile = payload.has("mainprofile") && payload.get("mainprofile").getAsBoolean();
    boolean highprofile = payload.has("highprofile") && payload.get("highprofile").getAsBoolean();
    boolean preferNrpn =
        payload.has("preferNrpn") && payload.get("preferNrpn").getAsBoolean();
    ioManager.setTransportMode(preferNrpn ? TransportMode.NRPN : TransportMode.SYSEX);

    boolean outOk;
    boolean inOk;
    boolean profileLoaded;
    String oscHost = null;
    int oscPort = 10023;
    if ("behringer.x32.osc".equals(mappingString)) {
      try {
        DeskProfile profile =
            DeskProfileLoader.loadFromResource("MidiControl/profiles/behringer_x32_osc.json");
        this.registry.reloadProfile(profile);
        outputRouter.setRegistry(registry);
        oscHost =
            payload.has("oscHostAddress")
                ? payload.get("oscHostAddress").getAsString().trim()
                : serverSettings.getOscHostAddress();
        oscPort =
            payload.has("oscPort")
                ? payload.get("oscPort").getAsInt()
                : serverSettings.getOscPort();
        if (oscHost == null || oscHost.isBlank()) {
          throw new IllegalArgumentException("OSC host address is required for X32");
        }
        if (oscTransport == null) {
          oscTransport = new OscTransport(profile, registry);
        } else {
          oscTransport.close();
          oscTransport.setRegistry(registry);
        }
        oscTransport.open(oscHost, oscPort);
        
        // Wait for /xinfo response to verify X32 is reachable
        boolean verified = false;
        try {
          verified = oscTransport.waitForVerification(3000); // Wait up to 3 seconds
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          verified = false;
        }
        
        if (!verified) {
          oscTransport.close();
          throw new IOException("X32 not reachable - no /xinfo response received");
        }
        
        outputRouter.setOscTransport(oscTransport);
        profileLoaded = true;
        inOk = true;
        outOk = true;
        
        // Log successful connection
        String xinfoResponse = oscTransport.getLastXinfoResponse();
        logger.info("X32 OSC connection verified. /xinfo response: " + 
                   (xinfoResponse != null ? xinfoResponse : "No details"));
      } catch (IllegalArgumentException | IOException exception) {
        profileLoaded = false;
        inOk = false;
        outOk = false;
        logger.warning("Failed to load X32 OSC profile: " + exception.getMessage());
        NotifyClients.publish(
            ServerEvent.error(
                "X32_CONNECTION", 
                "X32 connection failed: " + exception.getMessage()));
      }
    } else {
      if (oscTransport != null) {
        oscTransport.close();
      }
      outputRouter.setOscTransport(null);
      outOk = ioManager.trySetOutputDevice(newOutput);
      inOk = ioManager.trySetInputDevice(newInput);
      profileLoaded = false;
    }

    if (safeprofile)
      ioManager.setThroughputProfile(
          MidiControl.MidiDeviceManager.MidiSendEngine.ThroughputProfile.SAFE_DIN);
    else if (mainprofile)
      ioManager.setThroughputProfile(
          MidiControl.MidiDeviceManager.MidiSendEngine.ThroughputProfile.FAST_USB);
    else if (highprofile)
      ioManager.setThroughputProfile(
          MidiControl.MidiDeviceManager.MidiSendEngine.ThroughputProfile.FAST_RTP);
    else
      ioManager.setThroughputProfile(
          MidiControl.MidiDeviceManager.MidiSendEngine.ThroughputProfile.SAFE_DIN);

    List<SysexMapping> newMappings =
        "behringer.x32.osc".equals(mappingString)
            ? null
            : SysexMappingLoader.loadMappingsFromResource(MappingFiles.getFilePathByKey(mappingString));
    if (profileLoaded) {
      logger.info("X32 OSC desk profile loaded " + mappingString);
      ServerEvents.registryChanged(mappingString, Long.toString(System.currentTimeMillis()));
    } else if (newMappings != null) {
      this.registry.reloadMappings(newMappings, new SysexParser(newMappings), mappingString);
      outputRouter.setRegistry(registry);
      registry.setMidiChannel(inputMidiChannel, outputMidiChannel);
      if (uiModels instanceof MidiServer midiServer) {
        midiServer.setMidiChannels(inputMidiChannel, outputMidiChannel);
      }
      CoalesceEngine coalesceEngine = ioManager.getCoalesceEngine();
      if (coalesceEngine != null) coalesceEngine.onChange(mappingString);
      logger.info("New registry loaded " + mappingString);
      ServerEvents.registryChanged(mappingString, Long.toString(System.currentTimeMillis()));
    } else {
      NotifyClients.publish(
          ServerEvent.error(
              "MAPPING", "Failed to load SYSEX mappings for console type " + mappingString));
    }

    JsonObject p = new JsonObject();
    p.addProperty("type", "apply-settings");
    p.addProperty("midi_status", (inOk && outOk) ? "ok" : "error");
    p.addProperty("mapping_status", (profileLoaded || newMappings != null) ? "ok" : "error");
    
    // Add X32 specific status if applicable
    if ("behringer.x32.osc".equals(mappingString) && oscTransport != null) {
      p.addProperty("osc_status", oscTransport.getConnectionStatus().name().toLowerCase());
      String xinfoResponse = oscTransport.getLastXinfoResponse();
      if (xinfoResponse != null) {
        p.addProperty("xinfo_response", xinfoResponse);
      }
      p.addProperty("osc_host", oscHost);
      p.addProperty("osc_port", oscPort);
    }
    
    ServerResponses.ack(session, requestId, p);

    return inOk && outOk && (profileLoaded || newMappings != null);
  }

  private void handleTriggerRehydration(Session session, String requestId) {
    if (!requirePowerUser(session, requestId, "sync desk state")) {
      return;
    }
    if (rehydrationService == null) {
      ServerResponses.error(
          session, requestId, "REHYDRATION_UNAVAILABLE", "Rehydration service is unavailable");
      return;
    }
    if (!ioManager.hasValidDevices()) {
      ServerResponses.error(
          session, requestId, "REHYDRATION_UNAVAILABLE", "No valid MIDI devices are open");
      return;
    }

    logger.info("Rehydration manually triggered from settings page");
    rehydrationService.rehydrate();
    ServerResponses.ackOk(session, requestId);
  }

  private void handleSaveMidiSettings(Session session, String requestId, JsonObject payload) {
    if (!requirePowerUser(session, requestId, "save MIDI settings")) {
      return;
    }
    logger.info("Saving settings " + payload.toString());
    int newInput = payload.get("inputDeviceId").getAsInt();
    int newOutput = payload.get("outputDeviceId").getAsInt();
    String consoleName = payload.get("consoleType").getAsString();
    int inputMidiChannel = parseInputMidiChannel(payload);
    int outputMidiChannel =
        payload.has("outputMidiChannel") ? payload.get("outputMidiChannel").getAsInt() : -1;
    boolean preferNrpn =
        payload.has("preferNrpn") && payload.get("preferNrpn").getAsBoolean();

    if (handleApplyMidiSettings(session, requestId, payload)) {
      String inputName =
          ioManager.getMidiIn() != null && ioManager.getMidiIn().getDeviceInfo() != null
              ? ioManager.getMidiIn().getDeviceInfo().getName()
              : "Unknown";
      String outputName =
          ioManager.getMidiOut() != null && ioManager.getMidiOut().getDeviceInfo() != null
              ? ioManager.getMidiOut().getDeviceInfo().getName()
              : "Unknown";
      serverSettings.newSettings(newInput, inputName, newOutput, outputName, consoleName);
      if (payload.has("oscHostAddress")) {
        serverSettings.setOscHostAddress(payload.get("oscHostAddress").getAsString().trim());
      }
      if (payload.has("oscPort")) {
        serverSettings.setOscPort(payload.get("oscPort").getAsInt());
      }
      serverSettings.setMidiChannels(inputMidiChannel, outputMidiChannel);
      serverSettings.setTransportMode(
          preferNrpn ? TransportMode.NRPN : TransportMode.SYSEX);
      boolean saved = serverSettings.saveSettings();
      if (saved) {
        JsonObject response = new JsonObject();
        response.addProperty("inputDeviceId", serverSettings.getInputDeviceIndex());
        response.addProperty("inputDeviceName", serverSettings.getInputDeviceName());
        response.addProperty("outputDeviceId", serverSettings.getOutputDeviceIndex());
        response.addProperty("outputDeviceName", serverSettings.getOutputDeviceName());
        response.addProperty("consoleType", serverSettings.getConsoleName());
        response.addProperty("oscHostAddress", serverSettings.getOscHostAddress());
        response.addProperty("oscPort", serverSettings.getOscPort());
        response.addProperty("inputMidiChannel", serverSettings.getInputMidiChannel());
        response.addProperty("outputMidiChannel", serverSettings.getOutputMidiChannel());
        response.addProperty("throughputProfile", ioManager.getThroughputProfile().name());
        ServerResponses.ack(session, requestId, response);
        logger.info("Settings saved successfully");
      } else {
        ServerResponses.error(session, requestId, "SAVE_FAILED", "Failed to save settings to file");
        logger.warning("Settings save verification failed");
      }
    } else {
      JsonObject response = new JsonObject();
      response.addProperty("status", "error");
      response.addProperty("reason", "Failed to apply settings");
      ServerResponses.ack(session, requestId, response);
      logger.warning("Failed to save settings, configuration not accepted: " + payload);
    }
  }

  private void handleRegisterSession(Session session, String requestId, JsonObject payload) {
    String sessionType = payload.get("sessionType").getAsString();
    subscriptions.registerSessionType(session, sessionType);
    ServerResponses.ackOk(session, requestId);
  }

  private void handleGetAccessPolicy(Session session, String requestId) {
    if (!AccessPolicy.POWER_ROLE.equals(WebSocketEndpoint.getAccessRole(session))) {
      ServerResponses.error(
          session,
          requestId,
          "ACCESS_DENIED",
          "Only a power user or localhost session may view mix PINs");
      return;
    }
    try {
      List<AccessPolicy.AccessRole> roles = AccessPolicy.availableRoles(registry);
      Set<String> roleIds =
          roles.stream().map(role -> role.id()).collect(java.util.stream.Collectors.toSet());
      Map<String, String> pins = AccessPolicy.pinsFor(roleIds);
      JsonObject response = new JsonObject();
      response.add("accessRoles", gson.toJsonTree(roles));
      response.add("accessPins", gson.toJsonTree(pins));
      ServerResponses.ack(session, requestId, response);
    } catch (java.io.IOException exception) {
      logger.severe("Unable to load access policy: " + exception.getMessage());
      ServerResponses.error(
          session, requestId, "ACCESS_POLICY_UNAVAILABLE", exception.getMessage());
    }
  }

  private void handleSaveAccessPolicy(Session session, String requestId, JsonObject payload) {
    if (!AccessPolicy.POWER_ROLE.equals(WebSocketEndpoint.getAccessRole(session))) {
      ServerResponses.error(
          session,
          requestId,
          "ACCESS_DENIED",
          "Only a power user or localhost session may change mix PINs");
      return;
    }
    try {
      List<AccessPolicy.AccessRole> roles = AccessPolicy.availableRoles(registry);
      Set<String> allowedRoles =
          roles.stream()
              .map(role -> role.id())
              .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
      if (!payload.has("pins") || !payload.get("pins").isJsonObject()) {
        ServerResponses.error(
            session, requestId, "INVALID_ACCESS_POLICY", "An access PIN object is required");
        return;
      }
      Map<String, String> pins = new LinkedHashMap<>();
      JsonObject pinValues = payload.getAsJsonObject("pins");
      for (Map.Entry<String, JsonElement> entry : pinValues.entrySet()) {
        if (!entry.getValue().isJsonPrimitive()
            || !entry.getValue().getAsJsonPrimitive().isString()) {
          ServerResponses.error(
              session, requestId, "INVALID_ACCESS_POLICY", "PIN values must be strings");
          return;
        }
        pins.put(entry.getKey(), entry.getValue().getAsString());
      }
      AccessPolicy.savePins(pins, allowedRoles);
      ServerResponses.ackOk(session, requestId);
    } catch (java.io.IOException exception) {
      logger.severe("Unable to save access policy: " + exception.getMessage());
      ServerResponses.error(
          session, requestId, "ACCESS_POLICY_SAVE_FAILED", exception.getMessage());
    }
  }

  public HardwareOutputRouter getOutputRouter() {
    return outputRouter;
  }
}
