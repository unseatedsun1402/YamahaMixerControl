import json
import re
from pathlib import Path

import xlrd
from odf.opendocument import load
from odf.table import Table, TableRow, TableCell
from odf.teletype import extractText
from odf.style import TableCellProperties


ROOT = Path(__file__).resolve().parents[1]
DESKS = ROOT / "src" / "main" / "resources" / "MidiControl" / "desks"


def normalize_number(value):
    text = str(value).strip()
    if not text:
        return None
    try:
        number = float(text)
        return int(number) if number.is_integer() else number
    except ValueError:
        return None


def extract_xls_tables(path):
    workbook = xlrd.open_workbook(str(path))
    sheet = workbook.sheet_by_name("PRM TABLE")
    tables = extract_tables(
        [[str(sheet.cell_value(row, col)).strip() for col in range(sheet.ncols)]
         for row in range(sheet.nrows)]
    )

    formatted = xlrd.open_workbook(str(path), formatting_info=True)
    formatted_sheet = formatted.sheet_by_name("PRM TABLE")
    heading_rows = []
    for row in range(formatted_sheet.nrows):
        value = str(formatted_sheet.cell_value(row, 0)).strip()
        if value.startswith("PRM TABLE #"):
            heading_rows.append((row, value))

    for table_index, (start_row, heading) in enumerate(heading_rows):
        end_row = heading_rows[table_index + 1][0] if table_index + 1 < len(heading_rows) else formatted_sheet.nrows
        match = re.match(r"^PRM TABLE #(.*)$", heading)
        number = match.group(1).strip() if match else ""
        table = next((item for item in tables if item["number"] == number), None)
        if not table:
            continue

        red_values = set()
        for row in range(start_row, end_row):
            for col in range(1, formatted_sheet.ncols - 1):
                label_cell = formatted_sheet.cell(row, col)
                if col + 1 < formatted_sheet.ncols:
                    xf = formatted_sheet.cell_xf_index(row, col)
                    background = formatted.xf_list[xf].background
                    if background.fill_pattern and background.pattern_colour_index == 10:
                        value = normalize_number(str(formatted_sheet.cell_value(row, col - 1)).strip())
                        if value is not None:
                            red_values.add(value)

        for entry in table["entries"]:
            if entry["value"] in red_values:
                entry["name"] = "na"

    return tables


def ods_cell_text(cell):
    return extractText(cell).strip()


def ods_rows(sheet):
    rows = []
    for row in sheet.getElementsByType(TableRow):
        cells = []
        for cell in row.getElementsByType(TableCell):
            repeat = int(cell.getAttribute("numbercolumnsrepeated") or 1)
            text = ods_cell_text(cell)
            cells.extend([text] * repeat)
        rows.append(cells)
    return rows


def extract_ods_tables(path):
    document = load(str(path))
    prm = next(
        table for table in document.getElementsByType(Table)
        if table.getAttribute("name") == "PRM TABLE"
    )
    tables = extract_tables(ods_rows(prm))

    red_backgrounds = {"#ff0000", "#ff6666", "#cc0000", "#ffcc99"}
    red_styles = set()
    for style in document.automaticstyles.childNodes:
        properties = style.getElementsByType(TableCellProperties)
        if properties:
            background = str(properties[0].getAttribute("backgroundcolor") or "").lower()
            if background in red_backgrounds:
                red_styles.add(style.getAttribute("name"))

    if red_styles:
        current = None
        for row in prm.getElementsByType(TableRow):
            text = [ods_cell_text(cell) for cell in row.getElementsByType(TableCell)]
            heading = next((value for value in text if re.match(r"^PRM TABLE #", value)), None)
            if heading:
                match = re.match(r"^PRM TABLE #(.*)$", heading)
                number = match.group(1).strip() if match else ""
                current = next((table for table in tables if table["number"] == number), None)
                continue
            if not current:
                continue

            cells = row.getElementsByType(TableCell)
            for index, cell in enumerate(cells):
                if cell.getAttribute("stylename") not in red_styles:
                    continue
                value = normalize_number(extractText(cells[index - 1]).strip()) if index > 0 else None
                if value is not None:
                    for entry in current["entries"]:
                        if entry["value"] == value:
                            entry["name"] = "na"

    return tables


def extract_tables(rows):
    tables = []
    current = None

    for row in rows:
        values = [value.strip() if isinstance(value, str) else str(value).strip()
                  for value in row]
        heading = next((value for value in values if re.match(r"^PRM TABLE #", value)), None)
        if heading:
            if current:
                tables.append(current)
            match = re.match(r"^PRM TABLE #(.*)$", heading)
            number = match.group(1).strip() if match else ""
            name = ""
            for value in values:
                if value.startswith("[") and value.endswith("]"):
                    name = value[1:-1].strip()
                    break
            current = {"number": number, "name": name, "entries": []}
            continue

        if not current:
            continue
        if not values or values[0].lower() == "value":
            continue

        meaningful = [value for value in values if value]
        if not meaningful or meaningful[0].lower() == "value":
            continue

        for index in range(0, len(meaningful) - 1, 2):
            value = normalize_number(meaningful[index])
            label = meaningful[index + 1].strip()
            if value is not None and label:
                current["entries"].append({"value": value, "name": label})

    if current:
        tables.append(current)

    deduplicated = []
    for table in tables:
        unique = {}
        for entry in table["entries"]:
            unique[entry["value"]] = entry
        table["entries"] = list(unique.values())
        deduplicated.append(table)
    return deduplicated


def write_json(path, payload):
    path.write_text(json.dumps(payload, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def main():
    xls = Path(r"C:\Users\ethan\AppData\Local\Temp\01V96i MIDI Parameter Change List.xls")
    m7cl_xls = Path(r"C:\Users\ethan\Downloads\download_2025-10-22-13-34-07\m7cl_midiptcl350\ParamChangeList_V350_M7CL.xls")
    if not m7cl_xls.exists():
        m7cl_xls = Path(r"C:\Users\ethan\Downloads\download_2025-10-22_13-34-07\m7cl_midiptcl350\ParamChangeList_V350_M7CL.xls")
    ods = Path(r"C:\Users\ethan\Downloads\download_2025-10-22_13-34-07\m7cl_midiptcl350\ParamChangeList_V350_M7CL.ods")

    desks = [
        (DESKS / "yamaha_01v96i", extract_xls_tables(xls)),
        (DESKS / "yamaha_m7cl", extract_xls_tables(m7cl_xls) if m7cl_xls.exists() else extract_ods_tables(ods)),
    ]

    for desk, tables in desks:
        desk.mkdir(parents=True, exist_ok=True)
        write_json(desk / "prm_tables.json", {"tables": tables})


if __name__ == "__main__":
    main()
