#!/usr/bin/env python3
"""
Packs Godot renders (tools/godot/out/<group>/*.png) into app sprites
(app/src/main/assets/sprites/<group>/*.webp).

Families of frames share one crop box so animation frames stay aligned.
"""
import os
import re
import sys
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "out")
DST = os.path.join(HERE, "..", "..", "app", "src", "main", "assets", "sprites")

# group -> (max output size in px, family regex: names matching the same key share a crop box)
RULES = {
    "fish":  (256, r"^(fish)_"),          # all fish share one box (same body length scale)
    "goods": (256, r"^(.*)$"),            # each good cropped on its own
    "candy": (112, r"^(candy)_"),         # all candies share one box
    "nut":   (192, r"^(nut)_"),           # all nuts share one box
    "bird":  (240, r"^(bird)_"),          # all birds share one box
    "rope":  (160, r"^(.*)$"),
}
SKIP = {"clam_open", "clam_closed", "bubble", "pod_4", "pod_5", "pod_6", "cubby", "cubby_spare"}
KEEP_SIZE = {"bolt_base": 256, "rod_tile": 128, "rod_tip": 128, "screw": 160, "rock": 160}


def bbox_union(images):
    box = None
    for im in images:
        b = im.getchannel("A").point(lambda a: 255 if a > 8 else 0).getbbox()
        if b is None:
            continue
        box = b if box is None else (min(box[0], b[0]), min(box[1], b[1]), max(box[2], b[2]), max(box[3], b[3]))
    return box


def main():
    total = 0
    count = 0
    for group, (size, fam) in RULES.items():
        gdir = os.path.join(SRC, group)
        if not os.path.isdir(gdir):
            continue
        names = sorted(f[:-4] for f in os.listdir(gdir) if f.endswith(".png") and f[:-4] not in SKIP)
        families = {}
        for n in names:
            m = re.match(fam, n)
            families.setdefault(m.group(1) if m else n, []).append(n)
        out_dir = os.path.join(DST, group)
        os.makedirs(out_dir, exist_ok=True)
        for key, members in families.items():
            ims = {n: Image.open(os.path.join(gdir, n + ".png")).convert("RGBA") for n in members}
            box = bbox_union(ims.values())
            if box is None:
                continue
            pad = 4
            box = (max(0, box[0] - pad), max(0, box[1] - pad), min(ims[members[0]].width, box[2] + pad), min(ims[members[0]].height, box[3] + pad))
            for n, im in ims.items():
                crop = im.crop(box)
                target = KEEP_SIZE.get(n, size)
                s = target / max(crop.width, crop.height)
                if s < 1:
                    crop = crop.resize((max(1, round(crop.width * s)), max(1, round(crop.height * s))), Image.LANCZOS)
                path = os.path.join(out_dir, n + ".webp")
                crop.save(path, "WEBP", quality=90, method=6, alpha_quality=100)
                total += os.path.getsize(path)
                count += 1
    print(f"packed {count} sprites, {total / 1e6:.2f} MB -> {os.path.normpath(DST)}")


if __name__ == "__main__":
    sys.exit(main())
