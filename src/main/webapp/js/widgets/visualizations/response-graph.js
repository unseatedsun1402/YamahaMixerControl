export const SVG_NS = "http://www.w3.org/2000/svg";

export const RESPONSE_GRAPH_SIZE = {
    width: 600,
    height: 190,
    plot: { left: 44, right: 12, top: 12, bottom: 30 }
};

export function createResponseGraph({
    className,
    label,
    width = RESPONSE_GRAPH_SIZE.width,
    height = RESPONSE_GRAPH_SIZE.height
}) {
    const svg = document.createElementNS(SVG_NS, "svg");
    svg.classList.add("detail-response-graph", className);
    svg.setAttribute("viewBox", `0 0 ${width} ${height}`);
    svg.setAttribute("role", "img");
    svg.setAttribute("aria-label", label);
    return svg;
}

export function prepareResponsePlot(svg, {
    width = RESPONSE_GRAPH_SIZE.width,
    height = RESPONSE_GRAPH_SIZE.height,
    plot = RESPONSE_GRAPH_SIZE.plot,
    xAxis,
    yAxis
}) {
    svg.replaceChildren();
    const plotWidth = width - plot.left - plot.right;
    const plotHeight = height - plot.top - plot.bottom;
    const group = createSvgElement("g");

    yAxis.ticks.forEach(value => {
        const y = yAxis.scale(value);
        group.appendChild(line(plot.left, y, width - plot.right, y, "graph-grid"));
        addText(
            group,
            plot.left - 7,
            y + 3,
            String(value),
            "graph-tick",
            "end"
        );
    });

    xAxis.ticks.forEach(tick => {
        const x = plot.left + plotWidth * xAxis.scale(tick.value);
        group.appendChild(line(x, plot.top, x, height - plot.bottom, "graph-grid"));
        addText(
            group,
            x,
            height - plot.bottom + 15,
            tick.label,
            "graph-tick",
            "middle"
        );
    });

    group.appendChild(line(plot.left, plot.top, plot.left, height - plot.bottom, "graph-axis"));
    group.appendChild(line(
        plot.left,
        height - plot.bottom,
        width - plot.right,
        height - plot.bottom,
        "graph-axis"
    ));

    const xLabel = axisLabel(xAxis);
    const yLabel = axisLabel(yAxis);
    addText(
        group,
        plot.left + plotWidth / 2,
        height - 2,
        xLabel,
        "graph-label",
        "middle"
    );
    addText(
        group,
        11,
        plot.top + plotHeight / 2,
        yLabel,
        "graph-label",
        "middle"
    ).setAttribute("transform", `rotate(-90 11 ${plot.top + plotHeight / 2})`);

    svg.appendChild(group);
    return group;
}

function axisLabel(axis) {
    return axis.unit ? `${axis.label} (${axis.unit})` : axis.label;
}

export function createSvgElement(tagName) {
    return document.createElementNS(SVG_NS, tagName);
}

export function line(x1, y1, x2, y2, className) {
    const element = createSvgElement("line");
    element.setAttribute("x1", x1);
    element.setAttribute("y1", y1);
    element.setAttribute("x2", x2);
    element.setAttribute("y2", y2);
    element.setAttribute("class", className);
    return element;
}

export function path(points, className) {
    const element = createSvgElement("path");
    element.setAttribute(
        "d",
        points
            .map(([x, y], index) => `${index ? "L" : "M"}${x.toFixed(2)},${y.toFixed(2)}`)
            .join(" ")
    );
    element.setAttribute("class", className);
    return element;
}

export function circle(cx, cy, className) {
    const element = createSvgElement("circle");
    element.setAttribute("cx", cx);
    element.setAttribute("cy", cy);
    element.setAttribute("r", "3");
    element.setAttribute("class", className);
    return element;
}

export function addText(parent, x, y, value, className, anchor) {
    const element = createSvgElement("text");
    element.setAttribute("x", x);
    element.setAttribute("y", y);
    element.setAttribute("class", className);
    element.setAttribute("text-anchor", anchor);
    element.textContent = value;
    parent.appendChild(element);
    return element;
}
