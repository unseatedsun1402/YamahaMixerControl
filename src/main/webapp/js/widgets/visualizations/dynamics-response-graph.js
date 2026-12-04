import {
    RESPONSE_GRAPH_SIZE,
    createResponseGraph,
    prepareResponsePlot,
    circle,
    path
} from "./response-graph.js";

const COMPRESSOR_RATIOS = [
    1, 1.1, 1.3, 1.5, 1.7, 2, 2.5, 3,
    3.5, 4, 5, 6, 8, 10, 20, Infinity
];

export function attachDynamicsBlockGraph(section, widget) {
    const block = widget.dataset.block;
    const graph = createResponseGraph({
        className: "dynamics-response-graph",
        label: "Dynamics response, input and output in decibels"
    });
    graph.setAttribute("viewBox", "44 12 544 148");
    graph.setAttribute("preserveAspectRatio", "none");
    widget.querySelector(".dynamics-graph-slot")?.appendChild(graph);

    const update = () => {
        const enabled = controlEnabled(section, block);
        const type = selectedType(section, block);
        const threshold = findControl(section, `DYNAMICS${block}_THRESHOLD`);
        const thresholdDb = threshold ? thresholdToDb(threshold) : -18;
        const range = findControl(section, `DYNAMICS${block}_RANGE`);
        const gateLike = type
            ? /gate|duck/i.test(type)
            : block === "1";

        graph.classList.toggle("gate-response-graph", gateLike);
        graph.classList.toggle("compressor-response-graph", !gateLike);
        graph.setAttribute(
            "aria-label",
            `${type || (gateLike ? "Gate" : "Compressor")} response, input and output in decibels`
        );

        if (gateLike) {
            drawGateResponse(
                graph,
                thresholdDb,
                range ? Number(controlValue(range)) : -60,
                enabled,
                /duck/i.test(type)
            );
            return;
        }

        const ratio = findControl(section, `DYNAMICS${block}_RATIO`);
        const gain = findControl(section, `DYNAMICS${block}_GAIN`);
        const knee = findControl(section, `DYNAMICS${block}_KNEE`);
        drawCompressorResponse(
            graph,
            thresholdDb,
            ratio ? ratioToValue(ratio) : 4,
            gain ? Number(controlValue(gain)) / 10 : 0,
            knee ? Number(controlValue(knee)) / 10 : 0,
            enabled,
            /expand/i.test(type)
        );
    };

    section.querySelectorAll(
        `[data-role^="DYNAMICS${block}_"]`
    ).forEach(control => {
        control.addEventListener("control-update", update);
        control.addEventListener("input", update);
        control.addEventListener("change", update);
    });
    widget.addEventListener("click", update);
    widget.addEventListener("input", update);
    widget.addEventListener("pointermove", update);
    update();
}

function controlEnabled(section, block) {
    const control = findControl(section, `DYNAMICS${block}_ON`);
    const button = control?.querySelector(".toggle-button");
    return button
        ? button.classList.contains("active")
        : Number(control?.controlMeta?.value ?? 0) > 0;
}

function selectedType(section, block) {
    const control = findControl(section, `DYNAMICS${block}_TYPE`);
    const select = control?.querySelector("select");
    return select?.selectedOptions[0]?.textContent
        ?? control?.controlMeta?.options?.find(
            option => option.source === Number(controlValue(control))
        )?.name
        ?? "";
}

