#!/usr/bin/env python3
"""Checks that docs/design/tokens.json, the Compose theme (ui/theme/*.kt, themes.xml) and web/shared/tokens.css coincide."""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
THEME = ROOT / "android/app/src/main/kotlin/app/leggio/ui/theme"
TOKENS = json.loads((ROOT / "docs/design/tokens.json").read_text())
errors = []


def expect(what, got, want):
    if got != want:
        errors.append(f"{what}: got {got!r}, tokens.json says {want!r}")


def pas(s):
    return s[0].upper() + s[1:]


def kebab(s):
    return re.sub(r"([A-Z])", lambda m: "-" + m.group(1).lower(), s)


def kt_colors(text):
    return {n: "#" + h.upper() for n, h in re.findall(r"val (\w+) = Color\(0xFF([0-9A-Fa-f]{6})\)", text)}


def css_block(text, start):
    """Declarations of the first `{ ... }` after the marker `start`."""
    i = text.index("{", text.index(start))
    return dict(re.findall(r"--([\w-]+):\s*([^;]+);", text[i : text.index("}", i)]))


kt = kt_colors((THEME / "Color.kt").read_text())
css = (ROOT / "web/shared/tokens.css").read_text()
root = css_block(css, ":root")
# the dark block sits inside @media: read from its marker to the end
dark = dict(re.findall(r"--([\w-]+):\s*([^;]+);", css[css.index("prefers-color-scheme: dark") :]))

for mode, table in TOKENS["colors"].items():
    for name, hex_ in table.items():
        expect(f"Color.kt {pas(mode)}{pas(name)}", kt.get(pas(mode) + pas(name)), hex_.upper())
        expect(f"tokens.css {mode} --color-{kebab(name)}", (root if mode == "light" else dark).get("color-" + kebab(name), "").upper(), hex_.upper())
for mode, table in TOKENS["reader"].items():
    for name, hex_ in table.items():
        expect(f"Color.kt Reader{pas(mode)}{pas(name)}", kt.get(f"Reader{pas(mode)}{pas(name)}"), hex_.upper())
        expect(f"tokens.css --reader-{mode}-{name}", root.get(f"reader-{mode}-{name}", "").upper(), hex_.upper())
for h in TOKENS["highlights"]:
    expect(f"Color.kt Highlight{h['id']}", kt.get(f"Highlight{h['id']}{pas(h['name'])}"), h["color"].upper())
    expect(f"tokens.css --highlight-{h['id']}", root.get(f"highlight-{h['id']}", "").upper(), h["color"].upper())
for mode, v in TOKENS["highlightOpacity"].items():
    expect(f"tokens.css --highlight-opacity-{mode}", float(root.get(f"highlight-opacity-{mode}", "nan")), v)
for i, hex_ in enumerate(TOKENS["coverPlaceholders"], 1):
    expect(f"Color.kt CoverPlaceholder{i}", kt.get(f"CoverPlaceholder{i}"), hex_.upper())
    expect(f"tokens.css --cover-placeholder-{i}", root.get(f"cover-placeholder-{i}", "").upper(), hex_.upper())

type_kt = (THEME / "Type.kt").read_text()
weights = {"Normal": 400, "Medium": 500, "SemiBold": 600}
for role, t in TOKENS["typography"].items():
    m = re.search(rf"\b{role} =\s*TextStyle\((.*?)\n?\s*\),?\n", type_kt, re.S)
    if not m:
        errors.append(f"Type.kt: no style for {role}")
        continue
    body = m.group(1)
    font = re.search(r"fontFamily = (\w+)", body)
    expect(f"Type.kt {role} font", font and font.group(1), {"serif": "Literata", "sans": "Roboto"}[t["font"]])
    size = re.search(r"fontSize = (\d+)\.sp", body)
    expect(f"Type.kt {role} size", size and int(size.group(1)), t["size"])
    line = re.search(r"lineHeight = (\d+)\.sp", body)
    expect(f"Type.kt {role} lineHeight", line and int(line.group(1)), t["lineHeight"])
    weight = re.search(r"FontWeight\.(\w+)", body)
    expect(f"Type.kt {role} weight", weight and weights.get(weight.group(1)), t["weight"])
    k = kebab(role)
    expect(f"tokens.css {role} size", root.get(f"type-{k}-size"), f"{t['size']}px")
    expect(f"tokens.css {role} line", root.get(f"type-{k}-line"), f"{t['lineHeight']}px")
    expect(f"tokens.css {role} weight", root.get(f"type-{k}-weight"), str(t["weight"]))
    expect(f"tokens.css {role} font", root.get(f"type-{k}-font"), f"var(--font-{t['font']})")

shape_kt = (THEME / "Shape.kt").read_text()
for name, v in TOKENS["shapes"].items():
    m = re.search(rf"val {name} = RoundedCornerShape\((?:topStart = )?(\d+)\.dp", shape_kt)
    expect(f"Shape.kt {name}", m and int(m.group(1)), v)
    expect(f"tokens.css --radius-{kebab(name)}", root.get(f"radius-{kebab(name)}"), f"{v}px")
for group in ("spacing", "layout"):
    for name, v in TOKENS[group].items():
        m = re.search(rf"val {name} = (\d+)\.dp", shape_kt)
        expect(f"Shape.kt {name}", m and int(m.group(1)), v)
        prefix = "space" if group == "spacing" else "layout"
        expect(f"tokens.css --{prefix}-{kebab(name)}", root.get(f"{prefix}-{kebab(name)}"), f"{v}px")

res = ROOT / "android/app/src/main/res"
for folder, mode in (("values", "light"), ("values-night", "dark")):
    m = re.search(r'name="leggio_window">(#\w+)<', (res / folder / "themes.xml").read_text())
    expect(f"{folder}/themes.xml leggio_window", m and m.group(1).upper(), TOKENS["colors"][mode]["surface"].upper())

for font in ("Literata.woff2", "Roboto-400.woff2", "Roboto-500.woff2", "Roboto-600.woff2"):
    if not (ROOT / "web/shared/fonts" / font).is_file():
        errors.append(f"web/shared/fonts/{font} is missing")
for font in ("literata.ttf", "roboto_regular.ttf", "roboto_medium.ttf"):
    if not (res / "font" / font).is_file():
        errors.append(f"res/font/{font} is missing")

if errors:
    print("tokens.json, Compose theme and tokens.css differ:")
    print("\n".join("  " + e for e in errors))
    sys.exit(1)
print("tokens.json, Compose theme and tokens.css coincide")
