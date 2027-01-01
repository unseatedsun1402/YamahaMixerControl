import { WebSocketClient } from "./websocketClient.js";
import { DeskStatusWidget } from "./widgets/liveness.js";
import { renderHiddenPatchControls } from "./widgets/patch-matrix.js";
import { renderPatchMatrixOverlay } from "./widgets/patch-matrix.js";
import { applyControlUpdate } from './partial-update.js';
import { buildPatchRibbon } from "./view-ribbon.js";
import { installAuthentication } from "./authentication.js";
import { renderControl } from "./control-renderer.js";

console.log(">>> settings.js LOADED <<<");

const ws = new WebSocketClient(`ws://${location.host}/endpoint`);
installAuthentication(ws);
const SERVER_LOG_LIMIT = 50;
let serverLogBuffer = [];
window.addEventListener("beforeunload", saveLogsToLocalStorage);

const serverLog = document.getElementById("server-log");
const deskStatusWidget = new DeskStatusWidget(document.getElementById("desk-status"));

const patchMatrix = document.getElementById("patch-matrix");
const monitorControls = document.getElementById("monitor-controls");
let pendingMonitorModel = null;
let currentSettings = {
  inputDeviceId: -1,
  outputDeviceId: -1,
  consoleType: "empty",
  inputMidiChannel: -1,
  outputMidiChannel: -1
};

const uiThemeSelect = document.getElementById("ui-theme");
if (uiThemeSelect && window.MixerThemes) {
  uiThemeSelect.value = window.MixerThemes.getThemePreference();
  uiThemeSelect.addEventListener("change", () => {
    window.MixerThemes.setThemePreference(uiThemeSelect.value);
  });
}

function requestMonitorControls() {
    pendingMonitorModel = null;
    pendingMonitorBankRequest = ws.requestBank("bank.monitor");
    monitorControls.textContent = "Loading mixer controls...";
}

document.querySelector('[data-tab="monitor"]').addEventListener("click", requestMonitorControls);

window.patchBanks = [
    { id: "bank.inputs", label: "INPUT" },
    { id: "bank.slot", label: "SLOT" },
    { id: "bank.omni", label: "OMNI" },
    { id: "bank.digital2tr", label: "2TR" },
];

function configurePatchBanks(consoleType) {
    window.patchBanks = [
        { id: "bank.inputs", label: "INPUT" },
        { id: "bank.slot", label: "SLOT" },
        { id: "bank.omni", label: "OMNI" },
        { id: "bank.digital2tr", label: "2TR" },
    ];
    if (!window.patchBanks.some(bank => bank.id === window.currentBankId)) {
        window.currentBankId = "bank.inputs";
        if (window.ribbonInitialised) {
            pendingPatchBankRequest = ws.requestBank("bank.inputs");
        }
    }
    if (window.ribbonInitialised) {
        buildPatchRibbon(selectPatchBank);
    }
}


document.querySelector('[data-tab="patching"]').addEventListener("click", () => {
    console.info("[Settings] Entering patching mode");

    window.currentDomain = "patching";
    window.currentView = "patch-view";
    window.currentBank = 0;
    window.ribbonInitialised = false;
    window.currentBankId = "bank.inputs";

    buildPatchRibbon(selectPatchBank);
    window.ribbonInitialised = true;

    pendingPatchBankRequest = ws.requestBank("bank.inputs");
});

function dump(obj) {
    return JSON.stringify(obj, null, 2);
}

ws.connect();
window.wsClient = ws;

let initialSettingsRequested = false;
let accessPolicyLoaded = false;

function setPowerUserSettingsState(isPowerUser) {
  const powerOnlySelectors = [
    "#midi-input-device",
    "#midi-output-device",
    "#rescan-devices",
    "#server-interface-select",
    "#apply-network-choice",
    "#console-type",
    "#input-channel",
    "#output-channel",
    "#safe-profile",
    "#main-profile",
    "#high-profile",
    "#prefer-nrpn",
    "#apply-settings",
    "#save-settings",
    "#trigger-rehydration",
    "#open-password-dialog",
    "#debug-resolution",
    "#show-canonical",
    "#reset-midi",
    "[data-tab=\"patching\"]"
  ];
  document.querySelectorAll(powerOnlySelectors.join(",")).forEach(control => {
    control.disabled = !isPowerUser;
  });
  document.querySelectorAll("#tab-patching button, #tab-diagnostics button")
      .forEach(control => {
        control.disabled = !isPowerUser;
      });
  const powerHelp = document.getElementById("password-setting-help");
  if (powerHelp && !isPowerUser) {
    powerHelp.textContent =
      "Unavailable until the power-user role is selected.";
  }
}

