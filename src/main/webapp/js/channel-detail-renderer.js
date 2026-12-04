// channel-detail-renderer.js
// Renders a single-channel UI model into a console-style detail surface,
// reusing the existing widget factories and composite-widget enhancement.

import { renderControl } from "./control-renderer.js";
import { createLedMeter } from "./widgets/meter.js";
import { createChannelOnWidget } from "./widgets/channel-on.js";
import { createDynamicsWidget } from "./widgets/dynamics.js";
import { createEQWidget } from "./widgets/eq.js";
import { attachChannelDetailVisualizations } from "./widgets/channel-detail-visualizations.js";

/**
 * Maps internal uiGroup names to human-readable section titles.
 */
const SECTION_TITLES = {
    "input.control":        "Channel",
    "input.pan":            "Pan",
    "input.eq":             "EQ",
    "input.dynamics":       "Dynamics",
    "input.dynamics1":      "Dynamics 1",
    "input.dynamics2":      "Dynamics 2",
    "input.send":           "Sends",
    "input.fader":          "Fader",
    "bus.fader":            "Fader",
    "bus.pan":              "Pan",
    "channel.mute":         "Mute",
    "channel.solo":         "Solo / Cue",
    "channel.mute-groups":  "Mute Groups",
    "channel.pair":         "Pair",
    "channel.attenuation":  "Attenuation",
    "input.patch":          "Input Patch",
    "input.bus-routing":    "Bus Assignments",
    "input.direct-out":     "Direct Out",
    "output.direct-out":    "Direct Out"
};

/**
 * Desired display order for sections (first = top of the page).
 * Groups not listed here are appended at the end in insertion order.
 */
const SECTION_ORDER = [
    "input.control",
    "channel.solo",
    "channel.mute",
    "channel.pair",
    "input.pan",
    "bus.pan",
    "channel.mute-groups",
    "channel.attenuation",
    "input.patch",
    "input.direct-out",
    "output.direct-out",
    "input.eq",
    "input.dynamics",
    "input.dynamics1",
    "input.dynamics2",
    "input.send",
    "input.bus-routing",
    "input.fader",
    "bus.fader"
];

const COLUMN_GROUPS = {
    left: new Set([
        "input.control",
        "channel.mute",
        "channel.solo",
        "channel.mute-groups",
        "channel.pair",
        "input.pan",
        "bus.pan",
        "channel.attenuation",
        "input.patch",
        "input.direct-out",
        "output.direct-out"
    ]),
    center: new Set([
        "input.eq",
        "input.dynamics",
        "input.dynamics1",
        "input.dynamics2"
    ]),
    right: new Set([
        "input.send",
        "input.fader",
        "bus.fader"
    ])
};

let currentPanel = null;

/**
 * Renders a ui-model into #detail-panel as a multi-column detail view.
 *
 * @param {Object} model  The ui-model payload from the WebSocket.
 */
export function renderChannelDetail(model) {
    const container = document.getElementById("detail-panel");
    if (!container) return;

    container.innerHTML = "";

    const panel = document.createElement("div");
    panel.className = "channel-detail";
    panel.dataset.contextId = model.contextId;

    // --- Header: channel name + meter ---

    const header = document.createElement("div");
    header.className = "detail-header";

    const titleArea = document.createElement("div");
    titleArea.className = "detail-title-area";

    const title = document.createElement("span");
    title.className = "detail-title";
    const label = model.metadata?.label || model.contextId;
    title.textContent = label;

    titleArea.appendChild(title);

    const meter = createLedMeter();
    meter.classList.add("detail-meter");
    titleArea.appendChild(meter);

    header.appendChild(titleArea);
    panel.appendChild(header);

    // Register meter so meter-update can find it
    window.channelMeters ??= new Map();
    window.channelMeters.set(model.contextId, meter);

    // --- Controls: group by uiGroup, sort, build sections ---

    const controlsArea = document.createElement("div");
    controlsArea.className = "detail-columns";

    const columns = {};
    for (const columnName of ["left", "center", "right"]) {
        const column = document.createElement("div");
        column.className = `detail-column detail-column-${columnName}`;
        columns[columnName] = column;
        controlsArea.appendChild(column);
    }

    const grouped = {};
    for (const c of model.controls) {
        if (!grouped[c.uiGroup]) grouped[c.uiGroup] = [];
        grouped[c.uiGroup].push(c);
    }

    if (grouped["channel.attenuation"]) {
        if (!grouped["input.patch"]) grouped["input.patch"] = [];
        grouped["input.patch"].push(...grouped["channel.attenuation"]);
        delete grouped["channel.attenuation"];
    }

    if (grouped["input.eq"]) {
        if (grouped["input.hpf"]) {
            grouped["input.eq"].push(...grouped["input.hpf"]);
            delete grouped["input.hpf"];
        }
        if (grouped["input.hpfreq"]) {
            grouped["input.eq"].push(...grouped["input.hpfreq"]);
            delete grouped["input.hpfreq"];
        }
        if (grouped["input.lpf"]) {
            grouped["input.eq"].push(...grouped["input.lpf"]);
            delete grouped["input.lpf"];
        }
    }

    const groupNames = Object.keys(grouped).sort((a, b) => {
        const ai = SECTION_ORDER.indexOf(a);
        const bi = SECTION_ORDER.indexOf(b);
        return (ai === -1 ? 999 : ai) - (bi === -1 ? 999 : bi);
    });

    for (const groupName of groupNames) {
        const controls = grouped[groupName];
        const columnName = Object.entries(COLUMN_GROUPS)
            .find(([, groups]) => groups.has(groupName))?.[0] ?? "right";

        const section = document.createElement("div");
        section.className = "section detail-section";
        section.dataset.group = groupName;
        if (controls.some(c => c.type === "KNOB") && groupName !== "input.patch") {
            section.classList.add("section-knob-grid");
        }

        const sectionTitle = document.createElement("div");
        sectionTitle.className = "section-title";
        sectionTitle.textContent = SECTION_TITLES[groupName] || groupName;
        section.appendChild(sectionTitle);

        if (groupName === "input.send") {
            renderSends(section, controls);
        } else {
            for (const control of controls) {
                section.appendChild(renderControl(control));
            }
        }

        if (controls.length === 1) {
            section.classList.add("detail-section-single-control");
        }

        columns[columnName].appendChild(section);
    }

    panel.appendChild(controlsArea);
    container.appendChild(panel);

    // Enhance composite widgets (channel-on, dynamics, EQ)
    enhanceCompositeWidgets(panel);
    attachChannelDetailVisualizations(panel);

    currentPanel = panel;
}

