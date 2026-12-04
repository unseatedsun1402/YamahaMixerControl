export function getControlValueLabel(control, rawValue) {
    if (!control) return null;

    const raw = Number(rawValue);
    if (Number.isFinite(raw)) {
        const option = (control.options ?? []).find(option => Number(option.source) === raw);
        if (option?.name) return normalizePrmLabel(option.name);
    }

    if (control.unit === "dB"
        && Number.isFinite(control.unitMin)
        && Number.isFinite(control.unitMax)
        && control.unitMax !== control.unitMin
        && Number.isFinite(raw)
        && control.max !== control.min) {
        const normalized = (raw - control.min) / (control.max - control.min);
        const db = control.unitMin + normalized * (control.unitMax - control.unitMin);
        if (control.min === raw && db <= -69.5) return "-Inf dB";
        return `${db > 0 ? "+" : ""}${db.toFixed(2).replace(/\.?0+$/, "")} dB`;
    }

    if (control.unit === "ms" && Number.isFinite(raw)) {
        if (control.unitMin !== undefined && control.unitMax !== undefined
            && control.max !== control.min) {
            const normalized = (raw - control.min) / (control.max - control.min);
            const ms = control.unitMin + normalized * (control.unitMax - control.unitMin);
            if (ms < 1) return `${ms.toFixed(2)} ms`;
            if (ms < 10) return `${ms.toFixed(1)} ms`;
            return `${ms.toFixed(0)} ms`;
        }
        return `${raw} ms`;
    }

    return null;
}

export function normalizePrmLabel(label) {
    if (typeof label !== "string") return label;

    return label
        .replace(/-Inf\s*dB/gi, "-Inf dB")
        .replace(/-InfdB/gi, "-Inf dB")
        .replace(/m\s+s\b/gi, "ms")
        .replace(/(^|[\d)])dB\b/gi, "$1 dB")
        .replace(/\b(\d+(?:\.\d+)?)dB\b/gi, "$1 dB")
        .replace(/\s+dB$/, " dB");
}
