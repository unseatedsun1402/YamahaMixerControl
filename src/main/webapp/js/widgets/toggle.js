import { canonicalIdFor } from "../utils/canonical.js";

// export function renderToggle(control) {
//     const input = document.createElement("input");
//     input.type = "checkbox";
//     input.checked = control.value > 0;
//     input.disabled = control.readOnly;
//     input.dataset.canonicalId=control.canonicalId

//     input.addEventListener("change", () => {
//         const canonicalId = canonicalIdFor(control);
//         window.wsClient?.sendControlChange(
//             canonicalId,
//             input.checked ? 127 : 0
//         );
//     });

//     return input;
// }

export function renderToggle(control) {

    const button = document.createElement("button");

    button.className = "toggle-button";
    button.textContent = control.controlRole === "INPUT_PHASE" ? "\u03B8" : control.label;
    button.disabled = control.readOnly;

    if (control.value > 0) {
        button.classList.add("active");
    }

    button.addEventListener("click", () => {

        const nextValue =
            button.classList.contains("active")
                ? control.min
                : control.max;

        button.classList.toggle("active");
        control.value = nextValue;
        if (control.controlMeta) {
            control.controlMeta.value = nextValue;
        }
        button.closest(".control")?.dispatchEvent(new CustomEvent("control-update", {
            detail: { value: nextValue, rawValue: nextValue }
        }));

        window.wsClient?.sendControlChange(
            canonicalIdFor(control),
            nextValue
        );
    });

    return button;
}

export function updateToggle(el, value) {

    const button =
        el.querySelector(".toggle-button");

    if (!button) {
        return;
    }

    button.classList.toggle(
        "active",
        value > 0
    );
    if (el.controlMeta) {
        el.controlMeta.value = value;
    }

    el.dispatchEvent(
        new CustomEvent(
            "control-update",
            {
                detail: { value }
            }
        )
    );
}
