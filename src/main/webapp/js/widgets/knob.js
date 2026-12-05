import { canonicalIdFor } from "../utils/canonical.js";
import { clamp } from "../utils/math.js";
import { valueToAngle } from "../utils/math.js";
import { classifyControl } from "../utils/classify.js";
import { getControlValueLabel } from "../utils/value-label.js";
import { installResetGestures } from "../utils/controls-behaviours.js";

export function renderKnob(control) {
    const wrapper = document.createElement("div");
    
    const roleClass = classifyControl(control);
    wrapper.classList.add("rotary-knob");
    if (roleClass) wrapper.classList.add(roleClass);
    if (roleClass === "knob-role-send") {
        const sendMatch = control.canonicalId?.match(/k(?:AUX|Mix)(\d+)Level/i);
        const sendNumber = Number(sendMatch?.[1]);
        if (Number.isInteger(sendNumber) && sendNumber > 0) {
            const sendBank = Math.floor(((sendNumber - 1) % 16) / 4) + 1;
            wrapper.classList.add(`knob-send-bank-${sendBank}`);
        }
    }

    const knob = document.createElement("div");
    knob.className = "knob-dial";

    const valueArc = document.createElement("div");
    valueArc.className = "knob-value";
    knob.appendChild(valueArc);

    wrapper.appendChild(knob);

    let result = wrapper;
    let readout = null;
    if (control.controlRole === "INPUT_ATTENUATION"
        || control.controlRole === "INPUT_HA_GAIN"
        || control.options?.length
        || control.unit) {
        result = document.createElement("div");
        result.className = "knob-with-readout";
        readout = document.createElement("output");
        readout.className = "knob-readout";
        readout.setAttribute("aria-label", control.label || "Control value");
        result.append(wrapper, readout);
    }

    function clampRaw(raw) {
        return clamp(Math.round(raw), control.min, control.max);
    }

    function updateReadout(raw) {
        if (!readout) return;
        const labeledValue = getControlValueLabel(control, raw);
        if (labeledValue) {
            readout.textContent = labeledValue;
            window.MixerThemes?.classifyReadout(readout);
            return;
        }
        if (control.unit === "dB"
            && Number.isFinite(control.unitMin)
            && Number.isFinite(control.unitMax)
            && control.unitMax !== control.unitMin) {
            const normalized = control.max === control.min
                ? 0
                : (raw - control.min) / (control.max - control.min);
            const db = control.unitMin + normalized * (control.unitMax - control.unitMin);
            readout.textContent = `${db > 0 ? "+" : ""}${db.toFixed(1)} dB`;
            window.MixerThemes?.classifyReadout(readout);
            return;
        }
        readout.textContent = String(raw);
        window.MixerThemes?.classifyReadout(readout);
    }

    let uiValue = clampRaw(control.value);

    updateKnobVisual(uiValue);
    wrapper.setRawValue = rawValue => {
        control.value = clampRaw(rawValue);
        uiValue = control.value;
        updateKnobVisual(uiValue);
        updateReadout(control.value);
    };

    function updateKnobVisual(val) {
        const angle = control.max === control.min
            ? -135
            : valueToAngle(val, control.min, control.max);
        valueArc.style.transform = `rotate(${angle}deg)`;
        valueArc.classList.add("updated");
        setTimeout(() => valueArc.classList.remove("updated"), 80);
    }

    function updateValue(raw) {
        control.value = clampRaw(raw);
        uiValue = control.value;
        wrapper.dataset.rawValue = String(control.value);
        updateKnobVisual(uiValue);
        updateReadout(control.value);
    }

    wrapper.updateValue = updateValue;
    updateValue(control.value);

    knob.addEventListener("wheel", (e) => {
        if (control.readOnly) {
            return;
        }
        e.preventDefault();
        const delta = e.deltaY < 0 ? 1 : -1;
        uiValue = clampRaw(uiValue + delta);
        const rawValue = uiValue;
        updateValue(rawValue);
        const canonicalId = canonicalIdFor(control);
        window.wsClient?.sendControlChange(canonicalId, rawValue);
    });

    let startY = null;
    let startUiValue = null;

    knob.addEventListener("pointerdown", (e) => {
        if (control.readOnly) return;
        if (e.pointerType !== "mouse") e.preventDefault();
        startY = e.clientY;
        startUiValue = uiValue;

        document.addEventListener("pointermove", onDrag);
        document.addEventListener("pointerup", endDrag);
        document.addEventListener("pointercancel", endDrag);
    });

    function onDrag(e) {
        const deltaY = startY - e.clientY;
        const rawPerPixel = (control.max - control.min) / 270;
        uiValue = clampRaw(startUiValue + deltaY * rawPerPixel);
        const rawValue = uiValue;
        updateValue(rawValue);
        const canonicalId = canonicalIdFor(control);
        window.wsClient?.sendControlChange(canonicalId, rawValue);
    }

    function endDrag() {
        startY = null;
        startUiValue = null;
        document.removeEventListener("pointermove", onDrag);
        document.removeEventListener("pointerup", endDrag);
        document.removeEventListener("pointercancel", endDrag);
    }

    const applyReset = rawValue => {
        updateValue(rawValue);
        wrapper.dispatchEvent(new CustomEvent("control-update", {
            bubbles: true,
            detail: { value: rawValue, rawValue }
        }));
    };

    installResetGestures(
        knob,
        control,
        () => canonicalIdFor(control),
        applyReset
    );
    wrapper.resetDoubleTap = knob.resetDoubleTap;

    wrapper.cancelInteraction = () => {
        endDrag();
        wrapper.resetDoubleTap?.();
    };

    return result;
}

export function updateKnob(el, rawValue) {
    const knob = el.querySelector(".rotary-knob");
    if (!knob) return;

    const valueArc = knob.querySelector(".knob-value");
    if (!valueArc) return;

    const min = Number(el.dataset.min);
    const max = Number(el.dataset.max);
    const angle = max === min
        ? -135
        : valueToAngle(rawValue, min, max);
    valueArc.style.transform = `rotate(${angle}deg)`;
    knob.setRawValue?.(rawValue);
    
    el.dispatchEvent(
        new CustomEvent("control-update", {
            detail: { value: rawValue, rawValue }
        })
    );
}
