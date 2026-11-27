#!/usr/bin/env python3
"""Renders the Play Store feature graphic (1024x500) -> store/feature_graphic_1024x500.png

Art is built as SVG (rendered with macOS Quick Look `qlmanage`), the logotype is drawn
with Pillow using the bundled Fredoka / Nunito fonts (SIL OFL).

Run:  python3 branding/make_feature.py
"""
import math
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFilter, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_icon as mi  # noqa: E402

ROOT = mi.ROOT
FONTS = os.path.join(ROOT, "app", "src", "main", "assets", "fonts")
OUT = os.path.join(ROOT, "store", "feature_graphic_1024x500.png")
W, H = 1024, 500
PAD_Y = 262  # art is drawn on a 1024x1024 square (Quick Look renders squares) and cropped


def star_dots():
    import random
    rnd = random.Random(7)
    out = []
    for _ in range(70):
        x, y = rnd.uniform(0, W), rnd.uniform(0, H)
        r = rnd.choice([0.9, 1.2, 1.6, 2.1])
        a = rnd.uniform(0.25, 0.8)
        out.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{r}" fill="#FFFFFF" fill-opacity="{a:.2f}"/>')
    return "\n".join(out)


def sparkle(cx, cy, s, color, a=0.95):
    return f'<path d="{mi.sparkle(cx, cy, s)}" fill="{color}" fill-opacity="{a}"/>'


def bubble(cx, cy, r, tint):
    gid = f"bub{int(cx)}{int(cy)}"
    return (f'<defs><radialGradient id="{gid}" cx="{cx}" cy="{cy - r * 0.15}" r="{r}" gradientUnits="userSpaceOnUse">'
            f'<stop offset="0" stop-color="{tint}" stop-opacity="0.38"/>'
            f'<stop offset="0.7" stop-color="{tint}" stop-opacity="0.12"/>'
            f'<stop offset="1" stop-color="{tint}" stop-opacity="0"/></radialGradient></defs>'
            f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="url(#{gid})"/>'
            f'<circle cx="{cx}" cy="{cy}" r="{r * 0.82:.1f}" fill="none" stroke="#FFFFFF" stroke-opacity="0.16" stroke-width="2"/>')


def bird(cx, cy, s=1.0):
    """Round 'puffball' bird perched on a twig (original design)."""
    t = f'translate({cx} {cy}) scale({s})'
    return f'''
<g transform="{t}">
  <defs>
    <radialGradient id="birdBody" cx="-18" cy="-22" r="70" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#B9ECFF"/><stop offset="0.45" stop-color="#4CC9F0"/><stop offset="1" stop-color="#1F78C8"/>
    </radialGradient>
    <linearGradient id="birdWing" x1="0" y1="-10" x2="0" y2="30" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#2E9BE0"/><stop offset="1" stop-color="#1A5FA8"/>
    </linearGradient>
    <linearGradient id="twig" x1="0" y1="44" x2="0" y2="58" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#B07A4A"/><stop offset="1" stop-color="#6B4325"/>
    </linearGradient>
  </defs>
  <path d="M-92,52 C-40,46 40,46 96,54" stroke="url(#twig)" stroke-width="13" stroke-linecap="round" fill="none"/>
  <path d="M58,50 C70,30 92,26 100,32 C90,42 76,48 58,50 Z" fill="#5CC46A"/>
  <path d="M-70,50 C-80,34 -98,32 -104,38 C-96,46 -84,50 -70,50 Z" fill="#4AAE58"/>
  <path d="M-38,26 C-62,30 -70,10 -60,0 C-50,16 -42,18 -38,26 Z" fill="#1A5FA8"/>
  <circle cx="0" cy="0" r="46" fill="url(#birdBody)"/>
  <ellipse cx="6" cy="16" rx="27" ry="23" fill="#EAF9FF"/>
  <path d="M-6,-44 C-14,-62 -2,-70 4,-58 C6,-70 20,-68 14,-50 C22,-58 30,-50 20,-40 Z" fill="#1F78C8"/>
  <path d="M-34,-2 C-14,-6 -6,16 -24,30 C-40,26 -46,8 -34,-2 Z" fill="url(#birdWing)"/>
  <circle cx="12" cy="-10" r="12" fill="#FFFFFF"/>
  <circle cx="15" cy="-9" r="7.2" fill="#1B0B3B"/>
  <circle cx="18" cy="-12.5" r="2.8" fill="#FFFFFF"/>
  <path d="M30,0 L48,6 L30,13 Z" fill="#FFB02E"/>
  <path d="M30,6.5 L48,6 L30,13 Z" fill="#E58A12"/>
  <ellipse cx="24" cy="16" rx="7" ry="4.2" fill="#FF7A8A" fill-opacity="0.55"/>
  <path d="M-8,44 L-10,54 M4,44 L6,54" stroke="#F29A2E" stroke-width="4.5" stroke-linecap="round"/>
</g>'''


