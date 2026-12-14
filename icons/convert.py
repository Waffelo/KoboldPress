#!/usr/bin/env python3
"""Turns koboldpress-launcher.svg into the adaptive icon layers. Run from the repository root.

Handles only what that file uses: paths, rects, circles, ellipses, groups, translate/scale/rotate,
clip paths and radial gradients. The monochrome layer keeps the shading as alpha (from luminance).
"""

import re
import xml.etree.ElementTree as ET

SVG = "{http://www.w3.org/2000/svg}"
OUT = "app/src/main/res/drawable/ic_launcher_{}.xml"
# The drawing was made for a larger safe area than Android's 66 dp of 108 dp.
SAFE_ZONE_SCALE = 0.85

root = ET.parse("icons/koboldpress-launcher.svg").getroot()
defs = root.find(SVG + "defs")
clips = {c.get("id"): c.find(SVG + "path").get("d") for c in defs.findall(SVG + "clipPath")}
gradients = {g.get("id"): g for g in defs.findall(SVG + "radialGradient")}


def num(value):
    return f"{round(value, 3):g}"


def path_of(e):
    tag = e.tag.removeprefix(SVG)
    a = lambda name: float(e.get(name, 0))
    if tag == "path":
        return e.get("d")
    if tag == "rect":
        x, y, w, h, r = a("x"), a("y"), a("width"), a("height"), a("rx")
        r = min(r, w / 2, h / 2)
        if not r:
            return f"M{num(x)} {num(y)}h{num(w)}v{num(h)}h{num(-w)}z"
        arc = lambda dx, dy: f"a{num(r)} {num(r)} 0 0 1 {num(dx)} {num(dy)}"
        return (
            f"M{num(x + r)} {num(y)}h{num(w - 2 * r)}{arc(r, r)}v{num(h - 2 * r)}{arc(-r, r)}"
            f"h{num(2 * r - w)}{arc(-r, -r)}v{num(2 * r - h)}{arc(r, -r)}z"
        )
    rx = a("r") or a("rx")
    ry = a("r") or a("ry")
    arc = f"a{num(rx)} {num(ry)} 0 1 0 "
    return f"M{num(a('cx') - rx)} {num(a('cy'))}{arc}{num(2 * rx)} 0{arc}{num(-2 * rx)} 0z"


def transform_groups(text):
    """One <group> per transform step, outermost first."""
    groups = []
    for name, args in re.findall(r"(\w+)\(([^)]*)\)", text or ""):
        v = [float(x) for x in args.split()]
        if name == "translate":
            groups.append({"translateX": v[0], "translateY": v[1]})
        elif name == "scale":
            groups.append({"scaleX": v[0], "scaleY": v[0]})
        elif name == "rotate":
            group = {"rotation": v[0]}
            if len(v) > 1:
                group |= {"pivotX": v[1], "pivotY": v[2]}
            groups.append(group)
        else:
            raise ValueError(name)
    return groups


def mono_alpha(color):
    r, g, b = (int(color[i : i + 2], 16) / 255 for i in (1, 3, 5))
    return 0.2 + 0.8 * min(1.0, 1.25 * (0.213 * r + 0.715 * g + 0.072 * b))


def gradient(e, indent):
    g = gradients[e.get("fill")[5:-1]]
    if e.tag == SVG + "rect":
        x, y, w = float(e.get("x", 0)), float(e.get("y", 0)), float(e.get("width"))
    else:
        r = float(e.get("r"))
        x, y, w = float(e.get("cx")) - r, float(e.get("cy")) - r, 2 * r
    stops = ""
    for stop in g.findall(SVG + "stop"):
        alpha = round(float(stop.get("stop-opacity", 1)) * 255)
        color = f"#{alpha:02X}{stop.get('stop-color')[1:]}"
        stops += f'{indent}            <item android:offset="{stop.get("offset")}" android:color="{color}" />\n'
    return (
        f'{indent}    <aapt:attr name="android:fillColor">\n'
        f'{indent}        <gradient android:type="radial" android:centerX="{num(x + w * float(g.get("cx")))}"'
        f' android:centerY="{num(y + w * float(g.get("cy")))}" android:gradientRadius="{num(w * float(g.get("r")))}">\n'
        f"{stops}{indent}        </gradient>\n{indent}    </aapt:attr>\n"
    )


