import { attachEqResponseGraph } from "./visualizations/eq-response-graph.js";
import { attachDynamicsBlockGraph } from "./visualizations/dynamics-response-graph.js";

export function attachChannelDetailVisualizations(panel) {
    const eqSection = panel.querySelector(
        '[data-role^="INPUT_EQ"][data-role$="_GAIN"]'
    )?.closest(".detail-section");
    if (eqSection) attachEqResponseGraph(eqSection);

    panel.querySelectorAll(".dynamics-widget").forEach(widget => {
        const dynamicsSection = widget.closest(".detail-section");
        if (dynamicsSection) attachDynamicsBlockGraph(dynamicsSection, widget);
    });
}
