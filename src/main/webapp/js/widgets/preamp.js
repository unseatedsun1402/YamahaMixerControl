export function createPreampWidget(section) {
    if (section.querySelector(".preamp-widget")) {
        return;
    }

    const patch =
        section.querySelector('[data-role="INPUT_PATCH"]');

    const gain =
        section.querySelector('[data-role="INPUT_GAIN"]');

    const phantom =
        section.querySelector('[data-role="INPUT_PHANTOM"]');

    const polarity =
        section.querySelector('[data-role="INPUT_PHASE"]');

    if (!patch && !gain && !phantom && !polarity) {
        return;
    }

    const widget = document.createElement("div");
    widget.className = "preamp-widget";

    const controlsRow = document.createElement("div");
    controlsRow.className = "preamp-controls-row";

    if(patch) controlsRow.appendChild(patch);
    if (gain) {
        gain.classList.add("knob-role-gain");
        controlsRow.appendChild(gain);
    }
    if (phantom) controlsRow.appendChild(phantom);
    if (polarity) controlsRow.appendChild(polarity);

    widget.appendChild(controlsRow);

    section.appendChild(widget);
}
