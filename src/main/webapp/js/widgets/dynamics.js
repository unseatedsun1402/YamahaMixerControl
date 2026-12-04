const BASIC_PARAMETERS = ["ON", "THRESHOLD"];
const BASIC_ONLY_PARAMETERS = new Set(["RATIO"]);

export function createDynamicsWidget(section) {
    const blocks = new Set(
        Array.from(section.querySelectorAll('[data-role^="DYNAMICS"]'))
            .map(control => control.dataset.role.match(/^DYNAMICS(\d+)_/)?.[1])
            .filter(Boolean)
    );

    for (const block of blocks) {
        createBlockWidget(section, block);
    }
}

function createBlockWidget(section, block) {
    if (section.querySelector(`.dynamics-widget[data-block="${block}"]`)) {
        return;
    }

    const controls = new Map(
        Array.from(section.querySelectorAll(`[data-role^="DYNAMICS${block}_"]`))
            .map(control => [
                control.dataset.role.replace(`DYNAMICS${block}_`, ""),
                control
            ])
    );
    if (controls.size === 0) return;

    const widget = document.createElement("div");
    widget.className = "dynamics-widget dynamics-block-widget";
    widget.dataset.block = block;

    const header = document.createElement("div");
    header.className = "dynamics-widget-header";

    const title = document.createElement("h4");
    title.className = "dynamics-widget-title";
    header.appendChild(title);

    const blockLabel = document.createElement("span");
    blockLabel.className = "dynamics-block-label";
    blockLabel.textContent = `Dynamics ${block}`;
    header.appendChild(blockLabel);

    const basic = document.createElement("div");
    basic.className = "dynamics-basic-controls";
    for (const parameter of BASIC_PARAMETERS) {
        const control = controls.get(parameter);
        if (control) {
            control.classList.add("dynamics-source-control");
            basic.appendChild(control);
        }
    }

    const ratio = controls.get("RATIO");
    if (ratio) {
        const ratioButton = createRatioShortcut(ratio);
        basic.appendChild(ratioButton);
    }

    const graphSlot = document.createElement("div");
    graphSlot.className = "dynamics-graph-slot";

    const advancedToggle = document.createElement("button");
    advancedToggle.type = "button";
    advancedToggle.className = "dynamics-advanced-toggle";
    advancedToggle.textContent = "Advanced";
    advancedToggle.setAttribute("aria-expanded", "false");

    const advanced = document.createElement("div");
    advanced.className = "dynamics-advanced-controls";
    advanced.hidden = true;

    for (const [parameter, control] of controls) {
        if (BASIC_PARAMETERS.includes(parameter)) continue;
        if (parameter === "RATIO") {
            advanced.appendChild(control);
            control.classList.add("dynamics-source-control");
            continue;
        }
        control.classList.add("dynamics-source-control");
        advanced.appendChild(control);
    }

    advancedToggle.addEventListener("click", () => {
        const expanded = advanced.hidden;
        advanced.hidden = !expanded;
        widget.classList.toggle("dynamics-expanded", expanded);
        advancedToggle.classList.toggle("active", expanded);
        advancedToggle.setAttribute("aria-expanded", String(expanded));
        advancedToggle.textContent = expanded ? "Basic" : "Advanced";
    });

    const updateTitle = () => {
        const type = selectedType(controls.get("TYPE"));
        title.textContent = type
            ? `${type} Dynamics`
            : `Dynamics ${block}`;
        widget.dataset.kind = type?.toLowerCase().replace(/\s+/g, "-") || "";
    };
    controls.get("TYPE")?.addEventListener("control-update", updateTitle);
    controls.get("TYPE")?.querySelector("select")?.addEventListener("change", updateTitle);
    updateTitle();

    widget.append(header, basic, graphSlot, advancedToggle, advanced);
    section.appendChild(widget);
}

function createRatioShortcut(control) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "toggle-button dynamics dynamics-ratio-shortcut";

    const update = () => {
        const value = controlValue(control);
        const hard = value >= 11;
        button.classList.toggle("active", hard);
        button.textContent = hard ? "Hard Ratio" : "Soft Ratio";
    };

    button.addEventListener("click", () => {
        const hard = !button.classList.contains("active");
        setControlValue(control, hard ? 11 : 6);
        update();
    });
    control.addEventListener("control-update", update);
    update();
    return button;
}

function selectedType(control) {
    if (!control) return null;
    const select = control.querySelector("select");
    return select?.selectedOptions[0]?.textContent
        ?? control.controlMeta?.options?.find(
            option => option.source === controlValue(control)
        )?.name
        ?? null;
}

function controlValue(control) {
    const range = control.querySelector('input[type="range"]');
    if (range) return Number(range.value);
    const select = control.querySelector("select");
    if (select) return Number(select.value);
    return Number(control.controlMeta?.value);
}

function setControlValue(control, value) {
    const input = control.querySelector('input[type="range"]');
    if (input) {
        input.value = value;
        input.dispatchEvent(new Event("input", { bubbles: true }));
        return;
    }

    const select = control.querySelector("select");
    if (select) {
        select.value = value;
        select.dispatchEvent(new Event("change", { bubbles: true }));
    }
}
