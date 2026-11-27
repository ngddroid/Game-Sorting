#!/usr/bin/env python3
"""Lumo Sort icon generator.

One art description -> SVG master (branding/icon.svg) + Android VectorDrawables
(adaptive background / foreground / monochrome and the Android 12+ splash icon).

Coordinates use the 108x108 adaptive-icon grid. The important foreground content
sits inside the central 66dp safe circle (center 54,54, r=33).

Run:  python3 branding/make_icon.py
"""
import math
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DRAWABLE = os.path.join(ROOT, "app", "src", "main", "res", "drawable")
BRANDING = os.path.join(ROOT, "branding")


def f(v):
    s = ("%.2f" % v).rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


# ---------------------------------------------------------------- path helpers
def circle(cx, cy, r):
    return (f"M{f(cx - r)},{f(cy)} A{f(r)},{f(r)} 0 1,0 {f(cx + r)},{f(cy)} "
            f"A{f(r)},{f(r)} 0 1,0 {f(cx - r)},{f(cy)} Z")


def ellipse(cx, cy, rx, ry):
    return (f"M{f(cx - rx)},{f(cy)} A{f(rx)},{f(ry)} 0 1,0 {f(cx + rx)},{f(cy)} "
            f"A{f(rx)},{f(ry)} 0 1,0 {f(cx - rx)},{f(cy)} Z")


def rrect(x, y, w, h, r):
    return (f"M{f(x + r)},{f(y)} L{f(x + w - r)},{f(y)} A{f(r)},{f(r)} 0 0,1 {f(x + w)},{f(y + r)} "
            f"L{f(x + w)},{f(y + h - r)} A{f(r)},{f(r)} 0 0,1 {f(x + w - r)},{f(y + h)} "
            f"L{f(x + r)},{f(y + h)} A{f(r)},{f(r)} 0 0,1 {f(x)},{f(y + h - r)} "
            f"L{f(x)},{f(y + r)} A{f(r)},{f(r)} 0 0,1 {f(x + r)},{f(y)} Z")


def sparkle(cx, cy, s, k=0.2):
    q = s * k
    return (f"M{f(cx)},{f(cy - s)} Q{f(cx + q)},{f(cy - q)} {f(cx + s)},{f(cy)} "
            f"Q{f(cx + q)},{f(cy + q)} {f(cx)},{f(cy + s)} "
            f"Q{f(cx - q)},{f(cy + q)} {f(cx - s)},{f(cy)} "
            f"Q{f(cx - q)},{f(cy - q)} {f(cx)},{f(cy - s)} Z")


# ---------------------------------------------------------------- paint helpers
def lin(x1, y1, x2, y2, stops):
    return {"type": "linear", "x1": x1, "y1": y1, "x2": x2, "y2": y2, "stops": stops}


def rad(cx, cy, r, stops):
    return {"type": "radial", "cx": cx, "cy": cy, "r": r, "stops": stops}


def P(d, fill=None, stroke=None, sw=0, alpha=1.0, cap=None, evenodd=False):
    return {"kind": "path", "d": d, "fill": fill, "stroke": stroke, "sw": sw,
            "alpha": alpha, "cap": cap, "evenodd": evenodd}


def G(children, rot=0.0, px=0.0, py=0.0, sx=1.0, sy=1.0, tx=0.0, ty=0.0):
    return {"kind": "group", "children": children, "rot": rot, "px": px, "py": py,
            "sx": sx, "sy": sy, "tx": tx, "ty": ty}


def argb(color, a=1.0):
    """'#RRGGBB' + alpha -> '#AARRGGBB'."""
    c = color.lstrip("#")
    return "#%02X%s" % (int(round(max(0.0, min(1.0, a)) * 255)), c.upper())


# ---------------------------------------------------------------- the art
VIOLET_DEEP = "#1B0B3B"
VIOLET = "#2A1458"
MAGENTA = "#B3368C"
GOLD = "#FFC23D"
TEAL = "#2EC4B6"
PURPLE = "#8E5CFF"
CORAL = "#FF6B6B"
SKY = "#4CC9F0"