function renderSends(section, controls) {
    const sends = new Map();
    for (const control of controls) {
        if (!sends.has(control.sendIndex)) {
            const send = document.createElement("div");
            send.className = "detail-send";
            sends.set(control.sendIndex, send);
            section.appendChild(send);
        }
        sends.get(control.sendIndex).appendChild(renderControl(control));
    }

    for (const send of sends.values()) {
        const pre = send.querySelector('[data-role="INPUT_SEND_PRE"]');
        if (pre) {
            const button = pre.querySelector("button");
            const updateLabel = () => {
                button.textContent = button.classList.contains("active") ? "Pre" : "Post";
            };
            button.addEventListener("click", updateLabel);
            pre.addEventListener("control-update", updateLabel);
            updateLabel();
        }

        const type = send.querySelector('[data-role="INPUT_SEND_TYPE"]');
        if (type) {
            const updateType = () => {
                const fixed = Number(type.dataset.value) === 2;
                send.classList.toggle("detail-send-fixed", fixed);
                const preButton = pre?.querySelector("button");
                if (preButton) preButton.disabled = fixed || pre.controlMeta.readOnly;
            };
            type.addEventListener("control-update", updateType);
            updateType();
        }
    }
}

export function getDetailPanel() {
    return currentPanel;
}

/**
 * Scans each .detail-section for role markers and upgrades primitives
 * into composite widgets, mirroring the logic in new-ui-renderer.js.
 */
function enhanceCompositeWidgets(panel) {
    panel.querySelectorAll(".section").forEach(section => {
        const preampControls = section.querySelectorAll(
            '[data-role="INPUT_PATCH"], [data-role="INPUT_ATTENUATION"], ' +
            '[data-role="INPUT_HA_GAIN"], [data-role="INPUT_HA_PHANTOM"], ' +
            '[data-role="INPUT_PHASE"]'
        );
        if (section.dataset.group === "input.patch" || preampControls.length > 1) {
            const grid = document.createElement("div");
            grid.className = "preamp-grid";
            const roleOrder = [
                "INPUT_PATCH",
                "INPUT_HA_GAIN",
                "INPUT_HA_PHANTOM",
                "INPUT_PHASE",
                "INPUT_ATTENUATION"
            ];
            for (const role of roleOrder) {
                const control = Array.from(preampControls)
                    .find(candidate => candidate.dataset.role === role);
                if (control) grid.appendChild(control);
            }
            section.appendChild(grid);
        }

        const hasChannelOn =
            section.querySelector('[data-role="INPUT_CHANNEL_ON"]');
        const hasDynamics =
            section.querySelector('[data-role^="DYNAMICS"]');
        const hasEQ =
            section.querySelector('[data-role^="INPUT_EQ"][data-role$="_GAIN"]');

        if (hasChannelOn) createChannelOnWidget(section);
        if (hasDynamics)  createDynamicsWidget(section);
        if (hasEQ) {
            createEQWidget(section, "detailed");
        }
    });
}
