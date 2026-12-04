import { canonicalIdFor } from "../utils/canonical.js";

export function renderSelect(control) {
    const wrapper = document.createElement("div");
    wrapper.dataset.canonicalId = control.canonicalId;
    wrapper.dataset.type = "SELECT";
    wrapper.dataset.default = control.defaultValue;

    const select = document.createElement("select");
    select.disabled = control.readOnly;

    const options = (control.options ?? [])
        .filter(option => option.name?.toUpperCase() !== "NA");
    const values = options.length || control.parameterTable
        ? options
        : Array.from(
            { length: control.max - control.min + 1 },
            (_, index) => ({ source: control.min + index, name: `Value ${control.min + index}` })
        );
    for (const option of values) {
        const o = document.createElement("option");
        o.value = option.source;
        o.textContent = option.name;
        select.appendChild(o);
    }

    select.value = values.some(option => option.source === control.value)
        ? String(control.value)
        : String(values[0]?.source ?? control.value);

    select.addEventListener("change", () => {
        control.value = Number(select.value);
        if (control.controlMeta) {
            control.controlMeta.value = control.value;
        }
        wrapper.dispatchEvent(new CustomEvent("control-update", {
            detail: { value: control.value }
        }));
        const canonicalId = canonicalIdFor(control);
        window.wsClient?.sendControlChange(canonicalId, Number(select.value));
    });

    wrapper.appendChild(select);
    return wrapper;
}

export function updateSelect(el, value) {
    const select = el.querySelector("select");
    if (!select) return;
    select.value = value;
    if (el.controlMeta) {
        el.controlMeta.value = value;
    }

    el.dispatchEvent(
        new CustomEvent("control-update", {
            detail: { value }
        })
    );

}
