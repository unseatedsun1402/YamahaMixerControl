(function () {
    const THEME_KEY = "MidiControl.themePreference";
    const DESK_KEY = "MidiControl.deskTheme";

    const deskThemes = {
        YAMAHA_01V96I: "01v96i",
        YAMAHA_M7CL: "m7cl",
        YAMAHA_02R: "02r"
    };

    function readPreference() {
        try {
            return localStorage.getItem(THEME_KEY) || "desk";
        } catch (_) {
            return "desk";
        }
    }

    function readDeskTheme() {
        try {
            return localStorage.getItem(DESK_KEY) || "modern";
        } catch (_) {
            return "modern";
        }
    }

    function resolveTheme(preference) {
        if (preference === "desk") {
            return readDeskTheme();
        }
        return ["modern", "01v96i", "02r", "m7cl"].includes(preference)
            ? preference
            : "modern";
    }

    function applyTheme(preference) {
        const resolved = resolveTheme(preference);
        document.documentElement.dataset.theme = resolved;
        document.documentElement.dataset.themePreference = preference;
        return resolved;
    }

    function setThemePreference(preference) {
        try {
            localStorage.setItem(THEME_KEY, preference);
        } catch (error) {
            console.warn("[Theme] Could not remember theme preference:", error);
        }
        return applyTheme(preference);
    }

    function setDeskType(deskType) {
        const deskTheme = deskThemes[deskType] || "modern";
        try {
            localStorage.setItem(DESK_KEY, deskTheme);
        } catch (error) {
            console.warn("[Theme] Could not remember desk theme:", error);
        }
        if (readPreference() === "desk") {
            applyTheme("desk");
        }
        return deskTheme;
    }

    window.MixerThemes = {
        applyTheme,
        setThemePreference,
        setDeskType,
        getThemePreference: readPreference,
        getResolvedTheme: () => resolveTheme(readPreference()),
        classifyReadout
    };

    applyTheme(readPreference());

    function classifyReadout(element) {
        const text = (element.textContent || "").trim();
        const numeric =
            /^[+-]?\d+(?:[.,]\d+)?(?:\s*(?:dB|:1|∞:1))?$/.test(text);
        element.classList.toggle("numeric-display", numeric);
    }

    function classifyAllReadouts(root = document) {
        root.querySelectorAll(".knob-readout, .fader-readout, .slider-readout")
            .forEach(classifyReadout);
    }

    classifyAllReadouts();

    if ("MutationObserver" in window) {
        let classifyTimer = null;
        const observer = new MutationObserver(mutations => {
            if (classifyTimer) {
                window.clearTimeout(classifyTimer);
            }
            classifyTimer = window.setTimeout(() => classifyAllReadouts(), 0);
        });
        observer.observe(document.documentElement, {
            subtree: true,
            childList: true,
            characterData: true
        });
    }

    window.setInterval(() => classifyAllReadouts(), 250);
})();
