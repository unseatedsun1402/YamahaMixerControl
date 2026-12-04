function resetControlToDefault(control, getCanonicalId, applyReset) {
    if (control.readOnly) {
        return false;
    }

    const rawValue = control.defaultValue;
    if (!Number.isInteger(rawValue)
        || rawValue < control.min
        || rawValue > control.max) {
        console.error(
            "Cannot reset control with invalid default value:",
            control.canonicalId,
            control.defaultValue
        );
        return false;
    }

    applyReset(rawValue);
    window.wsClient?.sendControlChange(getCanonicalId(), rawValue);
    return true;
}

export function installResetGestures(
    inputEl,
    control,
    getCanonicalId,
    applyReset
) {
    let activeTap = null;
    let lastTap = null;
    let lastTouchReset = null;
    const maxDistance = 25;

    function clearActiveTap() {
        activeTap = null;
        document.removeEventListener("pointermove", onMove);
        document.removeEventListener("pointerup", onUp);
        document.removeEventListener("pointercancel", onCancel);
    }

    inputEl.resetDoubleTap = () => {
        lastTap = null;
        clearActiveTap();
    };

    function onMove(event) {
        if (event.pointerId === activeTap?.id
            && Math.hypot(event.clientX - activeTap.x, event.clientY - activeTap.y) > maxDistance) {
            lastTap = null;
            clearActiveTap();
        }
    }

    function onCancel(event) {
        if (event.pointerId === activeTap?.id) {
            inputEl.resetDoubleTap();
        }
    }

    function onUp(event) {
        if (event.pointerId !== activeTap?.id) {
            return;
        }

        const now = Date.now();
        const tap = activeTap;
        clearActiveTap();
        if (now - tap.time > 300
            || Math.hypot(event.clientX - tap.x, event.clientY - tap.y) > maxDistance) {
            lastTap = null;
            return;
        }

        if (lastTap && now - lastTap.time < 300
            && Math.hypot(tap.x - lastTap.x, tap.y - lastTap.y) <= maxDistance) {
            lastTap = null;
            if (resetControlToDefault(control, getCanonicalId, applyReset)) {
                lastTouchReset = now;
            }
            return;
        }

        lastTap = { x: tap.x, y: tap.y, time: now };
    }

    inputEl.addEventListener("pointerdown", (event) => {
        if (event.pointerType === "mouse") {
            lastTouchReset = null;
            return;
        }
        if (event.pointerType !== "touch" || control.readOnly) return;
        if (activeTap || !event.isPrimary) {
            inputEl.resetDoubleTap();
            return;
        }
        activeTap = { id: event.pointerId, x: event.clientX, y: event.clientY, time: Date.now() };
        document.addEventListener("pointermove", onMove);
        document.addEventListener("pointerup", onUp);
        document.addEventListener("pointercancel", onCancel);
    });

    inputEl.addEventListener("dblclick", (event) => {
        if (event.sourceCapabilities?.firesTouchEvents
            || (lastTouchReset != null && Date.now() - lastTouchReset < 500)) return;
        resetControlToDefault(control, getCanonicalId, applyReset);
    });
}