def nut_svg(cx, cy, R, hgt, base, light, dark, idx):
    """Pseudo-3D hex nut: top face + three visible side faces."""
    sq = 0.5
    pts = [(cx + R * math.cos(math.radians(a)), cy + sq * R * math.sin(math.radians(a))) for a in range(0, 360, 60)]
    faces = []
    shades = {0: dark, 1: base, 2: light}
    for i in range(3):
        a, b = pts[i], pts[i + 1]
        d = (f"M{a[0]:.1f},{a[1]:.1f} L{b[0]:.1f},{b[1]:.1f} L{b[0]:.1f},{b[1] + hgt:.1f} "
             f"L{a[0]:.1f},{a[1] + hgt:.1f} Z")
        faces.append(f'<path d="{d}" fill="{shades[i]}"/>')
        faces.append(f'<path d="M{a[0]:.1f},{a[1] + 2:.1f} L{b[0]:.1f},{b[1] + 2:.1f}" stroke="#FFFFFF" stroke-opacity="0.35" stroke-width="2"/>')
    top = "M" + " L".join(f"{x:.1f},{y:.1f}" for x, y in pts) + " Z"
    gid = f"nutTop{idx}"
    return f'''
<defs><linearGradient id="{gid}" x1="{cx - R}" y1="{cy - R * sq}" x2="{cx + R}" y2="{cy + R * sq}" gradientUnits="userSpaceOnUse">
  <stop offset="0" stop-color="#FFFFFF" stop-opacity="0.9"/><stop offset="0.25" stop-color="{light}"/><stop offset="1" stop-color="{base}"/>
</linearGradient></defs>
{"".join(faces)}
<path d="{top}" fill="url(#{gid})"/>
<ellipse cx="{cx}" cy="{cy}" rx="{R * 0.42:.1f}" ry="{R * 0.42 * sq:.1f}" fill="#2A1458"/>
<ellipse cx="{cx}" cy="{cy + 2}" rx="{R * 0.42:.1f}" ry="{R * 0.42 * sq * 0.65:.1f}" fill="#4A3570"/>'''


def nut_group(cx, cy):
    # threaded bolt + washer + two nuts
    bolt = f'''
<defs>
  <linearGradient id="boltG" x1="{cx - 14}" y1="0" x2="{cx + 14}" y2="0" gradientUnits="userSpaceOnUse">
    <stop offset="0" stop-color="#8A93A8"/><stop offset="0.35" stop-color="#F2F5FA"/><stop offset="0.7" stop-color="#B8C0D0"/><stop offset="1" stop-color="#6E768A"/>
  </linearGradient>
  <linearGradient id="washerG" x1="{cx - 60}" y1="0" x2="{cx + 60}" y2="0" gradientUnits="userSpaceOnUse">
    <stop offset="0" stop-color="#9AA3B5"/><stop offset="0.4" stop-color="#EEF2F8"/><stop offset="1" stop-color="#7C8498"/>
  </linearGradient>
</defs>
<ellipse cx="{cx}" cy="{cy + 72}" rx="62" ry="17" fill="#000000" fill-opacity="0.25"/>
<ellipse cx="{cx}" cy="{cy + 64}" rx="60" ry="16" fill="url(#washerG)"/>
<ellipse cx="{cx}" cy="{cy + 60}" rx="60" ry="16" fill="#DDE3EE"/>
<rect x="{cx - 14}" y="{cy - 82}" width="28" height="146" rx="6" fill="url(#boltG)"/>'''
    threads = "".join(
        f'<path d="M{cx - 14},{cy - 76 + i * 9} L{cx + 14},{cy - 70 + i * 9}" stroke="#5E667A" stroke-opacity="0.55" stroke-width="2"/>'
        for i in range(5))
    top = f'<ellipse cx="{cx}" cy="{cy - 82}" rx="14" ry="5" fill="#F7F9FC"/>'
    n1 = nut_svg(cx, cy + 20, 52, 26, "#FF6B6B", "#FFA0A0", "#C7414B", 1)
    n2 = nut_svg(cx, cy - 18, 52, 26, "#FFC23D", "#FFE08A", "#D18A10", 2)
    return bolt + threads + top + n1 + n2