setPowerUserSettingsState(false);

function requestInitialSettings() {
  if (!ws.authenticated || initialSettingsRequested) return;
  initialSettingsRequested = true;
  ws.requestSettings();
  ws.requestAccessPolicy();
}

ws.on("connected", () => {
  console.log("[Settings] Connected, requesting device list...");
  ws.requestMidiDevices();
  loadServerInterfaceOptions();
  ws.setSessionType("settings");
  if (!document.getElementById("tab-monitor").hidden) requestMonitorControls();
  console.info(`[Settings] Registering session type ${ws.sessionType}`);
  requestInitialSettings();
});

ws.on("auth-status", payload => {
  setPowerUserSettingsState(payload.authenticated && ws.isPowerUser);
  if (payload.authenticated) requestInitialSettings();
});

ws.on("auth-result", payload => {
  setPowerUserSettingsState(payload.authenticated && ws.isPowerUser);
  if (payload.authenticated) requestInitialSettings();
});

ws.on("telemetry", updateTelemetry);
ws.on("server-event", handleServerEvent)
ws.on("diagnostics-history", restoreDiagnosticsHistory);
ws.on("REGISTRY_CHANGED", handleRegistryChanged);

ws.on("ack", (payload) => {
  if (payload?.type === "apply-settings"
      && document.getElementById("console-type").value === "behringer.x32.osc") {
    const connected = payload.osc_status === "verified";
    const host = payload.osc_host || document.getElementById("osc-host-address").value.trim();
    const port = payload.osc_port || document.getElementById("osc-port").value;
    updateOscStatus(
        connected ? "connected" : "error",
        connected
            ? `Connected to X32/M32 at ${host}:${port}`
            : "Could not verify the X32/M32. Check its address, port, and network connection.");
  }
  if (Array.isArray(payload?.accessRoles)) {
    renderAccessPolicy(payload, ws.isPowerUser);
  }
  if (payload?.inputDeviceId !== undefined || payload?.consoleType) {
    loadCurrentSettings(payload);
  }
  if (payload?.accessPolicyError) {
    renderAccessPolicyError(payload.accessPolicyError);
  }
});

ws.on("error", payload => {
  if (payload?.code === "ACCESS_POLICY_UNAVAILABLE"
      || payload?.code === "ACCESS_POLICY_SAVE_FAILED") {
    renderAccessPolicyError(payload.message || "Unable to load mix access PINs.");
  } else if (payload?.code === "ACCESS_DENIED") {
    showStatus(payload.message || "Only power users can change mix PINs.");
  }
});

ws.on("midi-device-list", (devices) => {
  console.log("[Settings] Received device list:", devices);
  populateDeviceDropdowns(devices);
});

function selectPatchBank(bankId) {
    window.currentDomain = "patching";
    window.currentView = "patch-view";

    window.currentBank = 0;
    window.ribbonInitialised = false;

    window.currentBankId = bankId;
    pendingPatchBankRequest = ws.requestBank(bankId);
}

let expectedChannels = 0;
let pendingPatchModels = new Set();
let pendingPatchBankRequest = null;
let pendingMonitorBankRequest = null;
ws.on("bank-refresh", (payload) => {
    if (payload?.bankId !== "bank.inputs") return;
    if (document.getElementById("tab-patching").hidden) return;
    pendingPatchBankRequest = ws.requestBank("bank.inputs");
});