TILT = 18.0          # flask tilt, degrees clockwise
PIV = (54.0, 54.0)   # pivot (icon centre)


def rot_pt(x, y, deg=TILT, piv=PIV):
    a = math.radians(deg)
    dx, dy = x - piv[0], y - piv[1]
    return (piv[0] + dx * math.cos(a) - dy * math.sin(a),
            piv[1] + dx * math.sin(a) + dy * math.cos(a))


LUMO = rot_pt(54.0, 31.0)   # Lumo hovers just above the flask mouth


def background_layer():
    stars = [(14, 18, .55), (24, 9, .35), (90, 14, .6), (99, 30, .35), (8, 44, .4),
             (101, 58, .45), (12, 80, .5), (22, 98, .35), (88, 96, .5), (97, 84, .35),
             (40, 6, .3), (70, 102, .3), (60, 8, .25)]
    out = [
        P("M0,0 L108,0 L108,108 L0,108 Z",
          fill=rad(54, 40, 78, [(0.0, MAGENTA, 1.0), (0.38, "#6A2290", 1.0),
                                (0.72, VIOLET, 1.0), (1.0, VIOLET_DEEP, 1.0)])),
        # soft aurora band
        P("M0,70 C25,58 45,80 70,66 C85,58 98,62 108,56 L108,108 L0,108 Z",
          fill=lin(0, 56, 0, 108, [(0.0, SKY, 0.0), (0.35, SKY, 0.07), (1.0, VIOLET_DEEP, 0.0)])),
    ]
    for (x, y, a) in stars:
        out.append(P(circle(x, y, 0.7 if a < .5 else 0.95), fill=argb("#FFFFFF", a)))
    return out


def flask_children(mono=False):
    """Upright flask drawn around x=54; the caller rotates it."""
    cx = 54.0
    ox0, ox1 = 45.0, 63.0          # outer glass
    ix0, ix1 = 47.0, 61.0          # inner liquid
    top, bot_c = 44.0, 76.0        # straight part ends at y=76, bottom radius 9 / 7
    outer = (f"M{f(ox0)},{f(top)} L{f(ox1)},{f(top)} L{f(ox1)},{f(bot_c)} "
             f"A9,9 0 0,1 {f(ox0)},{f(bot_c)} Z")
    layers = [  # bottom -> top
        (PURPLE, "#B08CFF", "#6A3BD9", 83.0, 75.0),
        (TEAL, "#6FE3D8", "#1C9488", 75.0, 67.0),
        (GOLD, "#FFE08A", "#E59A12", 67.0, 59.0),
        (CORAL, "#FFA3A3", "#E0474F", 59.0, 51.0),
    ]
    kids = []
    if mono:
        gap = 0.9
        for i, (_, _, _, yb, yt) in enumerate(layers):
            if i == 0:
                d = (f"M{f(ix0)},{f(yt)} L{f(ix1)},{f(yt)} L{f(ix1)},{f(bot_c)} "
                     f"A7,7 0 0,1 {f(ix0)},{f(bot_c)} Z")
            else:
                d = rrect(ix0, yt, ix1 - ix0, (yb - yt) - gap, 0.6)
            kids.append(P(d, fill="#FFFFFFFF", alpha=1.0 if i % 2 == 0 else 0.72))
        kids.append(P(outer, fill=None, stroke="#FFFFFFFF", sw=1.9))
        kids.append(P(rrect(43, 40.5, 22, 5, 2.5), fill="#FFFFFFFF"))
        return kids

    # glass body tint
    kids.append(P(outer, fill=argb("#FFFFFF", 0.14)))
    for i, (base, light, dark, yb, yt) in enumerate(layers):
        if i == 0:
            d = (f"M{f(ix0)},{f(yt)} L{f(ix1)},{f(yt)} L{f(ix1)},{f(bot_c)} "
                 f"A7,7 0 0,1 {f(ix0)},{f(bot_c)} Z")
        else:
            d = f"M{f(ix0)},{f(yt)} L{f(ix1)},{f(yt)} L{f(ix1)},{f(yb)} L{f(ix0)},{f(yb)} Z"
        kids.append(P(d, fill=lin(ix0, 0, ix1, 0, [(0.0, light, 1.0), (0.35, base, 1.0), (1.0, dark, 1.0)])))
        # thin bright band on each layer top (liquid surface feel)
        kids.append(P(f"M{f(ix0)},{f(yt)} L{f(ix1)},{f(yt)} L{f(ix1)},{f(yt + 1.1)} L{f(ix0)},{f(yt + 1.1)} Z",
                      fill=argb(light, 0.75)))
    # meniscus on the top layer
    kids.append(P(ellipse(cx, 51.0, 7.0, 1.5), fill=argb("#FFC0B8", 0.95)))
    # glass outline + rim
    kids.append(P(outer, fill=None, stroke=argb("#FFFFFF", 0.95), sw=1.8))
    kids.append(P(rrect(43, 40.5, 22, 5, 2.5),
                  fill=lin(43, 0, 65, 0, [(0.0, "#FFFFFF", 1.0), (0.6, "#E9E0FF", 1.0), (1.0, "#BFA8FF", 1.0)])))
    # highlights
    kids.append(P(rrect(48.0, 47.0, 2.2, 27.0, 1.1), fill=argb("#FFFFFF", 0.62)))
    kids.append(P(rrect(58.4, 48.0, 1.2, 10.0, 0.6), fill=argb("#FFFFFF", 0.35)))
    kids.append(P(circle(50.0, 79.0, 1.0), fill=argb("#FFFFFF", 0.55)))
    return kids