def rope_group(cx, cy):
    def rope(x1, y1, x2, y2, base, dark, hi, gid):
        sag = 16
        mx, my = (x1 + x2) / 2, (y1 + y2) / 2 + sag
        d = f"M{x1},{y1} Q{mx},{my} {x2},{y2}"
        return f'''
<path d="{d}" stroke="#000000" stroke-opacity="0.28" stroke-width="17" fill="none" stroke-linecap="round" transform="translate(0 6)"/>
<path d="{d}" stroke="{base}" stroke-width="16" fill="none" stroke-linecap="round"/>
<path d="{d}" stroke="{dark}" stroke-width="16" fill="none" stroke-dasharray="5 7" stroke-opacity="0.55"/>
<path d="{d}" stroke="{hi}" stroke-width="3.5" fill="none" stroke-linecap="round" stroke-opacity="0.7" transform="translate(-2 -4)"/>'''

    def peg(x, y, c, cl):
        return f'''
<circle cx="{x}" cy="{y + 4}" r="17" fill="#000000" fill-opacity="0.3"/>
<circle cx="{x}" cy="{y}" r="17" fill="#E2B04A"/>
<circle cx="{x}" cy="{y}" r="13" fill="{c}"/>
<circle cx="{x - 4}" cy="{y - 4}" r="5" fill="{cl}" fill-opacity="0.85"/>'''

    a = (cx - 78, cy - 58)
    b = (cx + 78, cy + 52)
    c = (cx + 78, cy - 58)
    d = (cx - 78, cy + 52)
    e = (cx - 2, cy - 82)
    f_ = (cx, cy + 84)
    out = rope(*a, *b, "#2EC4B6", "#14786F", "#C9FFF8", "r1")
    out += rope(*e, *f_, "#FFC23D", "#B57A0C", "#FFF3C4", "r3")
    out += rope(*c, *d, "#8E5CFF", "#4E2BB0", "#E2D4FF", "r2")
    out += peg(*a, "#2EC4B6", "#C9FFF8") + peg(*b, "#2EC4B6", "#C9FFF8")
    out += peg(*c, "#8E5CFF", "#E2D4FF") + peg(*d, "#8E5CFF", "#E2D4FF")
    out += peg(*e, "#FFC23D", "#FFF3C4") + peg(*f_, "#FFC23D", "#FFF3C4")
    return out


def build_svg():
    sw = mi.SvgWriter()
    # flask (from the icon art) placed in the top-left cell, Lumo by the title
    flask = mi.G(mi.flask_children(), rot=-8, px=54, py=60)
    flask_svg = sw.node(mi.G([flask], sx=3.3, sy=3.3, tx=650 - 54 * 3.3, ty=148 - 62 * 3.3))
    lumo_svg = sw.node(mi.G(mi.lumo_children((54.0, 54.0)), sx=4.2, sy=4.2, tx=438 - 54 * 4.2, ty=104 - 54 * 4.2))
    defs = "\n".join(sw.defs)
    body = f'''
<defs>
  <radialGradient id="bgA" cx="330" cy="210" r="620" gradientUnits="userSpaceOnUse">
    <stop offset="0" stop-color="#B3368C"/><stop offset="0.35" stop-color="#6A2290"/><stop offset="0.7" stop-color="#2A1458"/><stop offset="1" stop-color="#1B0B3B"/>
  </radialGradient>
  <radialGradient id="bgB" cx="820" cy="250" r="360" gradientUnits="userSpaceOnUse">
    <stop offset="0" stop-color="#4CC9F0" stop-opacity="0.22"/><stop offset="1" stop-color="#4CC9F0" stop-opacity="0"/>
  </radialGradient>
  <linearGradient id="aur" x1="0" y1="330" x2="0" y2="500" gradientUnits="userSpaceOnUse">
    <stop offset="0" stop-color="#2EC4B6" stop-opacity="0"/><stop offset="0.4" stop-color="#2EC4B6" stop-opacity="0.12"/><stop offset="1" stop-color="#1B0B3B" stop-opacity="0"/>
  </linearGradient>
  {defs}
</defs>
<rect x="0" y="0" width="{W}" height="{H}" fill="url(#bgA)"/>
<rect x="0" y="0" width="{W}" height="{H}" fill="url(#bgB)"/>
<path d="M0,410 C180,350 320,450 520,390 C700,336 860,400 1024,350 L1024,500 L0,500 Z" fill="url(#aur)"/>
{star_dots()}
{bubble(650, 140, 112, "#FF6B6B")}
{bubble(872, 140, 112, "#4CC9F0")}
{bubble(650, 368, 112, "#FFC23D")}
{bubble(872, 368, 112, "#8E5CFF")}
{flask_svg}
{bird(872, 128, 1.0)}
{nut_group(650, 370)}
{rope_group(872, 362)}
{lumo_svg}
{sparkle(520, 70, 12, "#FFFFFF")}
{sparkle(984, 44, 9, "#FFF3B0")}
{sparkle(760, 252, 10, "#FFFFFF")}
{sparkle(990, 470, 8, "#BDF4FF")}
{sparkle(40, 452, 9, "#FFF3B0")}
{sparkle(500, 452, 7, "#FFFFFF")}
'''
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">\n'
            f'<rect width="1024" height="1024" fill="#1B0B3B"/>\n'
            f'<g transform="translate(0 {PAD_Y})">{body}</g>\n</svg>\n')