ws.on("ui-bank", (bank) => {
    if (bank.contextId === "bank.monitor") {
        if (bank.__meta?.requestId &&
            bank.__meta.requestId !== pendingMonitorBankRequest) return;
        pendingMonitorBankRequest = null;
        monitorControls.replaceChildren();
        if (bank.contexts.length === 0) {
            monitorControls.textContent = "No monitor controls available for this mixer.";
        }
        for (const ctxId of bank.contexts) {
            ws.subscribe(ctxId);
            pendingMonitorModel = ws.requestUiModel(ctxId, "system-controls-view");
        }
        return;
    }
    if (bank.__meta?.requestId &&
        bank.__meta.requestId !== pendingPatchBankRequest) return;
    if (bank.contextId !== window.currentBankId) return;
    pendingPatchBankRequest = null;
    const container = document.getElementById("patch-matrix");

    container.innerHTML = "";
    container._hiddenControls = new Map();

    expectedChannels = bank.contexts.length;
    pendingPatchModels = new Set();

    console.info("Received ui bank - requesting uiModels: "+dump(bank));

    for (const ctxId of bank.contexts) {
        ws.subscribe(ctxId);
        pendingPatchModels.add(ws.requestUiModel(ctxId, "basic-patch-view"));
    }
});

ws.on("ui-model", model => {
    if (model.contextId === "monitor.0") {
        if (model.__meta?.requestId !== pendingMonitorModel) return;
        pendingMonitorModel = null;
        monitorControls.replaceChildren(...model.controls.map(renderControl));
        return;
    }
    if (model.__meta?.requestId &&
        !pendingPatchModels.has(model.__meta.requestId)) {
        console.debug("[Settings] Ignoring stale patch model:", model.contextId);
        return;
    }
    pendingPatchModels.delete(model.__meta?.requestId);

    if (model.viewType !== "basic-patch-view") {
        console.warn(`${model.viewType} is an unknown type and not handled`);
        return;
    }

    const container = document.getElementById("patch-matrix");

    renderHiddenPatchControls(model, container);

    if (container._hiddenControls.size === expectedChannels) {
        renderPatchMatrixOverlay(container);
    }
});

ws.on("control-update", (payload) => {
    if (payload.canonicalId.includes("kChannelIn")) {
        console.info("[Bootstrap] Control update:", payload);
    }
    applyControlUpdate(payload);
});

function updateOscStatus(state, message) {
  const status = document.getElementById("osc-connection-status");
  if (!status) return;

  status.hidden = false;
  status.dataset.status = state;
  status.querySelector(".connection-status-icon").textContent =
      state === "connected" ? "OK" : state === "connecting" ? "..." : "!";
  status.querySelector(".connection-status-text").textContent = message;
}

document.addEventListener("change", function (e) {
    if (!e.target.classList.contains("profile-toggle")) return;

    const group = e.target.getAttribute("data-group");
    const all = document.querySelectorAll('.profile-toggle[data-group="' + group + '"]');

    all.forEach(x => {
        if (x !== e.target) x.checked = false;
    });
});


document.getElementById("apply-settings").addEventListener("click", () => {
  if (!ws.authenticated) {
    showStatus("Authenticate before applying settings");
    return;
  }
  
  const consoleType = document.getElementById("console-type").value;
  const isOsc = consoleType === "behringer.x32.osc";
  
  if (isOsc) {
    const oscHostAddress = document.getElementById("osc-host-address").value.trim();
    if (!oscHostAddress) {
      showStatus("Enter X32 IP address");
      return;
    }
    updateOscStatus("connecting", "Connecting to X32...");
  }
  
  const inputDeviceId = parseInt(document.getElementById("midi-input-device").value, 10);
  const outputDeviceId = parseInt(document.getElementById("midi-output-device").value, 10);
  const inputMidiChannel = document.getElementById("input-channel").value;
  const outputMidiChannel = parseInt(document.getElementById("output-channel").value, 10);
  const oscHostAddress = document.getElementById("osc-host-address").value.trim();
  const oscPort = parseInt(document.getElementById("osc-port").value, 10);

  const settings = {
    inputDeviceId,
    outputDeviceId,
    consoleType,
    inputMidiChannel,
    outputMidiChannel,
    safeprofile: document.getElementById("safe-profile").checked,
    mainprofile: document.getElementById("main-profile").checked,
    highprofile: document.getElementById("high-profile").checked,
    preferNrpn: document.getElementById("prefer-nrpn").checked,
    oscHostAddress,
    oscPort
  };

  ws.applyMidiSettings(settings);
  
  if (isOsc) {
    showStatus("Connecting to X32...");
  } else {
    showStatus("Settings applied");
  }
});

