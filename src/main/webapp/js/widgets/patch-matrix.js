import { renderSelect } from "./select.js";

function getCssColor(name) {
    return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

function loadPatchMatrixCss() {
  const link = document.createElement("link");
  link.rel = "stylesheet";
  link.href = "css/widgets/patch-matrix.css";
  document.head.appendChild(link);
}

function dump(obj) {
    return JSON.stringify(obj, null, 2);
}

export function renderHiddenPatchControls(model, container) {

    if (!container._hiddenControls) {
        container._hiddenControls = new Map();
        loadPatchMatrixCss();
    }

    for (const control of model.controls) {

        const canonicalId = control.canonicalId;

        if (container._hiddenControls.has(canonicalId)) {
            continue;
        }

        const hidden = renderSelect(control);
        hidden.style.display = "none";

        hidden.dataset.label = control.label
        // console.log(hidden);
        container.appendChild(hidden);
        container._hiddenControls.set(canonicalId, hidden);
    }
}

export function renderPatchMatrixOverlay(container) {

    container.classList.add("patch-matrix-overlay");

    container.querySelectorAll(":scope > .patch-matrix-macros, :scope > .patch-matrix-scroll")
        .forEach(element => element.remove());

    if (container._canvas) {
        container._canvas.remove();
        container._lastPatchState = null;
        console.info("Rendering Patch Matrix");
    }

    const canvas = document.createElement("canvas");
    canvas.className = "patch-matrix-canvas";
    container._canvas = canvas;

    const macroBar = document.createElement("div");
    macroBar.className = "patch-matrix-macros";

    const btnDefault = createMacroButton("Patch Default", () => {
        container._lastPatchState = snapshotPatchState(container);

        const { rows, visibleColumns } = container._canvasState;
        rows.forEach(([canonicalId, hidden], rowIndex) => {
            const sel = hidden.querySelector("select");
            const sourceIndex = getPatchDefaultValue(sel, visibleColumns, rowIndex);
            if (sourceIndex === null) return;
            sel.value = String(sourceIndex);
            sel.dispatchEvent(new Event("change"));
            hidden.dispatchEvent(new CustomEvent("control-update", { detail: { value: Number(sel.value) } }));
        });

        drawMatrix(container);
    });

    const btnClear = createMacroButton("Clear All", () => {
        container._lastPatchState = snapshotPatchState(container);

        const { rows } = container._canvasState;
        rows.forEach(([canonicalId, hidden]) => {
            const sel = hidden.querySelector("select");
            sel.value = "0";
            sel.dispatchEvent(new Event("change"));
            hidden.dispatchEvent(new CustomEvent("control-update", { detail: { value: 0 } }));
        });

        drawMatrix(container);
    });

    const btnUndo = createMacroButton("Undo", () => {
        const prev = container._lastPatchState;
        if (!prev) return;

        const current = snapshotPatchState(container);
        if (!statesDiffer(prev, current)) return;

        restorePatchState(container, prev);
    });

    macroBar.appendChild(btnDefault);
    macroBar.appendChild(btnClear);
    macroBar.appendChild(btnUndo);

    container.appendChild(macroBar);
    const scroll = document.createElement("div");
    scroll.className = "patch-matrix-scroll";
    scroll.appendChild(canvas);
    container.appendChild(scroll);

    const ctx = canvas.getContext("2d");

    const rows = [...container._hiddenControls.entries()];
    if (rows.length === 0) {
        canvas.remove();
        scroll.remove();
        macroBar.remove();
        console.warn("Patch matrix has no visible controls");
        return;
    }

    const anyHidden = rows[0][1];
    const select = anyHidden.querySelector("select");
    if (!select || select.options.length === 0) {
        canvas.remove();
        scroll.remove();
        macroBar.remove();
        console.warn("Patch matrix has no valid source values");
        return;
    }

    const minSrc = Number(select.options[0].value);
    const maxSrc = Number(select.options[select.options.length - 1].value);

    const columnMap = new Map();
    rows.forEach(([, hidden]) => {
        const rowSelect = hidden.querySelector("select");
        [...(rowSelect?.options ?? [])].forEach(option => {
            if (option.text.toUpperCase() === "NA") return;
            const value = Number(option.value);
            if (!columnMap.has(value)) {
                columnMap.set(value, option.text);
            }
        });
    });
    const visibleColumns = [...columnMap.entries()]
        .sort((left, right) => left[0] - right[0])
        .map(([value, name]) => ({ value, name }));

    const cellW = 52;
    const cellH = 24;
    const labelW = 120;
    const headerH = 24;
    const marginLeft = 24;

    const dpr = window.devicePixelRatio || 1;

    canvas.width = (marginLeft + labelW + visibleColumns.length * cellW) * dpr;
    canvas.height = (headerH + rows.length * cellH) * dpr;

    canvas.style.width =
        (marginLeft + labelW + visibleColumns.length * cellW) + "px";

    canvas.style.height =
        (headerH + rows.length * cellH) + "px";

    ctx.scale(dpr, dpr);

    // store state
    container._canvasState = {
        ctx,
        rows,
        minSrc,
        maxSrc,
        cellW,
        cellH,
        labelW,
        visibleColumns
    };

    drawMatrix(container);
    attachCanvasEvents(container);
    attachUpdateListeners(container);
}

function drawMatrix(container) {
    const canvas = container._canvas;
    const {
        ctx,
        rows,
        minSrc,
        maxSrc,
        cellW,
        cellH,
        labelW,
        visibleColumns
    } = container._canvasState;

    const headerH = 24;
    const marginLeft = 24;

    ctx.clearRect(0, 0, canvas.width, canvas.height);

    ctx.font = "12px Segoe UI";
    ctx.fillStyle = getCssColor("--mix-color-patch-text");
    ctx.imageSmoothingEnabled = false;
    ctx.textBaseline = "top";

    // header
    visibleColumns.forEach((col, columnIndex) => {
        const x = marginLeft + labelW + columnIndex * cellW;
        ctx.fillText(col.name, x + 4, 4);
    });

    // rows
    let destNo = 1;
    rows.forEach(([canonicalId, hidden], rowIndex) => {
        const hiddenSelect = hidden.querySelector("select");
        const current = Number(hiddenSelect.value);

        const y = headerH + rowIndex * cellH;

        ctx.fillStyle = getCssColor("--mix-color-patch-text");
        ctx.fillText(`${hidden.dataset.label} ${destNo}`, marginLeft, y + 4);
        destNo ++;

        visibleColumns.forEach((col, columnIndex) => {
            const x = marginLeft + labelW + columnIndex * cellW;
            const validOptions = [...hiddenSelect.options]
                .filter(option => option.text.toUpperCase() !== "NA")
                .map(option => Number(option.value));
            const valid = validOptions.includes(col.value);

            ctx.fillStyle =
                (!valid)
                    ? getCssColor("--mix-color-patch-bg")
                    : (col.value === current)
                    ? getCssColor("--mix-color-patch-selected")
                    : getCssColor("--mix-color-patch-bg");

            ctx.fillRect(x, y, cellW - 1, cellH - 1);
        });
    });

    // keep headerH/marginLeft in state for hit‑testing
    container._canvasState.headerH = headerH;
    container._canvasState.marginLeft = marginLeft;
}

function attachCanvasEvents(container) {
    const canvas = container._canvas;
    const {
        rows,
        visibleColumns,
        cellW,
        cellH,
        labelW,
        headerH,
        marginLeft
    } = container._canvasState;

    canvas.addEventListener("click", (e) => {
        const rect = canvas.getBoundingClientRect();
        const x = e.clientX - rect.left;
        const y = e.clientY - rect.top;

        if (y < headerH) return;
        const rowIndex = Math.floor((y - headerH) / cellH);
        const columnIndex =
            Math.floor((x - (marginLeft + labelW)) / cellW);

        console.log("click",{x,y,rowIndex,columnIndex});
        if (rowIndex < 0 || rowIndex >= rows.length) return;
        if (columnIndex < 0 || columnIndex >= visibleColumns.length) return;

        const srcIndex = visibleColumns[columnIndex].value;

        const [, hidden] = rows[rowIndex];
        const hiddenSelect = hidden.querySelector("select");

        if (!hiddenSelect) {
            console.error("No hidden select for row", rowIndex);
            return;
        }
        const valid = [...hiddenSelect.options].some(
            option => Number(option.value) === srcIndex
                && option.text.toUpperCase() !== "NA"
        );
        if (!valid) {
            console.warn("Patch source is not valid for this destination", {
                srcIndex,
                rowIndex,
                canonicalId: rows[rowIndex][0]
            });
            return;
        }

        hiddenSelect.value = String(srcIndex);
        hiddenSelect.dispatchEvent(new Event("change",{bubbles:true}));
        hidden.dispatchEvent(
            new CustomEvent("control-update",{
                detail:{value:srcIndex}
            })
        );

        drawMatrix(container);
    });
}

function attachUpdateListeners(container) {
    const { rows } = container._canvasState;

    rows.forEach(([canonicalId, hidden]) => {
        hidden.addEventListener("control-update", () => {
            drawMatrix(container);
        });
    });
}

function createMacroButton(label, handler) {
    const btn = document.createElement("button");
    btn.textContent = label;
    btn.className = "patch-matrix-macro";
    btn.addEventListener("click", handler);
    return btn;
}

function snapshotPatchState(container) {
    const { rows } = container._canvasState;
    return rows.map(([canonicalId, hidden]) => {
        const sel = hidden.querySelector("select");
        return Number(sel.value);
    });
}

function statesDiffer(a, b) {
    if (!a || !b) return true;
    if (a.length !== b.length) return true;
    return a.some((v, i) => v !== b[i]);
}

export function getPatchDefaultValue(select, visibleColumns, rowIndex) {
    if (!select) return null;

    const validOptions = [...select.options]
        .filter(option => option.text.toUpperCase() !== "NA")
        .map(option => Number(option.value));

    if (validOptions.length === 0) return null;

    const columnValue = visibleColumns?.[rowIndex + 1]?.value;
    if (columnValue !== undefined && validOptions.includes(columnValue)) {
        return columnValue;
    }

    return validOptions[rowIndex] ?? null;
}

function restorePatchState(container, previousState) {
    const { rows } = container._canvasState;
    rows.forEach(([, hidden], rowIndex) => {
        const sel = hidden.querySelector("select");
        if (!sel || previousState[rowIndex] === undefined) return;
        sel.value = String(previousState[rowIndex]);
        sel.dispatchEvent(new Event("change"));
        hidden.dispatchEvent(new CustomEvent("control-update", {
            detail: { value: previousState[rowIndex] }
        }));
    });
    drawMatrix(container);
}
