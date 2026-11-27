# Lumo Sort – 3D art studio (Godot)

All 3D-looking pieces in the game (fish, birds, hex nuts, bolts, market goods, gummy candies,
push pins, brass screws, rocks) are **real 3D models built in code with Godot 4.7.2** and rendered
to transparent sprites. The game itself stays native (fast, small APK); Godot is only a build tool.

## Setup (once)
Godot is not committed. Download the official macOS build (170.6 MB) and unpack it here:

```bash
cd tools/godot && mkdir -p download bin
curl -L -o download/Godot_v4.7.2-stable_macos.universal.zip https://github.com/godotengine/godot/releases/download/4.7.2-stable/Godot_v4.7.2-stable_macos.universal.zip
(cd bin && unzip -q ../download/Godot_v4.7.2-stable_macos.universal.zip)
```

## Render + pack
```bash
cd tools/godot
bin/Godot.app/Contents/MacOS/Godot --path project --resolution 320x240 --script res://render.gd -- "$(pwd)/out" goods candy fish nut bird rope
python3 pack.py          # crops, resizes and converts to WebP in app/src/main/assets/sprites/
```
Rendering all ~310 sprites takes about 10 seconds (24 viewports render in parallel).

## Files
| File | What it does |
|---|---|
| `project/geo.gd` | Geometry helpers: spline lathe, superellipsoid, parametric surfaces, rounded slabs, labels, materials |
| `project/art.gd` | Every model: 16 fish (+3 swim frames, mystery), 14 birds (+wing frames, sleepy, mystery), hex nuts (14 colours × 6 spin frames, gold cap, mystery), bolt parts, 24 goods, gummy candies, pins, screw, rock |
| `project/studio.gd` | Orthographic camera, 3-point lighting, sky reflections, transparent background, MSAA 8×, PNG export |
| `project/render.gd` | Command-line entry point |
| `pack.py` | Shared crop boxes per family (so animation frames stay aligned), WebP export |

The app loads sprites through `engine/Sprites.kt`; each painter falls back to its hand-drawn version if a sprite is missing.