document.getElementById("save-settings").addEventListener("click", () => {
  if (!ws.authenticated) {
    showStatus("Authenticate before saving settings");
    return;
  }
  const inputDeviceId = parseInt(document.getElementById("midi-input-device").value, 10);
  const outputDeviceId = parseInt(document.getElementById("midi-output-device").value, 10);
  const consoleType = document.getElementById("console-type").value;
  const inputMidiChannel = document.getElementById("input-channel").value;
  const outputMidiChannel = parseInt(document.getElementById("output-channel").value, 10);
  const oscHostAddress = document.getElementById("osc-host-address").value.trim();
  const oscPort = parseInt(document.getElementById("osc-port").value, 10);

  const settings = {
    inputDeviceId,
    outputDeviceId,
    consoleType,
    inputMidiChannel,
    outputMidiChannel,
    safeprofile: document.getElementById("safe-profile").checked,
    mainprofile: document.getElementById("main-profile").checked,
    highprofile: document.getElementById("high-profile").checked,
    preferNrpn: document.getElementById("prefer-nrpn").checked,
    oscHostAddress,
    oscPort
  };

  ws.saveMidiSettings(settings);
  showStatus("Settings saved");
});

document.getElementById("rescan-devices").addEventListener("click", () => {
  ws.requestMidiDevices();
});

document.getElementById("trigger-rehydration").addEventListener("click", () => {
  if (!ws.authenticated) {
    showStatus("Authenticate before syncing desk state");
    return;
  }
  ws.triggerRehydration();
  showStatus("Desk sync started");
});

function populateDeviceDropdowns(devices) {
  const inputSelect = document.getElementById("midi-input-device");
  const outputSelect = document.getElementById("midi-output-device");

  inputSelect.innerHTML = "";
  outputSelect.innerHTML = "";

  devices.forEach(d => {
    const opt = document.createElement("option");
    opt.value = d.id;
    opt.textContent = `${d.name} (${d.vendor})`;

    if (d.canInput) inputSelect.appendChild(opt.cloneNode(true));
    if (d.canOutput) outputSelect.appendChild(opt.cloneNode(true));
  });

  // Re-apply the current settings after populating options
  if (currentSettings.inputDeviceId !== -1) {
    inputSelect.value = String(currentSettings.inputDeviceId);
  }
  
  if (currentSettings.outputDeviceId !== -1) {
    outputSelect.value = String(currentSettings.outputDeviceId);
  }
}

function loadCurrentSettings(payload) {
  console.log("[Settings] Loading current settings:", payload);
  
  currentSettings.inputDeviceId = payload.inputDeviceId !== undefined ? payload.inputDeviceId : -1;
  currentSettings.outputDeviceId = payload.outputDeviceId !== undefined ? payload.outputDeviceId : -1;
  currentSettings.consoleType = payload.consoleType || "empty";
  currentSettings.oscHostAddress = payload.oscHostAddress || "";
  currentSettings.oscPort = payload.oscPort || 10023;
  currentSettings.throughputProfile = payload.throughputProfile || "SAFE_DIN";
  currentSettings.inputMidiChannel =
      payload.inputMidiChannel !== undefined ? payload.inputMidiChannel : -1;
  currentSettings.outputMidiChannel =
      payload.outputMidiChannel !== undefined ? payload.outputMidiChannel : -1;
  configurePatchBanks(currentSettings.consoleType);

  const inputSelect = document.getElementById("midi-input-device");
  const outputSelect = document.getElementById("midi-output-device");
  const consoleSelect = document.getElementById("console-type");

  if (currentSettings.inputDeviceId !== -1 && inputSelect && inputSelect.options.length > 0) {
    inputSelect.value = String(currentSettings.inputDeviceId);
  }

  if (currentSettings.outputDeviceId !== -1 && outputSelect && outputSelect.options.length > 0) {
    outputSelect.value = String(currentSettings.outputDeviceId);
  }

  if (currentSettings.consoleType !== "empty" && consoleSelect) {
    consoleSelect.value = currentSettings.consoleType;
  }
  document.getElementById("osc-host-address").value = currentSettings.oscHostAddress;
  document.getElementById("osc-port").value = String(currentSettings.oscPort);

    document.getElementById("input-channel").value =
      currentSettings.inputMidiChannel < 0
          ? "omni"
          : String(currentSettings.inputMidiChannel);
  document.getElementById("output-channel").value =
      String(currentSettings.outputMidiChannel);
      
  document.getElementById("safe-profile").checked =
      currentSettings.throughputProfile === "SAFE_DIN";
  document.getElementById("main-profile").checked =
      currentSettings.throughputProfile === "FAST_USB";
  document.getElementById("high-profile").checked =
      currentSettings.throughputProfile === "FAST_RTP";
  document.getElementById("prefer-nrpn").checked =
      payload.preferNrpn === true;

  console.log("[Settings] Current settings loaded:", currentSettings);
}

