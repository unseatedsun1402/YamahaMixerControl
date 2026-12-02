import { canonicalIdFor } from "../utils/canonical.js";

export function renderSelect(control) {
    const wrapper = document.createElement("div");
    wrapper.dataset.canonicalId = control.canonicalId;
    wrapper.dataset.type = "SELECT";
    wrapper.dataset.default = control.defaultValue;

    const select = document.createElement("select");
    select.disabled = control.readOnly;

    const names = new Map((control.options ?? []).map(option => [option.source, option.name]));
    for (let i = control.min; i <= control.max; i++) {
        const o = document.createElement("option");
        o.value = i;
        o.textContent = names.get(i) ?? `Source ${i}`;
        select.appendChild(o);
    }

    select.value = control.value;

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
