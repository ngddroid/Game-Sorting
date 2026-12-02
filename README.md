# Lumo Sort — 4‑in‑1 color sorting game

Native Android (Kotlin + Jetpack Compose UI + custom hardware‑accelerated 2D engine, with 3D art rendered in Godot).
Seven worlds, 5,000 generated and solver‑verified levels each (35,000 in total):
**Aqua Lab** (water sort), **Nest Grove** (birds), **Bolt Forge** (nuts), **Knot Harbor** (ropes),
**Candy Loop** (conveyor-belt candy sort), **Lantern Market** (triple-match goods) and **Bubble Reef** (fish requests + holding tray).
The original design spec is in [GAME_PLAN.md](GAME_PLAN.md); 3D art pipeline in [tools/godot/README.md](tools/godot/README.md).

## Modules
| Module | What it is |
|---|---|
| `app` | The Android app: Compose screens (`ui/`), 2D engine and painters (`engine/`), the four world scenes + game controller (`worlds/`), audio/haptics (`audio/`), persistence and content (`data/`). |
| `game-core` | Pure Kotlin rules, solvers, level codecs and simulated players — shared by the app (hints, dead‑end detection) and the generator. |
| `tools` | `LevelForge` command‑line generator / validator. |
| `tools/soundforge` | Python synthesizer that produced every sound effect and music loop in `app/src/main/res/raw`. |
| `branding` | Icon / feature‑graphic sources. `store/` holds the Play Store icon, feature graphic and listing draft. |
| `tools/godot` | Godot 4.7.2 "art studio": procedural 3D models rendered to the sprites in `app/src/main/assets/sprites`. |
| `tools/qa` | `qa.py` – full on-device QA run (structure, UI, autoplay of levels in every world, performance, monkey). |
| `tools/solutions` | Known winning move lists for Lantern Market levels (used by the validator, not shipped). |

## Build
```bash
./gradlew :app:assembleDebug        # debug: simulated "watch ad" unlock for locked levels
./gradlew :app:assembleRelease      # release: R8‑minified; locked levels say "finish level X first"
./gradlew :game-core:test           # rules / solver unit tests
```
Release builds are currently signed with the **debug key** for local testing only.
Before publishing, create your own upload key and set `signingConfig` in `app/build.gradle.kts`.

## Levels
```bash
./gradlew :tools:installDist
JAVA_OPTS="-Xmx10g -Xss64m" tools/build/install/tools/bin/tools levels            # all 7 worlds (1–20 min each on an M‑series Mac)
JAVA_OPTS="-Xmx10g -Xss64m" tools/build/install/tools/bin/tools retutor goods     # regenerate only levels 1-10 of a world
JAVA_OPTS="-Xmx10g -Xss64m" tools/build/install/tools/bin/tools levels rope       # one world
JAVA_OPTS="-Xmx10g -Xss64m" tools/build/install/tools/bin/tools validate          # re-checks every shipped level
JAVA_OPTS="-Xmx8g" tools/build/install/tools/bin/tools calib water                # tier table quick look
MODE=full tools/build/install/tools/bin/tools probe goods 30000 1-5000              # in-game hint solver on every level (time, memory)
tools/build/install/tools/bin/tools probe daily_loop 30000 1-366                     # same for the daily levels
```
`probe` sets up each level exactly like the app does (with the hidden "+1" spare container) and runs the hint
solver the game uses. Every level of every world must print `fails=0`.
Output: `app/src/main/assets/levels/{world}.txt` (5,000 lines) and `daily_{world}.txt` (366 lines).
Reports: `tools/out/report_*.csv`, `summary_*.md`, `difficulty_chart.svg`.

`validate` proves for every level: it decodes, it is solvable without boosters (fresh solver run, or the stored rope solution replays),
it is not already solved, no duplicates, it fits the screen, no mystery piece starts on top, levels 1–10 are dead‑end‑free,
mechanics never appear in the tutorial, and every 10‑level row is harder on average than the one before.

## Full QA run
```bash
python3 tools/qa/qa.py                 # ~1 h: builds, validator, UI walkthrough, autoplay levels, perf, monkey
python3 tools/qa/qa.py --quick --skip-validate --only ui,levels
```
Report: `tools/qa/out/report.md` with screenshots.

## Testing on a device
Debug builds accept a direct‑launch intent (skips menus; `nointro` hides the one‑time mechanic cards):
```bash
adb shell am start -n com.ngstudio.lumosort/.MainActivity --es world nut --ei level 800 --ez nointro true
```

## Adding real ads later
Locked‑level unlocks and booster refills go through `BuildConfig.FAKE_ADS` and the simulated `FakeAdOverlay`.
To ship AdMob rewarded ads: add the SDK + UMP consent, replace `FakeAdOverlay` with a rewarded‑ad call,
enable the ad button for release, add the `INTERNET` permission, and update the privacy policy + Play Data safety form.

## Before publishing
- Fill `[Developer Name]`, `[support@example.com]`, `[Country/State]` in `app/src/main/assets/legal/*.html` and host `privacy.html` at a public URL.
- Check the name "Lumo Sort" on Google Play / trademark search.
- Upload key, store listing (`store/listing.md`), screenshots from the device, IARC rating questionnaire, target audience 13+.