function showStatus(text) {
  let el = document.getElementById("settings-status");
  if (!el) {
    el = document.createElement("div");
    el.id = "settings-status";
    el.style.position = "fixed";
    el.style.bottom = "20px";
    el.style.right = "20px";
    el.style.background = getComputedStyle(document.documentElement).getPropertyValue("--mix-color-patch-selected").trim();
    el.style.color = getComputedStyle(document.documentElement).getPropertyValue("--mix-color-neutral-black").trim();
    el.style.padding = "10px 16px";
    el.style.borderRadius = "6px";
    el.style.fontWeight = "bold";
    el.style.opacity = "0";
    el.style.transition = "opacity 0.3s";
    document.body.appendChild(el);
  }

  el.textContent = text;
  el.style.opacity = 1;
  setTimeout(() => el.style.opacity = 0, 2000);
}

function renderAccessPolicy(payload, canEditPins = false) {
  const container = document.getElementById("mix-access-pins");
  const saveButton = document.getElementById("save-access-policy");
  const clearButton = document.getElementById("clear-access-policy");
  if (!container || !saveButton || !clearButton) return;

  container.replaceChildren();
  const pins = payload.accessPins || {};
  accessPolicyLoaded = true;
  for (const role of payload.accessRoles) {
    const label = document.createElement("label");
    label.className = "mix-access-pin-row";
    const labelText = document.createElement("span");
    labelText.className = "mix-access-pin-label";
    labelText.textContent = role.label;
    label.append(labelText);
    const input = document.createElement("input");
    input.type = "password";
    input.autocomplete = "off";
    input.maxLength = 1024;
    input.value = pins[role.id] || "";
    input.dataset.accessRole = role.id;
    input.placeholder = role.pinRequired ? "PIN is set" : "No PIN";
    label.append(input);
    container.append(label);
  }

  if (payload.accessRoles.length === 0) {
    container.textContent = "No Aux or Mix controls were discovered for this mixer.";
  }
  container.querySelectorAll("input").forEach(input => {
    input.disabled = !canEditPins;
  });
  saveButton.disabled = !canEditPins || payload.accessRoles.length === 0;
  clearButton.disabled = !canEditPins || payload.accessRoles.length === 0;
}

function renderAccessPolicyError(message) {
  const container = document.getElementById("mix-access-pins");
  if (!container || accessPolicyLoaded) return;
  container.textContent = message;
}

document.getElementById("save-access-policy").addEventListener("click", () => {
  const pins = {};
  if (!ws.isPowerUser) {
    showStatus("Only power users can change mix PINs.");
    return;
  }
  document.querySelectorAll("[data-access-role]").forEach(input => {
    pins[input.dataset.accessRole] = input.value;
  });
  ws.saveAccessPolicy(pins);
  showStatus("Mix access PINs saved");
});

document.getElementById("clear-access-policy").addEventListener("click", () => {
  if (!ws.isPowerUser) {
    showStatus("Only power users can change mix PINs.");
    return;
  }
  if (!window.confirm("Remove every Aux/Mix PIN? These roles will become open access.")) {
    return;
  }
  document.querySelectorAll("[data-access-role]").forEach(input => {
    input.value = "";
  });
  ws.saveAccessPolicy({});
  showStatus("All mix access PINs cleared");
});

window.setTimeout(() => {
  if (ws.authenticated && !accessPolicyLoaded) ws.requestAccessPolicy();
}, 1500);