def lumo_children(L, mono=False):
    x, y = L
    r = 8.0
    kids = []
    if mono:
        # wings (lighter), body with eyes cut out
        kids.append(G([P(ellipse(x - 7.2, y - 5.0, 4.6, 2.9), fill="#FFFFFFFF", alpha=0.6)],
                      rot=-28, px=x - 7.2, py=y - 5.0))
        kids.append(G([P(ellipse(x + 7.2, y - 5.0, 4.6, 2.9), fill="#FFFFFFFF", alpha=0.6)],
                      rot=28, px=x + 7.2, py=y - 5.0))
        body = circle(x, y, r) + " " + ellipse(x - 2.8, y + 0.4, 1.6, 2.3) + " " + ellipse(x + 2.8, y + 0.4, 1.6, 2.3)
        kids.append(P(body, fill="#FFFFFFFF", evenodd=True))
        kids.append(P(f"M{f(x - 2.4)},{f(y - 7.4)} Q{f(x - 3.6)},{f(y - 11.2)} {f(x - 5.6)},{f(y - 12.4)}",
                      stroke="#FFFFFFFF", sw=1.1, cap="round"))
        kids.append(P(f"M{f(x + 2.4)},{f(y - 7.4)} Q{f(x + 3.6)},{f(y - 11.2)} {f(x + 5.6)},{f(y - 12.4)}",
                      stroke="#FFFFFFFF", sw=1.1, cap="round"))
        kids.append(P(circle(x - 5.8, y - 12.6, 1.3), fill="#FFFFFFFF"))
        kids.append(P(circle(x + 5.8, y - 12.6, 1.3), fill="#FFFFFFFF"))
        return kids

    # outer glow
    kids.append(P(circle(x, y, 17.5), fill=rad(x, y, 17.5, [(0.0, "#FFF3B0", 0.95), (0.42, GOLD, 0.42), (1.0, GOLD, 0.0)])))
    # wings
    for side in (-1, 1):
        wx, wy = x + side * 7.2, y - 5.0
        kids.append(G([
            P(ellipse(wx, wy, 4.8, 3.0), fill=rad(wx - side * 1.5, wy - 0.8, 5.5,
                                                 [(0.0, "#FFFFFF", 0.95), (0.55, "#BDF4FF", 0.8), (1.0, SKY, 0.55)])),
            P(ellipse(wx, wy, 4.8, 3.0), stroke=argb("#FFFFFF", 0.85), sw=0.5),
        ], rot=side * 28, px=wx, py=wy))
    # antennae
    for side in (-1, 1):
        kids.append(P(f"M{f(x + side * 2.4)},{f(y - 7.4)} Q{f(x + side * 3.6)},{f(y - 11.2)} {f(x + side * 5.6)},{f(y - 12.4)}",
                      stroke="#6A3B12", sw=0.9, cap="round"))
        tx, ty = x + side * 5.8, y - 12.6
        kids.append(P(circle(tx, ty, 2.6), fill=rad(tx, ty, 2.6, [(0.0, "#FFFBE0", 1.0), (0.5, GOLD, 0.6), (1.0, GOLD, 0.0)])))
        kids.append(P(circle(tx, ty, 1.05), fill="#FFFFF6E0"))
    # body
    kids.append(P(circle(x, y, r), fill=rad(x - 2.6, y - 3.0, 11.5,
                                           [(0.0, "#FFFFF0", 1.0), (0.38, "#FFF3B0", 1.0), (0.75, "#FFD45C", 1.0), (1.0, "#F2A21E", 1.0)])))
    kids.append(P(circle(x, y, r), stroke=argb("#FFFFFF", 0.7), sw=0.45))
    # cheeks
    kids.append(P(ellipse(x - 5.0, y + 3.1, 1.7, 1.0), fill=argb("#FF7A8A", 0.55)))
    kids.append(P(ellipse(x + 5.0, y + 3.1, 1.7, 1.0), fill=argb("#FF7A8A", 0.55)))
    # eyes
    for side in (-1, 1):
        ex, ey = x + side * 2.8, y + 0.2
        kids.append(P(ellipse(ex, ey, 1.65, 2.35), fill="#FF2A1458"))
        kids.append(P(circle(ex + 0.55, ey - 0.95, 0.68), fill="#FFFFFFFF"))
        kids.append(P(circle(ex - 0.5, ey + 1.0, 0.3), fill=argb("#FFFFFF", 0.8)))
    # smile
    kids.append(P(f"M{f(x - 1.3)},{f(y + 3.4)} Q{f(x)},{f(y + 4.6)} {f(x + 1.3)},{f(y + 3.4)}",
                  stroke="#FF2A1458", sw=0.6, cap="round"))
    return kids


