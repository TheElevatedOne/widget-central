#!/usr/bin/env python3
"""Convert the (svgo-optimised) widget SVG icons into Android VectorDrawables.

Only the subset of SVG used by the original Kustom icon set is supported:
<path> elements, nested <g>, fill / style fill, and
matrix(a 0 0 d e f) / translate / scale transforms.

Usage: svg2vd.py <in.svg> <out.xml>
"""
import re
import sys
import xml.etree.ElementTree as ET

NS = "{http://www.w3.org/2000/svg}"


def parse_color(value, inherited):
    if value is None:
        return inherited
    value = value.strip().lower()
    if value in ("none", "transparent"):
        return None
    if value == "currentcolor":
        return "#FFFFFFFF"
    if re.fullmatch(r"#[0-9a-f]{3}", value):
        value = "#" + "".join(c * 2 for c in value[1:])
    if re.fullmatch(r"#[0-9a-f]{6}", value):
        return "#FF" + value[1:].upper()
    raise ValueError("unsupported colour " + value)


def fill_of(el, inherited):
    style = dict(
        kv.split(":", 1) for kv in el.get("style", "").split(";") if ":" in kv
    )
    value = style.get("fill", el.get("fill"))
    if value is None:
        return inherited
    return parse_color(value, inherited) if value.strip().lower() != "none" else None


def group_attrs(transform):
    if not transform:
        return None
    m = re.fullmatch(r"\s*(\w+)\(([^)]*)\)\s*", transform)
    if not m:
        raise ValueError("unsupported transform " + transform)
    kind, args = m.group(1), [float(x) for x in re.split(r"[\s,]+", m.group(2).strip())]
    if kind == "matrix":
        a, b, c, d, e, f = args
        if b or c:
            raise ValueError("rotation/skew matrix unsupported: " + transform)
        return dict(scaleX=a, scaleY=d, translateX=e, translateY=f)
    if kind == "translate":
        return dict(translateX=args[0], translateY=args[1] if len(args) > 1 else 0)
    if kind == "scale":
        return dict(scaleX=args[0], scaleY=args[1] if len(args) > 1 else args[0])
    raise ValueError("unsupported transform " + transform)


def emit(el, fill, out, indent):
    pad = "    " * indent
    attrs = group_attrs(el.get("transform"))
    if attrs:
        out.append(pad + "<group " + " ".join(
            'android:%s="%g"' % (k, v) for k, v in attrs.items()) + ">")
        indent += 1
        pad = "    " * indent
    tag = el.tag.replace(NS, "")
    if tag == "path":
        if fill is not None and el.get("d"):
            out.append(pad + '<path android:fillColor="%s" android:pathData="%s"/>' % (fill, el.get("d")))
    elif tag in ("g", "svg"):
        for child in el:
            emit(child, fill_of(child, fill), out, indent)
    elif tag not in ("defs", "title", "desc", "metadata"):
        raise ValueError("unsupported element " + tag)
    if attrs:
        out.append("    " * (indent - 1) + "</group>")


def main(src, dst):
    root = ET.parse(src).getroot()
    x, y, w, h = (float(v) for v in root.get("viewBox").split())
    out = []
    body_indent = 1
    if x or y:
        out.append('    <group android:translateX="%g" android:translateY="%g">' % (0.0 - x, 0.0 - y))
        body_indent = 2
    for child in root:
        emit(child, fill_of(child, fill_of(root, "#FF000000")), out, body_indent)
    if x or y:
        out.append("    </group>")
    if not any("<path" in line for line in out):
        raise ValueError("no visible paths in " + src)
    with open(dst, "w") as fh:
        fh.write('<?xml version="1.0" encoding="utf-8"?>\n')
        fh.write('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n')
        fh.write('    android:width="24dp"\n    android:height="24dp"\n')
        fh.write('    android:viewportWidth="%g"\n    android:viewportHeight="%g">\n' % (w, h))
        fh.write("\n".join(out) + "\n</vector>\n")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
