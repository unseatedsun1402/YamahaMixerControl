import { buildBearerToken, hashPassword } from "./authToken.js";

const PASSWORD_HASH_KEY = "MidiControl.passwordHash";
const ACCESS_SESSION_KEY = "MidiControl.accessRole";

function createElement(tag, text) {
  const element = document.createElement(tag);
  if (text) element.textContent = text;
  return element;
}

function readStorage(storage, key) {
  try {
    return storage?.getItem(key) || null;
  } catch (error) {
    console.warn("[Authentication] Browser storage unavailable:", error);
    return null;
  }
}

export function installAuthentication(ws) {
  const dialog = createElement("dialog");
  dialog.className = "authentication-dialog";

  const form = createElement("form");
  form.method = "dialog";
  const heading = createElement("h2", "Choose access");
  const instructions = createElement(
    "p",
    "Select the mix you are adjusting or continue as a power user."
  );
  const roleList = createElement("div");
  roleList.className = "authentication-role-list";
  const credentialSection = createElement("div");
  credentialSection.className = "authentication-credential";
  credentialSection.hidden = true;

  const credentialLabel = createElement("label");
  credentialLabel.className = "authentication-credential-label";
  const credentialInput = createElement("input");
  credentialInput.type = "password";
  credentialInput.autocomplete = "current-password";
  credentialInput.maxLength = 1024;
  credentialLabel.append(document.createTextNode(""), credentialInput);

  const rememberLabel = createElement("label");
  const rememberInput = createElement("input");
  rememberInput.type = "checkbox";
  rememberInput.checked = true;
  rememberLabel.append(rememberInput, document.createTextNode(" Remember on this browser"));
  credentialSection.append(credentialLabel, rememberLabel);

  const status = createElement("p");
  status.setAttribute("role", "status");
  status.setAttribute("aria-live", "polite");
  const actions = createElement("div");
  actions.className = "authentication-actions";
  const backButton = createElement("button", "Choose another role");
  backButton.type = "button";
  backButton.hidden = true;
  const cancelButton = createElement("button", "Cancel");
  cancelButton.type = "button";
  const submitButton = createElement("button", "Connect");
  submitButton.type = "submit";
  submitButton.hidden = true;
  actions.append(backButton, cancelButton, submitButton);

  form.append(
    heading,
    instructions,
    roleList,
    credentialSection,
    status,
    actions
  );
  dialog.append(form);
  document.body.append(dialog);

<<<<<<< HEAD
  const switchButton = createElement("button");
=======
  const switchButton = createElement("button", "Change access role");
>>>>>>> ff40bd6 (Lockout mix controls for none power users)
  switchButton.type = "button";
  switchButton.className = "authentication-role-switch";
  switchButton.hidden = true;
  switchButton.setAttribute("aria-label", "Choose a different access role");
<<<<<<< HEAD
  const fullRoleLabel = createElement("span", "Change access role");
  fullRoleLabel.className = "authentication-role-label-full";
  const shortRoleLabel = createElement("span", "Role");
  shortRoleLabel.className = "authentication-role-label-short";
  switchButton.append(fullRoleLabel, shortRoleLabel);
=======
>>>>>>> ff40bd6 (Lockout mix controls for none power users)

  function navigationHost() {
    return document.querySelector(
      "#view-ribbon, .settings-tabs, .meter-page-navigation, .page-header nav"
    );
  }

  function placeSwitchButton() {
    const host = navigationHost();
    if (host) {
      host.append(switchButton);
      switchButton.classList.add("authentication-role-switch-inline");
      if (host.id === "view-ribbon") {
        switchButton.classList.add("sof-btn", "soft-key");
      }
    } else {
      const toolbar = document.createElement("nav");
      toolbar.className = "authentication-role-toolbar";
      toolbar.setAttribute("aria-label", "Access controls");
      toolbar.append(switchButton);
      document.body.prepend(toolbar);
    }
  }

  placeSwitchButton();

  let challenge = null;
  let selectedRole = null;
  let pendingPasswordHash = null;
  let pendingAccessPin = null;
  let attemptedSavedAccess = false;
  let roleChangeRequested = false;
  let availableRoles = [];

  function clearSavedAccess() {
    try {
      sessionStorage.removeItem(ACCESS_SESSION_KEY);
    } catch (error) {
      console.warn("[Authentication] Could not clear saved access role:", error);
    }
  }

  function saveAccess(role, pin) {
    try {
      sessionStorage.setItem(ACCESS_SESSION_KEY, JSON.stringify({ role, pin: pin || null }));
    } catch (error) {
      console.warn("[Authentication] Access role could not be remembered for this tab:", error);
    }
  }

  function showDialog(message = "") {
    status.textContent = message;
    if (!dialog.open) dialog.showModal();
  }

  function showRoleChooser() {
    roleChangeRequested = true;
    renderRoles(availableRoles);
    resetRoleChooser();
    showDialog("Choose the access role to use for this page.");
  }

  function ensureSwitchButtonPlacement() {
    const host = navigationHost();
    if (host && switchButton.parentElement !== host) {
      host.append(switchButton);
      switchButton.classList.add("authentication-role-switch-inline");
      if (host.id === "view-ribbon") {
        switchButton.classList.add("sof-btn", "soft-key");
      } else {
        switchButton.classList.remove("sof-btn", "soft-key");
      }
      document.querySelector(".authentication-role-toolbar")?.remove();
    }
  }

  function resetRoleChooser() {
    selectedRole = null;
    credentialSection.hidden = true;
    submitButton.hidden = true;
    backButton.hidden = true;
    roleList.hidden = false;
    credentialInput.value = "";
  }

  function selectRole(role) {
    selectedRole = role;
    pendingAccessPin = null;
    roleList.hidden = true;
    backButton.hidden = false;
    status.textContent = "";

    if (role.id === "power") {
      credentialLabel.firstChild.textContent = "System password";
      credentialInput.autocomplete = "current-password";
      rememberLabel.hidden = false;
      credentialSection.hidden = false;
      submitButton.hidden = false;
      credentialInput.focus();
      return;
    }

    if (!role.pinRequired) {
      ws.sendAccessAuthentication(role.id);
      status.textContent = `Opening ${role.label}…`;
      return;
    }

    credentialLabel.firstChild.textContent = `${role.label} PIN`;
    credentialInput.autocomplete = "off";
    rememberLabel.hidden = true;
    credentialSection.hidden = false;
    submitButton.hidden = false;
    credentialInput.focus();
  }

  function renderRoles(roles) {
    roleList.replaceChildren();
    const options = [
      ...(Array.isArray(roles)
        ? roles.filter(role => role?.id && role?.label).map(role => ({
            ...role,
            pinRequired: Boolean(role.pinRequired)
          }))
        : []),
      { id: "power", label: "Power user", pinRequired: true }
    ];

    for (const role of options) {
      const button = createElement("button", role.label);
      button.type = "button";
      button.className = "authentication-role-button";
      if (role.id === "power") button.classList.add("power-user-role");
      button.addEventListener("click", () => selectRole(role));
      roleList.append(button);
    }
  }

  function sendSelectedCredentials(credential) {
    if (selectedRole.id === "power") {
      pendingPasswordHash = hashPassword(credential);
      ws.sendAccessAuthentication("power", {
        token: buildBearerToken(
          pendingPasswordHash,
          challenge.salt,
          challenge.sessionId
        )
      });
    } else {
      pendingAccessPin = credential;
      ws.sendAccessAuthentication(selectedRole.id, { pin: credential });
    }
  }

  function trySavedAccess() {
    const serialized = readStorage(globalThis.sessionStorage, ACCESS_SESSION_KEY);
    if (!serialized) return false;

    try {
      const saved = JSON.parse(serialized);
      const roles = Array.isArray(challenge.roles) ? challenge.roles : [];
      if (saved.role === "power") {
        const savedHash = readStorage(globalThis.localStorage, PASSWORD_HASH_KEY);
        if (!savedHash || !/^[0-9a-f]{64}$/.test(savedHash)) return false;
        selectedRole = { id: "power", label: "Power user", pinRequired: true };
        attemptedSavedAccess = true;
        ws.sendAccessAuthentication("power", {
          token: buildBearerToken(savedHash, challenge.salt, challenge.sessionId)
        });
        return true;
      }
      const role = roles.find(item => item.id === saved.role);
      if (!role) return false;
      selectedRole = { ...role };
      attemptedSavedAccess = true;
      pendingAccessPin = role.pinRequired ? saved.pin || "" : null;
      ws.sendAccessAuthentication(role.id, role.pinRequired ? { pin: saved.pin || "" } : {});
      return true;
    } catch (error) {
      clearSavedAccess();
      return false;
    }
  }

  ws.on("auth-challenge", payload => {
    if (typeof payload.salt !== "string" || typeof payload.sessionId !== "string") {
      showDialog("The server sent an invalid authentication challenge.");
      return;
    }
    challenge = payload;
    availableRoles = Array.isArray(payload.roles) ? payload.roles : [];
    pendingPasswordHash = null;
    pendingAccessPin = null;
    attemptedSavedAccess = false;
    submitButton.disabled = false;
    renderRoles(availableRoles);
    resetRoleChooser();
    if (trySavedAccess()) return;
    showDialog();
  });

  ws.on("auth-result", payload => {
    if (payload.authenticated) {
      if (selectedRole?.id === "power" && pendingPasswordHash && rememberInput.checked) {
        try {
          localStorage.setItem(PASSWORD_HASH_KEY, pendingPasswordHash);
        } catch (error) {
          console.warn("[Authentication] Browser could not remember the password hash:", error);
        }
      }
      saveAccess(
        selectedRole?.id || payload.role || "power",
        selectedRole?.id === "power" ? null : pendingAccessPin
      );
      pendingPasswordHash = null;
      pendingAccessPin = null;
      credentialInput.value = "";
      if (dialog.open) dialog.close();
      switchButton.hidden = !challenge;
      ensureSwitchButtonPlacement();
      if (roleChangeRequested) {
        roleChangeRequested = false;
        window.location.reload();
      }
      return;
    }

    if (payload.rejected) {
      status.textContent =
        `Authentication rejected after ${payload.maximumAttempts || 5} failed attempts.`;
      submitButton.disabled = true;
      showDialog(status.textContent);
      return;
    }

    if (!challenge && payload.message) {
      submitButton.disabled = true;
      showDialog(payload.message);
      return;
    }

    if (attemptedSavedAccess) {
      clearSavedAccess();
      attemptedSavedAccess = false;
      status.textContent = "The saved access credential was rejected. Choose access again.";
      resetRoleChooser();
    } else {
      status.textContent = "The access credential was not accepted. Try again.";
      if (typeof payload.attemptsRemaining === "number") {
        status.textContent += ` ${payload.attemptsRemaining} attempt(s) remaining.`;
      }
    }
    pendingPasswordHash = null;
    pendingAccessPin = null;
    submitButton.disabled = false;
    showDialog(status.textContent);
  });

  ws.on("auth-status", payload => {
    if (payload.message) {
      console.warn("[Authentication] " + payload.message);
      status.textContent = payload.message;
      showDialog(status.textContent);
    } else if (payload.authenticated) {
      switchButton.hidden = true;
    }
  });

  ws.on("disconnected", () => {
    challenge = null;
    pendingPasswordHash = null;
    pendingAccessPin = null;
    attemptedSavedAccess = false;
  });

  form.addEventListener("submit", event => {
    event.preventDefault();
    if (!challenge || !selectedRole || !credentialInput.value) return;
    try {
      sendSelectedCredentials(credentialInput.value);
      status.textContent = "Checking access…";
      submitButton.disabled = true;
    } catch (error) {
      status.textContent = error.message || "Unable to authenticate.";
    }
  });

  backButton.addEventListener("click", resetRoleChooser);
  cancelButton.addEventListener("click", () => {
    credentialInput.value = "";
    dialog.close();
  });
  dialog.addEventListener("close", () => {
    credentialInput.value = "";
    submitButton.disabled = false;
  });
  switchButton.addEventListener("click", showRoleChooser);
  const navigationObserver = new MutationObserver(ensureSwitchButtonPlacement);
  navigationObserver.observe(document.body, { childList: true, subtree: true });
}