function findControl(section, role) {
    return section.querySelector(`[data-role="${role}"]`);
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

function thresholdToDb(control) {
    const value = controlValue(control);
    return Number.isFinite(value) ? value / 10 : -40;
}

function ratioToValue(control) {
    const select = control?.querySelector("select");
    const optionName = select?.selectedOptions[0]?.textContent
        ?? control?.controlMeta?.options?.find(
            option => option.source === Number(controlValue(control))
        )?.name;
    const labeledRatio = Number(String(optionName ?? "").match(/^(\d+(?:\.\d+)?)/)?.[1]);
    if (Number.isFinite(labeledRatio) && labeledRatio > 0) {
        return labeledRatio;
    }

    const index = Math.round(normalizedValue(control) * (COMPRESSOR_RATIOS.length - 1));
    const ratio = COMPRESSOR_RATIOS[index];
    return Number.isFinite(ratio) ? ratio : 20;
}

function dynamicsAxes(svg) {
    const plot = RESPONSE_GRAPH_SIZE.plot;
    const width = RESPONSE_GRAPH_SIZE.width;
    const height = RESPONSE_GRAPH_SIZE.height;
    const linearScale = value => height - plot.bottom
        - (value - (-60)) / (0 - (-60))
        * (height - plot.top - plot.bottom);
    const group = prepareResponsePlot(svg, {
        width,
        height,
        plot,
        xAxis: {
            label: "Input level",
            unit: "dB",
            ticks: [
                { value: -60, label: "-60" },
                { value: -40, label: "-40" },
                { value: -20, label: "-20" },
                { value: 0, label: "0" }
            ],
            scale: value => (value - (-60)) / 60
        },
        yAxis: {
            label: "Output",
            unit: "dB",
            ticks: [-60, -40, -20, 0],
            scale: linearScale
        }
    });
    return { group, plot, width, height, linearScale };
}

function drawGateResponse(svg, thresholdDb, rangeDb, enabled, ducking) {
    const { group, plot, width, height, linearScale } = dynamicsAxes(svg);
    const threshold = Math.max(-60, Math.min(0, thresholdDb));
    const range = Math.max(-60, Math.min(0, rangeDb));
    const points = [];

    for (let index = 0; index <= 120; index++) {
        const input = -60 + index / 2;
        let output = input;
        if (enabled) {
            const attenuate = ducking ? input >= threshold : input < threshold;
            if (attenuate) output = Math.max(-60, input + range);
        }
        points.push([
            plot.left + (width - plot.left - plot.right) * (input + 60) / 60,
            linearScale(Math.max(-60, Math.min(0, output)))
        ]);
    }
    group.appendChild(path(points, enabled ? "gate-response-line" : "graph-bypass-line"));
    group.appendChild(circle(
        plot.left + (width - plot.left - plot.right) * (threshold + 60) / 60,
        linearScale(threshold),
        "graph-threshold-marker"
    ));
}

function drawCompressorResponse(
    svg,
    thresholdDb,
    ratio,
    gainDb,
    kneeDb,
    enabled,
    expanding
) {
    const { group, plot, width, height, linearScale } = dynamicsAxes(svg);
    const threshold = Math.max(-60, Math.min(0, thresholdDb));
    const knee = Math.max(0, Math.min(12, kneeDb));
    const points = [];

    for (let index = 0; index <= 120; index++) {
        const input = -60 + index / 2;
        let output = input;
        if (enabled) {
            const over = input - threshold;
            if (expanding && over < 0) {
                output = threshold + over * ratio;
            } else if (!expanding) {
                const lower = -knee / 2;
                if (over >= knee / 2) {
                    output = threshold + over / ratio;
                } else if (over > lower && knee > 0) {
                    output = input
                        + (1 / ratio - 1) * (over - lower) ** 2 / (2 * knee);
                }
            }
            output += gainDb;
        }
        points.push([
            plot.left + (width - plot.left - plot.right) * (input + 60) / 60,
            linearScale(Math.max(-60, Math.min(0, output)))
        ]);
    }

    group.appendChild(path(
        points,
        enabled ? "compressor-response-line" : "graph-bypass-line"
    ));
    group.appendChild(circle(
        plot.left + (width - plot.left - plot.right) * (threshold + 60) / 60,
        linearScale(Math.max(-60, Math.min(0, threshold + gainDb))),
        "graph-threshold-marker"
    ));
}