def emit(e, mono, inherited, depth):
    indent = "    " * depth
    tag = e.tag.removeprefix(SVG)
    attrs = inherited | {k: v for k, v in e.attrib.items() if k in ("fill", "opacity")}
    opening = []
    for group in transform_groups(e.get("transform")):
        values = " ".join(f'android:{k}="{num(v)}"' for k, v in group.items())
        opening.append(f"<group {values}>")
    clip = re.match(r"url\(#(\w+)\)", e.get("clip-path", ""))
    if clip:
        opening.append(f'<group>\n{indent}{"    " * len(opening)}    <clip-path android:pathData="{clips[clip[1]]}" />')
    body = ""
    inner = depth + len(opening)
    if tag == "g":
        body = "".join(emit(child, mono, attrs, inner) for child in e)
    elif tag in ("path", "rect", "circle", "ellipse"):
        body = shape(e, mono, attrs, "    " * inner)
    else:
        return ""
    if not body:
        return ""
    start = "".join(f"{'    ' * (depth + i)}{line}\n" for i, line in enumerate(opening))
    end = "".join(f"{'    ' * (depth + i)}</group>\n" for i in reversed(range(len(opening))))
    return start + body + end


def shape(e, mono, attrs, indent):
    fill = attrs.get("fill", "#000000")
    opacity = float(attrs.get("opacity", 1))
    stroke = e.get("stroke")
    # Drop shadows would only smear a one-color silhouette.
    if mono and fill == "#0C0D1E":
        return ""
    lines = [f'android:pathData="{path_of(e)}"']
    nested = ""
    if fill.startswith("url("):
        nested = gradient(e, indent)
    elif fill != "none":
        lines.append(f'android:fillColor="{"#FFFFFF" if mono else fill}"')
        alpha = opacity * (mono_alpha(fill) if mono else 1)
        if alpha < 1:
            lines.append(f'android:fillAlpha="{num(alpha)}"')
    if stroke:
        lines.append(f'android:strokeColor="{"#FFFFFF" if mono else stroke}"')
        lines.append(f'android:strokeWidth="{e.get("stroke-width")}"')
        if e.get("stroke-linecap"):
            lines.append(f'android:strokeLineCap="{e.get("stroke-linecap")}"')
        if mono:
            lines.append(f'android:strokeAlpha="{num(mono_alpha(stroke))}"')
    open_tag = f"{indent}<path\n" + "\n".join(f"{indent}    {line}" for line in lines)
    return f"{open_tag}>\n{nested}{indent}</path>\n" if nested else f"{open_tag} />\n"


def write(layer, elements, scaled):
    mono = layer == "monochrome"
    depth = 2 if scaled else 1
    body = "".join(emit(e, mono, {}, depth) for e in elements)
    if scaled:
        body = (
            f'    <group android:pivotX="256" android:pivotY="256" android:scaleX="{SAFE_ZONE_SCALE}"'
            f' android:scaleY="{SAFE_ZONE_SCALE}">\n{body}    </group>\n'
        )
    aapt = '\n    xmlns:aapt="http://schemas.android.com/aapt"' if "aapt:" in body else ""
    with open(OUT.format(layer), "w") as out:
        out.write(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            "<!-- Generated by icons/convert.py from icons/koboldpress-launcher.svg. -->\n"
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"{aapt}\n'
            '    android:width="108dp"\n    android:height="108dp"\n'
            '    android:viewportWidth="512"\n    android:viewportHeight="512">\n'
            f"{body}</vector>\n"
        )


children = [e for e in root if e.tag not in (SVG + "title", SVG + "defs", SVG + "metadata")]
# The background is the full-bleed rect and the two glows; everything after them is the drawing.
write("background", children[:3], scaled=False)
write("foreground", children[3:], scaled=True)
write("monochrome", children[3:], scaled=True)
