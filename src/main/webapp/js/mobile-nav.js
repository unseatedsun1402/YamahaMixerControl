export function createMobileNavToggle(panel, label) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "mobile-nav-toggle soft-key";
    button.dataset.navLabel = label;
    button.textContent = `${label} |`;
    button.setAttribute("aria-controls", panel.id);
    button.setAttribute("aria-expanded", "false");
    button.setAttribute("aria-label", `Expand ${label.toLowerCase()} navigation`);
    button.addEventListener("click", () => {
        const expanded = !panel.classList.contains("mobile-expanded");
        const otherId = panel.id === "view-ribbon"
            ? "bank-selector"
            : panel.id === "bank-selector"
                ? "view-ribbon"
                : null;
        const otherPanel = otherId && panel.closest("#ui-root")?.querySelector(`#${otherId}`);
        if (expanded && otherPanel) {
            collapseMobileNav(otherPanel);
        }
        setMobileNavState(panel, button, label, expanded);
    });
    return button;
}

export function collapseMobileNav(panel) {
    if (!panel) return;
    const button = panel.querySelector(".mobile-nav-toggle");
    if (button) {
        setMobileNavState(panel, button, button.dataset.navLabel, false);
    } else {
        panel.classList.remove("mobile-expanded");
        updateRootNavState(panel, false);
    }
}

function setMobileNavState(panel, button, label, expanded) {
    panel.classList.toggle("mobile-expanded", expanded);
    button.classList.toggle("active", expanded);
    button.textContent = `${label} ${expanded ? "▾" : "|"}`;
    button.setAttribute("aria-expanded", String(expanded));
    button.setAttribute(
        "aria-label",
        `${expanded ? "Collapse" : "Expand"} ${label.toLowerCase()} navigation`
    );
    updateRootNavState(panel, expanded);
}

function updateRootNavState(panel, expanded) {
    const root = panel.closest("#ui-root");
    if (!root) return;
    if (panel.id === "view-ribbon") {
        root.classList.toggle("mobile-view-expanded", expanded);
    } else if (panel.id === "bank-selector") {
        root.classList.toggle("mobile-bank-expanded", expanded);
    }
}
