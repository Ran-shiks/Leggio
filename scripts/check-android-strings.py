#!/usr/bin/env python3
"""Every Android text exists in English and in Italian (US-5.06).

Compares android/app/src/main/res/values/strings*.xml with values-it/strings*.xml:
- names of <string> and <plurals> (translatable="false" is skipped);
- plural quantities Italian needs (one, other) when English has them;
- format placeholders (%1$s, %d, ...) must match.
Lists every problem and exits 1 when there is one.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "android/app/src/main/res"
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[sdf]")


def load(folder: Path) -> dict:
    out = {}
    for file in sorted(folder.glob("strings*.xml")):
        for node in ET.parse(file).getroot():
            if node.get("translatable") == "false":
                continue
            name = node.get("name")
            if node.tag == "string":
                out[name] = {"": "".join(node.itertext()).strip()}
            elif node.tag == "plurals":
                out[name] = {i.get("quantity"): "".join(i.itertext()).strip() for i in node.findall("item")}
    return out


def placeholders(text: str) -> list:
    return sorted(PLACEHOLDER.findall(text))


def main() -> int:
    en, it = load(RES / "values"), load(RES / "values-it")
    problems = []
    for name, forms in en.items():
        if name not in it:
            problems.append(f"missing in Italian: {name}")
            continue
        for quantity, text in forms.items():
            other = it[name].get(quantity)
            if quantity and other is None and quantity in ("one", "other"):
                problems.append(f"missing plural '{quantity}' in Italian: {name}")
            elif other is not None and not other:
                problems.append(f"empty in Italian: {name}")
            elif other is not None and placeholders(text) != placeholders(other):
                problems.append(f"placeholders differ: {name} ({quantity or 'string'})")
    for name in it:
        if name not in en:
            problems.append(f"missing in English: {name}")
    for line in problems:
        print(line)
    print(f"android strings: {len(en)} English names, {len(it)} Italian names, {len(problems)} problems")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