def foreground_layer(mono=False):
    kids = []
    if not mono:
        # soft halo behind the flask
        kids.append(P(circle(54, 57, 31), fill=rad(54, 57, 31, [(0.0, "#FFFFFF", 0.18), (0.6, "#FFFFFF", 0.06), (1.0, "#FFFFFF", 0.0)])))
        # glowing motes rising from the flask mouth towards Lumo
        for (pt, mr, c, a) in [(rot_pt(50.5, 37.0), 0.95, "#FFF3B0", 0.95),
                               (rot_pt(57.5, 35.5), 0.7, "#BDF4FF", 0.9),
                               (rot_pt(47.0, 31.5), 0.6, "#FFFFFF", 0.85),
                               (rot_pt(60.5, 29.5), 0.5, "#FFF3B0", 0.8)]:
            x0, y0 = pt
            kids.append(P(circle(x0, y0, mr * 2.4), fill=rad(x0, y0, mr * 2.4, [(0.0, c, a * 0.6), (1.0, c, 0.0)])))
            kids.append(P(circle(x0, y0, mr), fill=argb(c, a)))
    kids.append(G(flask_children(mono), rot=TILT, px=PIV[0], py=PIV[1]))
    kids.extend(lumo_children(LUMO, mono))
    # sparkles
    sp = [(31.5, 39.0, 4.2, "#FFFFFF"), (79.0, 66.0, 3.4, "#FFF3B0"), (33.0, 72.0, 2.6, "#BDF4FF"),
          (76.5, 48.5, 2.0, "#FFFFFF")]
    for (x, y, s, c) in sp:
        kids.append(P(sparkle(x, y, s), fill="#FFFFFFFF" if mono else argb(c, 0.95)))
    return [G(kids, sx=0.95, sy=0.95, px=54, py=54)]


