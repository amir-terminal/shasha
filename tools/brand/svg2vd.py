#!/usr/bin/env python3
"""Convert the Shasha brand SVGs (assets/brand/) to Android vector drawables.

Exact geometric mapping, no redrawing: rect (with rx) and circle become path data,
`translate(x y) scale(s)` groups become <group> transforms, fill-opacity becomes fillAlpha.
Supports only what the brand files use. Masks are rejected (mono-white mark: done later).

Usage: python3 tools/brand/svg2vd.py <in.svg> <out.xml> [--width-dp N] [--height-dp N]
"""
import re
import sys
import xml.etree.ElementTree as ET

NS = "{http://www.w3.org/2000/svg}"


def num(v):
    f = float(v)
    return str(int(f)) if f == int(f) else repr(f)


def rect_path(e):
    x, y = float(e.get("x", 0)), float(e.get("y", 0))
    w, h = float(e.get("width")), float(e.get("height"))
    rx = float(e.get("rx", e.get("ry", 0)))
    rx = min(rx, w / 2, h / 2)
    if rx == 0:
        return f"M{num(x)},{num(y)}h{num(w)}v{num(h)}h{num(-w)}z"
    return (
        f"M{num(x + rx)},{num(y)}h{num(w - 2 * rx)}"
        f"a{num(rx)},{num(rx)} 0 0 1 {num(rx)},{num(rx)}v{num(h - 2 * rx)}"
        f"a{num(rx)},{num(rx)} 0 0 1 {num(-rx)},{num(rx)}h{num(-(w - 2 * rx))}"
        f"a{num(rx)},{num(rx)} 0 0 1 {num(-rx)},{num(-rx)}v{num(-(h - 2 * rx))}"
        f"a{num(rx)},{num(rx)} 0 0 1 {num(rx)},{num(-rx)}z"
    )


def circle_path(e):
    cx, cy, r = float(e.get("cx")), float(e.get("cy")), float(e.get("r"))
    return f"M{num(cx - r)},{num(cy)}a{num(r)},{num(r)} 0 1 0 {num(2 * r)},0a{num(r)},{num(r)} 0 1 0 {num(-2 * r)},0z"


def color(c):
    c = c.strip()
    if re.fullmatch(r"#[0-9a-fA-F]{6}", c):
        return "#FF" + c[1:].upper()
    if re.fullmatch(r"#[0-9a-fA-F]{3}", c):
        return "#FF" + "".join(ch * 2 for ch in c[1:]).upper()
    raise ValueError(f"unsupported colour {c}")


def shape(e, indent):
    tag = e.tag.replace(NS, "")
    if tag == "rect":
        d = rect_path(e)
    elif tag == "circle":
        d = circle_path(e)
    elif tag == "path":
        d = e.get("d")
    else:
        raise ValueError(f"unsupported element {tag}")
    attrs = [f'android:pathData="{d}"']
    if e.get("fill") and e.get("fill") != "none":
        attrs.append(f'android:fillColor="{color(e.get("fill"))}"')
        if e.get("fill-opacity"):
            attrs.append(f'android:fillAlpha="{e.get("fill-opacity")}"')
    if e.get("stroke"):
        attrs.append(f'android:strokeColor="{color(e.get("stroke"))}"')
        attrs.append(f'android:strokeWidth="{e.get("stroke-width", "1")}"')
    pad = " " * indent
    return f"{pad}<path\n" + "".join(f"{pad}    {a}\n" for a in attrs[:-1]) + f"{pad}    {attrs[-1]} />\n"


def group(e, indent):
    t = e.get("transform", "")
    attrs = []
    m = re.search(r"translate\(\s*([-\d.]+)[ ,]+([-\d.]+)\s*\)", t)
    if m:
        attrs += [f'android:translateX="{m[1]}"', f'android:translateY="{m[2]}"']
    m = re.search(r"scale\(\s*([-\d.]+)(?:[ ,]+([-\d.]+))?\s*\)", t)
    if m:
        attrs += [f'android:scaleX="{m[1]}"', f'android:scaleY="{m[2] or m[1]}"']
    if re.sub(r"(translate|scale)\([^)]*\)", "", t).strip():
        raise ValueError(f"unsupported transform {t}")
    pad = " " * indent
    out = f"{pad}<group " + " ".join(attrs) + ">\n"
    out += children(e, indent + 4)
    return out + f"{pad}</group>\n"


def children(parent, indent):
    out = ""
    for c in parent:
        tag = c.tag.replace(NS, "")
        if tag == "g":
            if c.get("mask"):
                raise ValueError("masks are not supported")
            out += group(c, indent)
        elif tag in ("mask", "defs"):
            raise ValueError("masks are not supported")
        else:
            out += shape(c, indent)
    return out


def main():
    args = sys.argv[1:]
    src, dst = args[0], args[1]
    root = ET.parse(src).getroot()
    _, _, vw, vh = root.get("viewBox").split()
    wdp = args[args.index("--width-dp") + 1] if "--width-dp" in args else num(vw)
    hdp = args[args.index("--height-dp") + 1] if "--height-dp" in args else num(vh)
    body = children(root, 4)
    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        f"<!-- Generated from {src} by tools/brand/svg2vd.py. Do not edit by hand. -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    android:width="{wdp}dp"\n    android:height="{hdp}dp"\n'
        f'    android:viewportWidth="{num(vw)}"\n    android:viewportHeight="{num(vh)}">\n'
        f"{body}</vector>\n"
    )
    with open(dst, "w", encoding="utf-8") as f:
        f.write(xml)


if __name__ == "__main__":
    main()