async function loadServerInterfaceOptions() {
  const select = document.getElementById("server-interface-select");
  const applyButton = document.getElementById("apply-network-choice");
  if (!select) return;

  const url = new URL("get-server-ip", window.location.href);
  url.searchParams.set("action", "list");

  try {
    const response = await fetch(url, { cache: "no-store" });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);

    const result = await response.json();
    const options = Array.isArray(result?.payload) ? result.payload : [];

    select.innerHTML = "";

    if (!options.length) {
      const none = document.createElement("option");
      none.value = "";
      none.textContent = "No LAN interfaces found";
      select.appendChild(none);
      if (applyButton) applyButton.disabled = true;
      return;
    }

    options.forEach((optionData) => {
      const option = document.createElement("option");
      option.value = optionData.address || "";
      option.textContent = optionData.preferred
        ? `${optionData.address} (preferred)`
        : optionData.address;
      if (optionData.preferred) option.selected = true;
      select.appendChild(option);
    });

    if (applyButton) applyButton.disabled = false;
  }
  catch (error) {
    console.warn("[Settings] Failed to load interface list:", error);
    select.innerHTML = "";
    const fallback = document.createElement("option");
    fallback.value = "";
    fallback.textContent = "Unable to detect interfaces";
    select.appendChild(fallback);
    if (applyButton) applyButton.disabled = true;
  }
}

async function applyServerInterfaceSelection() {
  const select = document.getElementById("server-interface-select");
  if (!select || !select.value) {
    showStatus("No interface selected");
    return;
  }

  const url = new URL("get-server-ip", window.location.href);
  url.searchParams.set("action", "select");
  url.searchParams.set("preferredHost", select.value);

  try {
    const response = await fetch(url, { cache: "no-store" });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);

    const result = await response.json();
    const selected = result?.payload?.selected || select.value;
    showStatus(`Serving on ${selected}`);
    await loadServerInterfaceOptions();
  }
  catch (error) {
    console.warn("[Settings] Failed to update interface selection:", error);
    showStatus("Unable to save interface choice");
  }
}

document.getElementById("apply-network-choice")?.addEventListener("click", applyServerInterfaceSelection);

const passwordDialog = document.getElementById("system-password-dialog");
const passwordForm = document.getElementById("system-password-form");
const passwordInput = document.getElementById("system-password");
const passwordConfirmInput = document.getElementById("system-password-confirm");
const passwordStatus = document.getElementById("system-password-status");
const passwordSubmitButton = document.getElementById("submit-system-password");
const passwordDialogButton = document.getElementById("open-password-dialog");
const passwordHelp = document.getElementById("password-setting-help");
const normalizedHostname = window.location.hostname.replace(/^\[|\]$/g, "").toLowerCase();
const isLocalSession = normalizedHostname === "localhost"
    || normalizedHostname === "127.0.0.1"
    || normalizedHostname === "::1";

passwordDialogButton.disabled = !isLocalSession;
passwordDialogButton.title = isLocalSession
    ? ""
    : "Open settings on the server computer using localhost to set a password";
if (!isLocalSession) {
    passwordHelp.textContent =
        "Unavailable from this device. Open this page using localhost on the server computer to set a password.";
}

passwordDialogButton.addEventListener("click", () => {
    passwordStatus.textContent = "";
    passwordDialog.showModal();
    passwordInput.focus();
});

document.getElementById("cancel-password-dialog").addEventListener("click", () => {
    passwordDialog.close();
});

passwordDialog.addEventListener("close", () => {
    passwordForm.reset();
    passwordStatus.textContent = "";
    passwordSubmitButton.disabled = false;
});

passwordForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (passwordInput.value !== passwordConfirmInput.value) {
        passwordStatus.textContent = "The passwords do not match.";
        passwordConfirmInput.focus();
        return;
    }

    passwordSubmitButton.disabled = true;
    passwordStatus.textContent = "Saving password…";
    try {
        const url = new URL("set-system-password", window.location.href);
        const response = await fetch(url, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            cache: "no-store",
            body: JSON.stringify({ password: passwordInput.value })
        });
        const result = await response.json();
        if (!response.ok) {
            throw new Error(result.message || `HTTP ${response.status}`);
        }

        passwordDialog.close();
        showStatus("System password set");
    } catch (error) {
        passwordStatus.textContent = error.message || "Unable to set system password.";
        passwordSubmitButton.disabled = false;
    }
});