def gradient_fill(size, top, bottom):
    w, h = size
    g = Image.new("RGBA", (w, h))
    px = g.load()
    for y in range(h):
        t = y / max(1, h - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)) + (255,)
        for x in range(w):
            px[x, y] = c
    return g


def draw_text(img, xy, text, font, top, bottom, glow, stroke=(42, 20, 88)):
    w, h = img.size
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).text(xy, text, font=font, fill=255)
    # outer glow
    glow_layer = Image.new("RGBA", (w, h), glow + (0,))
    glow_layer.putalpha(mask.filter(ImageFilter.GaussianBlur(14)).point(lambda v: int(v * 0.85)))
    img.alpha_composite(glow_layer)
    # drop shadow / depth
    shadow = Image.new("L", (w, h), 0)
    ImageDraw.Draw(shadow).text((xy[0], xy[1] + 7), text, font=font, fill=255, stroke_width=7, stroke_fill=255)
    sh = Image.new("RGBA", (w, h), (18, 6, 40, 0))
    sh.putalpha(shadow.point(lambda v: int(v * 0.85)))
    img.alpha_composite(sh)
    # outline
    outline = Image.new("L", (w, h), 0)
    ImageDraw.Draw(outline).text(xy, text, font=font, fill=255, stroke_width=7, stroke_fill=255)
    ol = Image.new("RGBA", (w, h), stroke + (0,))
    ol.putalpha(outline)
    img.alpha_composite(ol)
    # gradient face
    face = gradient_fill((w, h), top, bottom)
    face.putalpha(mask)
    img.alpha_composite(face)
    # gloss on the upper half of the letters
    bbox = font.getbbox(text)
    gloss = Image.new("L", (w, h), 0)
    gy = xy[1] + bbox[1] + (bbox[3] - bbox[1]) * 0.42
    ImageDraw.Draw(gloss).rectangle([0, 0, w, gy], fill=70)
    gloss = Image.composite(gloss, Image.new("L", (w, h), 0), mask)
    gl = Image.new("RGBA", (w, h), (255, 255, 255, 0))
    gl.putalpha(gloss)
    img.alpha_composite(gl)


def main():
    with tempfile.TemporaryDirectory() as td:
        svg = os.path.join(td, "feature.svg")
        with open(svg, "w") as fh:
            fh.write(build_svg())
        subprocess.run(["qlmanage", "-t", "-s", "1024", "-o", td, svg],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
        art = Image.open(svg + ".png").convert("RGBA")
    if art.size != (1024, 1024):
        art = art.resize((1024, 1024), Image.LANCZOS)
    img = art.crop((0, PAD_Y, W, PAD_Y + H))

    bold = ImageFont.truetype(os.path.join(FONTS, "fredoka.ttf"), 132)
    bold.set_variation_by_axes([700, 108])
    sub = ImageFont.truetype(os.path.join(FONTS, "nunito.ttf"), 31)
    sub.set_variation_by_axes([900])

    draw_text(img, (58, 92), "Lumo", bold, (255, 246, 200), (255, 178, 46), glow=(255, 194, 61))
    draw_text(img, (58, 214), "Sort", bold, (214, 252, 255), (76, 201, 240), glow=(76, 201, 240))

    # tagline pill
    d = ImageDraw.Draw(img)
    tag = "4 puzzle worlds  •  no timers"
    tb = d.textbbox((0, 0), tag, font=sub)
    tw, th = tb[2] - tb[0], tb[3] - tb[1]
    x0, y0 = 62, 392
    pill = Image.new("RGBA", img.size, (0, 0, 0, 0))
    pd = ImageDraw.Draw(pill)
    pd.rounded_rectangle([x0 - 4, y0 - 4, x0 + tw + 44, y0 + th + 30], radius=30, fill=(27, 11, 59, 170),
                         outline=(255, 194, 61, 200), width=3)
    img.alpha_composite(pill)
    d.text((x0 + 20, y0 + 11 - tb[1]), tag, font=sub, fill=(255, 243, 200))

    img = img.convert("RGB")  # feature graphic must not have transparency
    img.save(OUT, "PNG", optimize=True)
    print("wrote", os.path.relpath(OUT, ROOT), img.size)


if __name__ == "__main__":
    main()
