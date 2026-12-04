console.log(">>> Meter.js LOADED <<<");

function getCssColor(name) {
    return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

function normaliseRawValue(raw, is14Bit) {
    const is14 = (is14Bit === true || is14Bit === "true");
    // The 7-bit dB scale tops out at 111, not the MIDI value limit of 127.
    const max = is14 ? 4368 : 111;
    const normalised = Math.floor((raw / max) * 16);
    return Math.min(Math.max(normalised, 0), 16);
}

function throttle(updateFn, interval = 100) {
    let lastTime = 0;
    let pending = null;

    return (...args) => {
        const now = performance.now();

        if (now - lastTime >= interval) {
            lastTime = now;
            updateFn(...args);
        } else {
            pending = args;
            setTimeout(() => {
                if (pending && performance.now() - lastTime >= interval) {
                    updateFn(...pending);
                    lastTime = performance.now();
                    pending = null;
                }
            }, interval);
        }
    };
}


export function createSevenSegmentMeter() {
    const wrapper = document.createElement("div");
    wrapper.className = "seven-segment-meter";

    // Channel label
    const channelLabel = document.createElement("div");
    channelLabel.className = "meter-channel-label";
    channelLabel.textContent = "--";
    wrapper.appendChild(channelLabel);

    // Main value display
    const display = document.createElement("div");
    display.className = "seven-segment-display";
    display.textContent = "--";
    wrapper.appendChild(display);

    // dB label
    const dbLabel = document.createElement("div");
    dbLabel.className = "meter-db-label";
    dbLabel.textContent = "-- dB";
    wrapper.appendChild(dbLabel);

    wrapper.update = throttle((value, dB, offset) => {
        channelLabel.textContent = `CH ${offset + 1}`;
        display.textContent = value;
        dbLabel.textContent = `${dB} dB`;

        const numericDb = parseFloat(dB);
        if (numericDb > -20) display.style.color = getCssColor("--mix-color-meter-red");
        else if (numericDb > -40) display.style.color = getCssColor("--mix-color-meter-yellow");
        else display.style.color = getCssColor("--mix-color-meter-green");
    }, 100);

    return wrapper;
}



export function createFifteenSegmentMeter() {
    const wrapper = document.createElement("div");
    wrapper.className = "fifteen-segment-meter";

    // Channel label
    const channelLabel = document.createElement("div");
    channelLabel.className = "meter-channel-label";
    channelLabel.textContent = "--";
    wrapper.appendChild(channelLabel);

    // Segments
    const segments = [];
    for (let i = 0; i < 16; i++) {
        const seg = document.createElement("div");
        seg.className = "segment";
        wrapper.appendChild(seg);
        segments.push(seg);
    }

    // dB label
    const dbLabel = document.createElement("div");
    dbLabel.className = "meter-db-label";
    dbLabel.textContent = "-- dB";
    wrapper.appendChild(dbLabel);

    wrapper.update = throttle((rawValue, dB, is14Bit, offset) => {

        channelLabel.textContent = `CH ${offset + 1}`;
        dbLabel.textContent = `${dB} dB`;

        const level = normaliseRawValue(rawValue, is14Bit);

        wrapper.title = `Level: ${dB} dB`;

        const OFF = getCssColor("--mix-color-neutral-dark");

        for (let i = 0; i < level; i++) {
            let colour;
            if (i < 10) colour = getCssColor("--mix-color-meter-green");
            else if (i < 13) colour = getCssColor("--mix-color-meter-yellow");
            else colour = getCssColor("--mix-color-meter-red");

            if (segments[i].style.backgroundColor !== colour) {
                segments[i].style.backgroundColor = colour;
            }
        }

        for (let i = level; i < segments.length; i++) {
            if (segments[i].style.backgroundColor !== OFF) {
                segments[i].style.backgroundColor = OFF;
            }
        }

    }, 100);

    return wrapper;
}

export function createLedMeter() {

    const led = document.createElement("div");
    led.className = "led-meter";

    led.update = throttle((rawValue, dB) => {

        const db = parseFloat(dB);

        let colour = getCssColor("--mix-color-neutral-dark");

        if (db >= 0) {
            colour = getCssColor("--mix-color-meter-red");
        }
        else if (db > -10) {
            colour = getCssColor("--mix-color-meter-yellow");
        }
        else if (db > -30) {
            colour = getCssColor("--mix-color-meter-green");
        }
        else if (db > -56) {
            colour = getCssColor("--mix-color-meter-blue");
        }

        led.style.backgroundColor = colour;

    }, 50);

    return led;
}