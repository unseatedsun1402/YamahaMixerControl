import {
    RESPONSE_GRAPH_SIZE,
    createResponseGraph,
    prepareResponsePlot,
    path
} from "./response-graph.js";

const EQ_BAND_COUNT = 4;
const EQ_BAND_LABELS = ["LOW", "LMID", "HMID", "HIGH"];
const EQ_MIN_FREQUENCY = 20;
const EQ_MAX_FREQUENCY = 20000;

export function attachEqResponseGraph(section) {
    const widget = section.querySelector(".eq-widget");
    if (!widget) return;

    const graph = createResponseGraph({
        className: "eq-response-graph",
        label: "EQ frequency response"
    });
    graph.setAttribute("preserveAspectRatio", "none");
    const anchor =
        widget.querySelector(".eq-detailed-filters")
        || widget.querySelector(".eq-detailed-bands")
        || widget.querySelector(".eq-preset-label");
    if (anchor) {
        widget.insertBefore(graph, anchor);
    } else {
        widget.appendChild(graph);
    }

    const update = () => {
        const bands = Array.from({ length: EQ_BAND_COUNT }, (_, index) => {
            const band = index + 1;
            const gain = findControl(section, `INPUT_EQ${band}_GAIN`);
            const frequency = findControl(section, `INPUT_EQ${band}_FREQUENCY`);
            const q = findControl(section, `INPUT_EQ${band}_Q`);
            if (!gain || !frequency || !q) return null;
            const gainRow = Array.from(widget.querySelectorAll(".eq-row"))
                .find(row => row.querySelector("label")?.textContent === EQ_BAND_LABELS[index]);
            const visibleGain = Number(
                gainRow?.querySelector('.slider-container input[type="range"]')?.value
            );
            const shape = findControl(
                section,
                band === 1 ? "INPUT_EQ1_TYPE" : band === 4 ? "INPUT_EQ4_TYPE" : ""
            );
            const shapeEnable = findControl(
                section,
                band === 1 ? "INPUT_EQ1_HPF_ON" : band === 4 ? "INPUT_EQ4_LPF_ON" : ""
            );
            const shapeEnabled = shapeEnable
                ? Number(shapeEnable.controlMeta?.value ?? shapeEnable.dataset.value ?? 0) > 0
                : false;
            const shapeType = shape
                ? Number(shape.controlMeta?.value ?? shape.dataset.value ?? 0)
                : 0;
            const lowFilterControl =
                band === 1
                    ? findControl(section, "INPUT_HPFON")
                        ?? findControl(section, "INPUT_HPF_ON")
                    : null;
            const lowFilterEnabled = lowFilterControl
                ? Number(lowFilterControl.controlMeta?.value
                    ?? lowFilterControl.dataset.value ?? 0) > 0
                : false;
            const dedicatedHpfFrequency = findControl(section, "INPUT_HPFFREQ");

            return {
                gainDb: gainToDb(
                    gain,
                    Number.isFinite(visibleGain) ? visibleGain : controlValue(gain)
                ),
                frequencyHz: frequencyToHz(frequency),
                q: qToValue(q),
                shape: lowFilterEnabled && !dedicatedHpfFrequency
                    ? 2
                    : shapeEnabled
                        ? (band === 1 ? 1 : shapeType)
                        : 0
            };
        }).filter(Boolean);

        const hpf = findControl(section, "INPUT_HPFON")
            ?? findControl(section, "INPUT_HPF_ON");
        const hpfFrequency = findControl(section, "INPUT_HPFFREQ");
        const lpf = findControl(section, "INPUT_LPF")
            ?? findControl(section, "INPUT_LPF_ON");
        const lowBand = bands[0];
        const highBand = bands[3];
        const filters = {
            hpfEnabled: hpf ? Number(hpf.controlMeta?.value ?? hpf.dataset.value ?? 0) > 0 : false,
            hpfFrequencyHz: hpfFrequency
                ? frequencyToHz(hpfFrequency)
                : lowBand?.frequencyHz,
            lpfEnabled: highBand?.shape === 2
                || (lpf ? Number(lpf.controlMeta?.value ?? lpf.dataset.value ?? 0) > 0 : false),
            lpfFrequencyHz: highBand?.frequencyHz
        };

        drawEqResponse(graph, bands, filters);
    };

    section.querySelectorAll(
        '[data-role^="INPUT_EQ"], [data-role^="INPUT_HPF"], [data-role^="INPUT_LPF"]'
    ).forEach(control => {
        control.addEventListener("control-update", update);
    });
    widget.addEventListener("input", update);
    widget.addEventListener("pointermove", update);
    update();
}

function drawEqResponse(svg, bands, filters = {}) {
    const plot = RESPONSE_GRAPH_SIZE.plot;
    const width = RESPONSE_GRAPH_SIZE.width;
    const height = RESPONSE_GRAPH_SIZE.height;
    const xScale = frequency => (
        Math.log(frequency / EQ_MIN_FREQUENCY)
        / Math.log(EQ_MAX_FREQUENCY / EQ_MIN_FREQUENCY)
    );
    const yScale = value => height - plot.bottom
        - (value - (-18)) / (18 - (-18))
        * (height - plot.top - plot.bottom);
    const group = prepareResponsePlot(svg, {
        width,
        height,
        plot,
        xAxis: {
            label: "Frequency",
            unit: "Hz",
            ticks: [
                { value: 20, label: "20" },
                { value: 100, label: "100" },
                { value: 1000, label: "1k" },
                { value: 10000, label: "10k" },
                { value: 20000, label: "20k" }
            ],
            scale: xScale
        },
        yAxis: {
            label: "Gain",
            unit: "dB",
            ticks: [-18, -12, -6, 0, 6, 12, 18],
            scale: yScale
        }
    });
    const points = [];

    for (let index = 0; index <= 300; index++) {
        const frequency = EQ_MIN_FREQUENCY * (
            EQ_MAX_FREQUENCY / EQ_MIN_FREQUENCY
        ) ** (index / 300);
        const gainDb = bands.reduce(
            (total, band, bandIndex) => total + eqBandGainDb(frequency, band, bandIndex),
            0
        ) + eqFilterGainDb(frequency, filters);
        points.push([
            plot.left + (width - plot.left - plot.right) * index / 300,
            yScale(Math.max(-18, Math.min(18, gainDb)))
        ]);
    }

    group.appendChild(path(points, "eq-response-line"));
}