# ---------------------------------------------------------------- SVG writer
class SvgWriter:
    def __init__(self):
        self.defs = []
        self.n = 0

    def paint(self, p):
        if p is None:
            return "none", 1.0
        if isinstance(p, str):
            c = p.lstrip("#")
            if len(c) == 8:
                return "#" + c[2:], int(c[:2], 16) / 255.0
            return "#" + c, 1.0
        self.n += 1
        gid = "g%d" % self.n
        stops = "".join(
            f'<stop offset="{f(o)}" stop-color="{c}" stop-opacity="{f(a)}"/>' for (o, c, a) in p["stops"])
        if p["type"] == "linear":
            self.defs.append(f'<linearGradient id="{gid}" gradientUnits="userSpaceOnUse" x1="{f(p["x1"])}" '
                             f'y1="{f(p["y1"])}" x2="{f(p["x2"])}" y2="{f(p["y2"])}">{stops}</linearGradient>')
        else:
            self.defs.append(f'<radialGradient id="{gid}" gradientUnits="userSpaceOnUse" cx="{f(p["cx"])}" '
                             f'cy="{f(p["cy"])}" r="{f(p["r"])}">{stops}</radialGradient>')
        return f"url(#{gid})", 1.0

    def node(self, n, ind="  "):
        if n["kind"] == "group":
            tr = []
            if n["tx"] or n["ty"]:
                tr.append(f'translate({f(n["tx"])} {f(n["ty"])})')
            if n["rot"]:
                tr.append(f'rotate({f(n["rot"])} {f(n["px"])} {f(n["py"])})')
            if n["sx"] != 1 or n["sy"] != 1:
                tr.append(f'scale({f(n["sx"])} {f(n["sy"])})')
            body = "\n".join(self.node(c, ind + "  ") for c in n["children"])
            return f'{ind}<g transform="{" ".join(tr)}">\n{body}\n{ind}</g>'
        fill, fa = self.paint(n["fill"])
        stroke, sa = self.paint(n["stroke"])
        attrs = [f'd="{n["d"]}"', f'fill="{fill}"']
        if fill != "none" and fa * n["alpha"] < 0.999:
            attrs.append(f'fill-opacity="{f(fa * n["alpha"])}"')
        if n["evenodd"]:
            attrs.append('fill-rule="evenodd"')
        if stroke != "none":
            attrs += [f'stroke="{stroke}"', f'stroke-width="{f(n["sw"])}"']
            if sa * n["alpha"] < 0.999:
                attrs.append(f'stroke-opacity="{f(sa * n["alpha"])}"')
            if n["cap"]:
                attrs.append(f'stroke-linecap="{n["cap"]}"')
        return f'{ind}<path {" ".join(attrs)}/>'

    def document(self, nodes, size=1024, vb=108):
        body = "\n".join(self.node(n) for n in nodes)
        defs = "\n    ".join(self.defs)
        return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 {vb} {vb}">\n'
                f'  <defs>\n    {defs}\n  </defs>\n{body}\n</svg>\n')


# ---------------------------------------------------------------- VectorDrawable writer
def vd_gradient(p, attr):
    items = "\n".join(f'                    <item android:offset="{f(o)}" android:color="{argb(c, a)}" />'
                      for (o, c, a) in p["stops"])
    if p["type"] == "linear":
        g = (f'android:type="linear" android:startX="{f(p["x1"])}" android:startY="{f(p["y1"])}" '
             f'android:endX="{f(p["x2"])}" android:endY="{f(p["y2"])}"')
    else:
        g = (f'android:type="radial" android:centerX="{f(p["cx"])}" android:centerY="{f(p["cy"])}" '
             f'android:gradientRadius="{f(p["r"])}"')
    return (f'            <aapt:attr name="{attr}">\n'
            f'                <gradient {g}>\n{items}\n                </gradient>\n'
            f'            </aapt:attr>\n')