function updateTelemetry(data) {
    document.getElementById("telemetry-in").textContent =
        data.averagein + " B/s";

    document.getElementById("telemetry-out").textContent =
        data.averageout + " B/s";

    document.getElementById("telemetry-combined").textContent =
        data.averagecombined + " B/s";

    // Bytes accepted by the send engine but not yet transmitted.
    document.getElementById("telemetry-inflight").textContent =
        (data.outboundQueuePeakBytes ?? data.inflight) + " bytes";

    // Damage / loss indicator
    document.getElementById("telemetry-dropped").textContent =
        data.dropped;

    // Internal queue headroom
    document.getElementById("remaining-capacity").textContent =
        data.remainingcapacity + "%";

    // Rehydration pressure (if present)
    const inflightReqEl = document.getElementById("telemetry-inflight-requests");
    if (inflightReqEl && data.inflightTransactions !== undefined) {
        inflightReqEl.textContent = data.inflightTransactions;
    }

    const timeoutReqEl = document.getElementById("telemetry-timeout-requests");
    if (timeoutReqEl && data.timedOutTransactions !== undefined) {
        timeoutReqEl.textContent = data.timedOutTransactions;
    }

    const rttEl = document.getElementById("telemetry-rehydration-rtt");
    if (rttEl && data.rehydrationRttMs !== undefined && data.rehydrationRttMs >= 0) {
        rttEl.textContent = data.rehydrationRttMs + " ms";
    }

    appendTelemetryLog(data);
    renderActiveControls(data.activeControls);
}

function renderActiveControls(activeControls) {
    const tableBody = document.getElementById("mapping-table-body");
    if (!tableBody) return;

    tableBody.replaceChildren();
    if (!Array.isArray(activeControls) || activeControls.length === 0) {
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 3;
        cell.textContent = "No control activity in the latest telemetry window.";
        row.appendChild(cell);
        tableBody.appendChild(row);
        return;
    }

    activeControls.forEach((activity, index) => {
        const row = document.createElement("tr");
        const rank = document.createElement("td");
        rank.textContent = String(index + 1);
        const canonicalId = document.createElement("td");
        canonicalId.textContent = activity.canonicalId;
        const updates = document.createElement("td");
        updates.textContent = String(activity.updates);
        row.append(rank, canonicalId, updates);
        tableBody.appendChild(row);
    });
}

function appendTelemetryLog(data) {
    const log = document.getElementById("telemetry-log");
    const line = document.createElement("div");

    const t = new Date(data.timestamp * 1000).toLocaleTimeString();

    line.textContent =
        `[${t}] ` +
        `In=${data.averagein}B/s ` +
        `Out=${data.averageout}B/s ` +
        `Total=${data.averagecombined}B/s ` +
        `OutQueuePeak=${data.outboundQueuePeakBytes ?? data.inflight}B ` +
        `QueueFree=${data.remainingcapacity}%`;

    if (data.inflightTransactions !== undefined) {
        line.textContent += ` ReqPressure=${data.inflightTransactions}`;
    }

    if (data.timedOutTransactions !== undefined && data.timedOutTransactions > 0) {
        line.textContent += ` Timeouts=${data.timedOutTransactions}`;
    }

    if (data.rehydrationRttMs !== undefined && data.rehydrationRttMs > 0) {
        line.textContent += ` RTT=${data.rehydrationRttMs}ms`;
    }
    else { line.textContent += ` RTT=${data.rehydrationRttMs}ms`; }

    log.appendChild(line);

    while (log.children.length > 20) {
        log.removeChild(log.firstChild);
    }
}

function handleServerEvent(event) {
    const time = new Date(event.timestamp).toLocaleTimeString();
    const line = {
        level: event.level,
        text: `[${time}] [${event.category}] ${event.message}`
    };

    if (event.category === "LIVENESS") {
        deskStatusWidget.update(event);
    }

    serverLogBuffer.push(line);
    if (serverLogBuffer.length > SERVER_LOG_LIMIT) {
        serverLogBuffer.shift(); // Remove the oldest log
    }

    renderServerLog();

    if (event.level === "ERROR") {
        showGlobalAlert(line.text);
    }
}

