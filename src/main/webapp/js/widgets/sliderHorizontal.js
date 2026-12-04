import { canonicalIdFor } from "../utils/canonical.js";
import { installResetGestures } from "../utils/controls-behaviours.js";
import { getControlValueLabel } from "../utils/value-label.js";

export function renderHorizontalSlider(control) {

    const slider = document.createElement("div");
    slider.className = "slider-container";
    let result = slider;
    let readout = null;
    if (control.options?.length || control.unit) {
        result = document.createElement("div");
        result.className = "slider-with-readout";
        readout = document.createElement("output");
        readout.className = "knob-readout slider-readout";
        readout.setAttribute("aria-label", control.label || "Control value");
    }
    const wrapper = slider;

    const track = document.createElement("div");
    track.className = "slider-track";

    const fill = document.createElement("div");
    fill.className = "slider-fill";

    const thumb = document.createElement("div");
    thumb.className = "slider-thumb";

    const input = document.createElement("input");
    input.type = "range";
    input.min = control.min;
    input.max = control.max;
    input.value = control.value;
    input.disabled = control.readOnly;
    input.className = "slider-horizontal real-input";

    track.appendChild(fill);

    function updateSlider() {

        const min = Number(input.min);
        const max = Number(input.max);
        const val = Number(input.value);

        const pct =
            ((val - min) / (max - min));

        thumb.style.left = `${pct * 100}%`;
        fill.style.width = `${pct * 100}%`;
        if (readout) {
            readout.textContent = getControlValueLabel(control, val)
                ?? String(val);
            window.MixerThemes?.classifyReadout(readout);
        }
    }

    function setValueFromPointer(clientX) {

        const rect = track.getBoundingClientRect();

        let pct =
            (clientX - rect.left) / rect.width;

        pct = Math.max(0, Math.min(1, pct));

        const min = Number(input.min);
        const max = Number(input.max);

        const value =
            min + (pct * (max - min));

        const rounded = Math.round(value);

        if (rounded === Number(input.value)) {
            return;
        }

        input.value = rounded;
        updateSlider();


        const canonicalId =
            control.canonicalId ??
            canonicalIdFor(control);

        window.wsClient?.sendControlChange(
            canonicalId,
            rounded
        );
    }

    updateSlider();

    let dragging = false;
    wrapper.cancelInteraction = () => {
        dragging = false;
        wrapper.resetDoubleTap?.();
    };

    wrapper.addEventListener("pointerdown", (e) => {

        if (control.readOnly) {
            return;
        }

        dragging = true;

        wrapper.setPointerCapture(e.pointerId);

        setValueFromPointer(e.clientX);

        if (e.pointerType !== "mouse") e.preventDefault();
    });

    wrapper.addEventListener("pointermove", (e) => {

        if (!dragging) {
            return;
        }

        setValueFromPointer(e.clientX);

        if (e.pointerType !== "mouse") e.preventDefault();
    });

    wrapper.addEventListener("pointerup", (e) => {

        dragging = false;

        try {
            wrapper.releasePointerCapture(e.pointerId);
        } catch (_) {}

        if (e.pointerType !== "mouse") e.preventDefault();
    });

    wrapper.addEventListener("pointercancel", () => {
        dragging = false;
    });

    const applyReset = rawValue => {
        control.value = rawValue;
        input.value = rawValue;
        updateSlider();
        wrapper.dispatchEvent(new CustomEvent("control-update", {
            bubbles: true,
            detail: { value: rawValue, rawValue }
        }));
    };
    const getCanonicalId = () => control.canonicalId ?? canonicalIdFor(control);

    installResetGestures(
        wrapper,
        control,
        getCanonicalId,
        applyReset
    );

    wrapper.appendChild(track);
    wrapper.appendChild(thumb);
    wrapper.appendChild(input);
    if (readout) result.append(wrapper, readout);
    else result = wrapper;

    return result;
}

export function updateHorizontalSlider(el, value) {

    const input =
        el.querySelector("input[type=range]");

    if (!input) {
        return;
    }

    const min = Number(input.min);
    const max = Number(input.max);

    input.value = value;

    const pct =
        ((value - min) / (max - min));

    const thumb =
        el.querySelector(".slider-thumb");

    const fill =
        el.querySelector(".slider-fill");

    if (thumb) {
        thumb.style.left = `${pct * 100}%`;
    }

    if (fill) {
        fill.style.width = `${pct * 100}%`;
    }

    const readout = el.querySelector(".slider-readout");
    if (readout) {
        readout.textContent = el.controlMeta
            ? getControlValueLabel(el.controlMeta, value) ?? String(value)
            : String(value);
        window.MixerThemes?.classifyReadout(readout);
    }

    el.dispatchEvent(
        new CustomEvent("control-update", {
            detail: { value }
        })
    );
}