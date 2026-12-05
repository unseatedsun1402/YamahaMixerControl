(function () {
    const THEME_KEY = "MidiControl.themePreference";

    function readPreference() {
        try {
            const preference = localStorage.getItem(THEME_KEY);
            return ["modern", "01v96i", "02r", "m7cl"].includes(preference)
                ? preference
                : "modern";
        } catch (_) {
            return "modern";
        }
    }

    function resolveTheme(preference) {
        return ["modern", "01v96i", "02r", "m7cl"].includes(preference)
            ? preference
            : "modern";
    }

    function applyTheme(preference) {
        const resolved = resolveTheme(preference);
        document.documentElement.dataset.theme = resolved;
        document.documentElement.dataset.themePreference = resolved;
        return resolved;
    }

    function setThemePreference(preference) {
        const resolved = resolveTheme(preference);
        try {
            localStorage.setItem(THEME_KEY, resolved);
        } catch (error) {
            console.warn("[Theme] Could not remember theme preference:", error);
        }
        return applyTheme(resolved);
    }

    window.MixerThemes = {
        applyTheme,
        setThemePreference,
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