function restoreDiagnosticsHistory(history) {
    if (Array.isArray(history?.telemetry)) {
        for (const telemetry of history.telemetry) {
            updateTelemetry(telemetry);
        }
    }

    if (Array.isArray(history?.events)) {
        serverLogBuffer = [];
        for (const envelope of history.events) {
            const event = envelope?.payload;
            if (!event) continue;
            const time = new Date(event.timestamp).toLocaleTimeString();
            if (event.category === "LIVENESS") {
                deskStatusWidget.update(event);
            }
            serverLogBuffer.push({
                level: event.level,
                text: `[${time}] [${event.category}] ${event.message}`
            });
        }
        if (serverLogBuffer.length > SERVER_LOG_LIMIT) {
            serverLogBuffer = serverLogBuffer.slice(-SERVER_LOG_LIMIT);
        }
        renderServerLog();
    }
}

function saveLogsToLocalStorage() {
    localStorage.setItem("serverLogs", JSON.stringify(serverLogBuffer));
}

function handleRegistryChanged(payload) {
    console.info("[Settings] Registry changed:", payload);
    accessPolicyLoaded = false;
    configurePatchBanks(currentSettings.consoleType);
    resetTelemetryDisplay();
    pendingMonitorModel = null;
    pendingMonitorBankRequest = null;
    pendingPatchBankRequest = null;
    pendingPatchModels.clear();
    expectedChannels = 0;
    monitorControls.replaceChildren();
    patchMatrix.replaceChildren();
    patchMatrix._hiddenControls = new Map();
    patchMatrix._canvasState = null;
    patchMatrix._canvas = null;
    if (!document.getElementById("tab-monitor").hidden) requestMonitorControls();
    if (ws.authenticated) ws.requestAccessPolicy();
    if (!document.getElementById("tab-patching").hidden && window.currentBankId) {
        pendingPatchBankRequest = ws.requestBank(window.currentBankId);
    }

    const telemetryLog = document.getElementById("telemetry-log");
    if (telemetryLog) telemetryLog.innerHTML = "";

    serverLogBuffer.length = 0;
    renderServerLog();

    const tableBody = document.getElementById("mapping-table-body");
    if (tableBody) tableBody.innerHTML = "";

    showStatus(`Switched to ${payload.profile}`);
}

function resetTelemetryDisplay() {
    const ids = [
        "telemetry-in",
        "telemetry-out",
        "telemetry-combined",
        "telemetry-inflight",
        "telemetry-dropped",
        "remaining-capacity"
    ];

    for (const id of ids) {
        const el = document.getElementById(id);
        if (el) el.textContent = "–";
    }

    const extra = [
        "telemetry-inflight-requests",
        "telemetry-timeout-requests",
        "telemetry-rehydration-rtt"
    ];

    for (const id of extra) {
        const el = document.getElementById(id);
        if (el) el.textContent = "–";
    }
}


function renderServerLog() {
    const log = document.getElementById("server-log");
    log.innerHTML = ""; // Clear the log

    serverLogBuffer.forEach(logEntry => {
        const logLine = document.createElement("div");
        logLine.textContent = logEntry.text;
        log.appendChild(logLine);
    });

    while (log.children.length > SERVER_LOG_LIMIT) {
        log.removeChild(log.children[0]);
    }
}


function showGlobalAlert(message) {
  const el = document.createElement("div");
  el.className = "global-alert";
  el.textContent = message;

  document.body.appendChild(el);

  setTimeout(() => el.remove(), 6000);
}

document.getElementById("debug-resolution")
    ?.addEventListener("change", e => {

        const level = e.target.value;
        ws.setDebugResolution(level);

        const levelNames = {
            error: "Error Only",
            warning: "Warning",
            info: "Info (Normal)",
            debug: "Debug (Detailed)",
            trace: "Trace (Very Detailed)"
        };

        showStatus(
            `Logging level set to ${levelNames[level] || level}`
        );
    });

document.getElementById("show-canonical")
    ?.addEventListener("change", e => {

        ws.setCanonicalEvents(e.target.checked);

        showStatus(
            e.target.checked
                ? "Canonical event logging enabled"
                : "Canonical event logging disabled"
        );
    });

window.addEventListener("load", () => {
    const savedLogs = localStorage.getItem("serverLogs");
    if (savedLogs) {
        try {
            serverLogBuffer = JSON.parse(savedLogs);
            renderServerLog();
        } catch (e) {
            console.warn("Failed to load saved logs:", e);
        }
    }
});
