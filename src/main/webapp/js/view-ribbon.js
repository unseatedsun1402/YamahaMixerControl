import { createMobileNavToggle, collapseMobileNav } from "./mobile-nav.js";

export function buildViewRibbonFromModel(
    model,
    handleSofSelection
) {

    const panel =
        document.getElementById(
            "view-ribbon"
        );

    if (!panel) return;

    const deskStatusElement = document.getElementById("desk-status");
    panel.classList.remove("mobile-expanded");
    panel.replaceChildren();
    if (deskStatusElement) panel.appendChild(deskStatusElement);
    panel.appendChild(createMobileNavToggle(panel, "VIEWS"));

    let longFaders = false;
    try {
        longFaders = localStorage.getItem("mixer.longFaders") === "true";
    } catch {
        longFaders = false;
    }

    document.body.classList.toggle("long-faders", longFaders);

    const longFaderBtn = document.createElement("button");
    longFaderBtn.type = "button";
    longFaderBtn.className = "sof-btn soft-key long-faders-btn";
    longFaderBtn.textContent = "LONG FADERS";
    longFaderBtn.setAttribute("aria-pressed", String(longFaders));
    longFaderBtn.classList.toggle("active", longFaders);
    longFaderBtn.addEventListener("click", () => {
        const enabled = !document.body.classList.contains("long-faders");
        document.body.classList.toggle("long-faders", enabled);
        longFaderBtn.classList.toggle("active", enabled);
        longFaderBtn.setAttribute("aria-pressed", String(enabled));
        try {
            localStorage.setItem("mixer.longFaders", String(enabled));
        } catch {
            // Long-fader mode remains active for this page session.
        }
        collapseMobileNav(panel);
    });
    panel.appendChild(longFaderBtn);

    const settingsLink = document.createElement("a");
    settingsLink.className = "sof-btn soft-key page-nav-link";
    settingsLink.href = "/MidiControl/settings.html";
    settingsLink.textContent = "SETTINGS";
    panel.appendChild(settingsLink);

    const metersLink = document.createElement("a");
    metersLink.className = "sof-btn soft-key page-nav-link";
    metersLink.href = "/MidiControl/meters.html";
    metersLink.textContent = "METERS";
    panel.appendChild(metersLink);

    // SOF BUTTONS

    const sends = new Set();

    for (const c of model.controls) {

        if (!c?.canonicalId) {
            continue;
        }

        const match =
            c.canonicalId.match(
                /k(AUX|Mix)(\d+)Level/i
            );

        if (!match) {
            continue;
        }

        let type =
            match[1].toUpperCase();

        const index =
            match[2];

        if (type === "AUX") {
            type = "MIX";
        }

        sends.add(
            `${type}${index}`
        );
    }

    const sorted =
        Array.from(sends).sort(
            (a, b) => {

                const aNum =
                    Number(
                        a.replace(
                            /\D+/g,
                            ""
                        )
                    );

                const bNum =
                    Number(
                        b.replace(
                            /\D+/g,
                            ""
                        )
                    );

                return aNum - bNum;
            }
        );

    for (const sendId of sorted) {

        const btn =
            document.createElement(
                "button"
            );

        const sendNumber = Number(sendId.replace(/\D+/g, ""));
        const sendBank = Math.floor(((sendNumber - 1) % 16) / 4) + 1;
        btn.className = `sof-btn soft-key sof-send-btn sof-send-bank-${sendBank}`;
        btn.textContent = sendId;
        btn.setAttribute("aria-pressed", "false");
        btn.dataset.send = sendId.toLowerCase();

        btn.addEventListener(
            "click",
            () => {
                panel.querySelectorAll(".sof-send-btn").forEach(sendButton => {
                    const isActive = sendButton === btn;
                    sendButton.classList.toggle("active", isActive);
                    sendButton.setAttribute("aria-pressed", String(isActive));
                });
                handleSofSelection(
                    sendId.toLowerCase()
                );
                collapseMobileNav(panel);
            }
        );

        panel.appendChild(
            btn
        );
    }

}

export function buildPatchRibbon(selectBank) {

    const panel = document.getElementById("patch-ribbon");
    if (!panel) return;

    panel.innerHTML = "";

    for (const bank of window.patchBanks) {

        const btn = document.createElement("button");
        btn.className = "sof-btn off";
        btn.textContent = bank.label;
        btn.dataset.bankId = bank.id;
        const initial = bank.id === (window.currentBankId || "bank.inputs");
        btn.classList.toggle("active", initial);
        btn.setAttribute("aria-pressed", String(initial));

        btn.addEventListener("click", () => {
            panel.querySelectorAll("[data-bank-id]").forEach(ribbonButton => {
                const active = ribbonButton === btn;
                ribbonButton.classList.toggle("active", active);
                ribbonButton.setAttribute("aria-pressed", String(active));
            });
            selectBank(bank.id);
        });

        panel.appendChild(btn);
    }
}