def vd_node(n, ind="    "):
    if n["kind"] == "group":
        a = []
        if n["rot"]:
            a.append(f'android:rotation="{f(n["rot"])}"')
        if n["px"] or n["py"]:
            a += [f'android:pivotX="{f(n["px"])}"', f'android:pivotY="{f(n["py"])}"']
        if n["sx"] != 1 or n["sy"] != 1:
            a += [f'android:scaleX="{f(n["sx"])}"', f'android:scaleY="{f(n["sy"])}"']
        if n["tx"] or n["ty"]:
            a += [f'android:translateX="{f(n["tx"])}"', f'android:translateY="{f(n["ty"])}"']
        body = "".join(vd_node(c, ind + "    ") for c in n["children"])
        return f'{ind}<group {" ".join(a)}>\n{body}{ind}</group>\n'
    attrs = [f'android:pathData="{n["d"]}"']
    inner = ""
    fill, stroke = n["fill"], n["stroke"]
    if fill is None:
        attrs.append('android:fillColor="#00000000"')
    elif isinstance(fill, str):
        attrs.append(f'android:fillColor="{fill}"')
    else:
        inner += vd_gradient(fill, "android:fillColor")
    if n["alpha"] < 0.999:
        attrs.append(f'android:fillAlpha="{f(n["alpha"])}"')
        if stroke is not None:
            attrs.append(f'android:strokeAlpha="{f(n["alpha"])}"')
    if stroke is not None:
        attrs.append(f'android:strokeWidth="{f(n["sw"])}"')
        if isinstance(stroke, str):
            attrs.append(f'android:strokeColor="{stroke}"')
        else:
            inner += vd_gradient(stroke, "android:strokeColor")
        if n["cap"]:
            attrs.append(f'android:strokeLineCap="{n["cap"]}"')
    if n["evenodd"]:
        attrs.append('android:fillType="evenOdd"')
    sep = f"\n{ind}    "
    if inner:
        inner = "".join(ind + line[8:] + "\n" if line.startswith("        ") else line + "\n"
                        for line in inner.rstrip("\n").split("\n"))
        return f'{ind}<path{sep}{sep.join(attrs)}>\n{inner}{ind}</path>\n'
    return f'{ind}<path{sep}{sep.join(attrs)} />\n'


def vd_document(nodes, size_dp=108, vp=108, comment=""):
    body = "".join(vd_node(n) for n in nodes)
    c = f"<!-- {comment} -->\n" if comment else ""
    return ('<?xml version="1.0" encoding="utf-8"?>\n' + c +
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    xmlns:aapt="http://schemas.android.com/aapt"\n'
            f'    android:width="{size_dp}dp"\n    android:height="{size_dp}dp"\n'
            f'    android:viewportWidth="{vp}"\n    android:viewportHeight="{vp}">\n' + body + '</vector>\n')


def write(path, text):
    with open(path, "w") as fh:
        fh.write(text)
    print("wrote", os.path.relpath(path, ROOT))


def main():
    bg, fg = background_layer(), foreground_layer()
    # SVG master (full icon) and a foreground-only SVG (used for the store/feature art)
    write(os.path.join(BRANDING, "icon.svg"), SvgWriter().document(bg + fg))
    write(os.path.join(BRANDING, "icon_foreground.svg"), SvgWriter().document(fg))
    gen = "Generated by branding/make_icon.py - edit the script, not this file."
    write(os.path.join(DRAWABLE, "ic_launcher_background.xml"), vd_document(bg, comment=gen))
    write(os.path.join(DRAWABLE, "ic_launcher_foreground.xml"), vd_document(fg, comment=gen))
    write(os.path.join(DRAWABLE, "ic_launcher_monochrome.xml"), vd_document(foreground_layer(mono=True), comment=gen))
    # Splash: 288dp canvas, art scaled so the 66dp safe circle (+glow) fits the central 192dp circle
    s = 2.3
    splash = [G(fg, sx=s, sy=s, tx=144 - 54 * s, ty=144 - 54 * s)]
    write(os.path.join(DRAWABLE, "ic_splash.xml"), vd_document(splash, size_dp=288, vp=288, comment=gen))


if __name__ == "__main__":
    main()
