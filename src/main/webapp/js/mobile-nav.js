export function createMobileNavToggle(panel, label) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "mobile-nav-toggle soft-key";
    button.textContent = label;
    button.setAttribute("aria-expanded", "false");
    button.setAttribute("aria-label", `Expand ${label.toLowerCase()} navigation`);
    button.addEventListener("click", () => {
        const expanded = panel.classList.toggle("mobile-expanded");
        button.setAttribute("aria-expanded", String(expanded));
        button.setAttribute(
            "aria-label",
            `${expanded ? "Collapse" : "Expand"} ${label.toLowerCase()} navigation`
        );
    });
    return button;
}

export function collapseMobileNav(panel) {
    panel.classList.remove("mobile-expanded");
    const button = panel.querySelector(".mobile-nav-toggle");
    if (!button) return;
    button.setAttribute("aria-expanded", "false");
    button.setAttribute("aria-label", `Expand ${button.textContent.toLowerCase()} navigation`);
}