function findControl(section, role) {
    return role ? section.querySelector(`[data-role="${role}"]`) : null;
}

function controlValue(control) {
    const input = control?.querySelector('input[type="range"]');
    const value = Number(input?.value);
    return Number.isFinite(value) ? value : Number(control?.controlMeta?.value);
}

function normalizedValue(control) {
    const value = controlValue(control);
    const min = Number(control.controlMeta?.min ?? control.dataset.min);
    const max = Number(control.controlMeta?.max ?? control.dataset.max);
    if (!Number.isFinite(value) || !Number.isFinite(min) || max <= min) return 0.5;
    return Math.max(0, Math.min(1, (value - min) / (max - min)));
}

function gainToDb(control, value = controlValue(control)) {
    const metadata = control.controlMeta;
    const unitMin = Number(metadata?.unitMin);
    const unitMax = Number(metadata?.unitMax);
    const min = Number(metadata?.min ?? control.dataset.min);
    const max = Number(metadata?.max ?? control.dataset.max);
    const normalized = Number.isFinite(value) && Number.isFinite(min) && max > min
        ? Math.max(0, Math.min(1, (value - min) / (max - min)))
        : 0.5;
    if (Number.isFinite(unitMin) && Number.isFinite(unitMax) && unitMax > unitMin) {
        return unitMin + normalized * (unitMax - unitMin);
    }
    return -18 + normalized * 36;
}

function frequencyToHz(control) {
    return EQ_MIN_FREQUENCY * (
        EQ_MAX_FREQUENCY / EQ_MIN_FREQUENCY
    ) ** normalizedValue(control);
}

function qToValue(control) {
    return 0.1 * (100 ** normalizedValue(control));
}

function eqBandGainDb(frequency, band, index) {
    if (index === 0 && band.shape === 2) return 0;
    if (index === 3 && band.shape === 2) return 0;
    if (index === 0 && band.shape === 1) {
        return lowShelfGainDb(frequency, band.frequencyHz, band.gainDb);
    }
    if (index === 3 && band.shape === 1) {
        return highShelfGainDb(frequency, band.frequencyHz, band.gainDb);
    }
    return biquadGainDb(frequency, band);
}

function eqFilterGainDb(frequency, filters) {
    let gainDb = 0;
    if (filters.hpfEnabled && filters.hpfFrequencyHz) {
        const ratio = frequency / filters.hpfFrequencyHz;
        gainDb -= 6 * Math.log10(1 + 1 / (ratio ** 4));
    }
    if (filters.lpfEnabled && filters.lpfFrequencyHz) {
        const ratio = frequency / filters.lpfFrequencyHz;
        gainDb -= 6 * Math.log10(1 + ratio ** 4);
    }
    return gainDb;
}

function lowShelfGainDb(frequency, centerHz, gainDb) {
    const ratio = Math.log2(Math.max(1, frequency) / Math.max(1, centerHz));
    const blend = 0.5 - 0.5 * Math.tanh(ratio);
    return gainDb * blend;
}

function highShelfGainDb(frequency, centerHz, gainDb) {
    const ratio = Math.log2(Math.max(1, frequency) / Math.max(1, centerHz));
    const blend = 0.5 + 0.5 * Math.tanh(ratio);
    return gainDb * blend;
}

function biquadGainDb(frequency, band) {
    const sampleRate = 48000;
    const boundedFrequency = Math.max(1, Math.min(sampleRate / 2, band.frequencyHz));
    const amplitude = 10 ** (band.gainDb / 40);
    const omega = 2 * Math.PI * boundedFrequency / sampleRate;
    const cosine = Math.cos(omega);
    const alpha = Math.sin(omega) / (2 * Math.max(0.1, band.q));
    const a0 = 1 + alpha / amplitude;
    const b0 = (1 + alpha * amplitude) / a0;
    const b1 = (-2 * cosine) / a0;
    const b2 = (1 - alpha * amplitude) / a0;
    const a1 = (-2 * cosine) / a0;
    const a2 = (1 - alpha / amplitude) / a0;
    const angle = 2 * Math.PI * frequency / sampleRate;
    const realNumerator = b0 + b1 * Math.cos(angle) + b2 * Math.cos(2 * angle);
    const imaginaryNumerator = -b1 * Math.sin(angle) - b2 * Math.sin(2 * angle);
    const realDenominator = 1 + a1 * Math.cos(angle) + a2 * Math.cos(2 * angle);
    const imaginaryDenominator = -a1 * Math.sin(angle) - a2 * Math.sin(2 * angle);
    const magnitude = Math.hypot(realNumerator, imaginaryNumerator)
        / Math.max(1e-12, Math.hypot(realDenominator, imaginaryDenominator));
    return 20 * Math.log10(Math.max(1e-12, magnitude));
}
