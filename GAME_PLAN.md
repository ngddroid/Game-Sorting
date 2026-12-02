# LUMO SORT — 4‑in‑1 Color Puzzle Game
## Single‑Phase Build Plan (for approval)

> Working title **Lumo Sort** (rename freely before release). Package stays `com.ngstudio.lumosort` (already set in this project).
> **Status (19 Nov 2026): built.** Mechanic intro levels below are the actual values produced by the generator; see `README.md` for how to build, regenerate and test.
> Once approved, everything below is built in **one continuous phase**, in the order of section 14, then tested on the Realme device and fixed.

---

## 1. Product vision

One premium, offline, ad‑light puzzle app with **4 sorting worlds**, **5,000 levels each (20,000 total)**, one shared progression, and a small original mascot.

| World | Genre mechanic | Our original setting |
|---|---|---|
| **Aqua Lab** | Water / liquid sort (pour) | Twilight underwater laboratory: glowing glass flasks, caustic light rays, rising bubbles |
| **Nest Grove** | Bird sort (flocks fly away) | Painterly dawn meadows & seasons; our own round "puffball" bird species |
| **Bolt Forge** | Nut & bolt sort (screw on/off) | Clockwork workshop: brushed teal steel plate, brass rivets, warm spotlight (refs use dark wood – we don't) |
| **Knot Harbor** | Rope untangle (move rope ends to holes) | Sunset harbor dock: wooden plank peg‑board, nautical ropes, brass cleat pegs |

**Mascot – "Lumo"**: a small glowing firefly‑spirit (original, drawn in code). Guides onboarding and tutorials, celebrates wins.

**Design pillars**
1. *Looks and feels like a real game*: animated scenes, juicy motion, particles, sound on every action.
2. *Fair*: every level is **proven solvable without boosters**; no timers; no paywalls.
3. *Different*: Star‑Path constellation map, Smart Hint + Dead‑End Detector, color‑blind patterns, 4 worlds in one.

---

## 2. Competitive analysis (all 11 reference listings read on Google Play, 19 Nov 2026)

| App | Developer | Rating / reviews | Installs | Notable features |
|---|---|---|---|---|
| Water Sort! Color Sort Puzzle | Bobodoo Game | 4.7 / 490K | 10M+ | Plant‑growth meta, seasonal events, undo, offline |
| Water Sort Puzzle – Sort Color | Guru Puzzle Game | 4.7 / 630K | 50M+ | Classic rules, restart, no timer, offline |
| Get Color – Water Sort Puzzle | Tripledot | 4.7 / 571K | 50M+ | Classic rules, "500+ levels" |
| Bird Sort 2 | FALCON GAME | 3.8 / 91K | 10M+ | Completed flock flies away & branch is lost; undo, extra branch, shuffle, "break rule", time freeze; time & lives limits |
| Bird Sort: Color Puzzle Game | CYLINDER GLOBAL | 3.6 / 93K | 50M+ | 3,000 levels; bomb, sleepy birds, cage lock, egg & hammer; PvP; raise & decorate |
| Bird Sort 3 | FALCON GAME | 3.5 / 496 | 100K+ | "New sorting rules" |
| Nut Sort Puzzle – Color Sort | Brainteaser Studio | 4.7 / 120K | 5M+ | 10,000+ levels, mystery "?" nuts, iron plates, themes, undo / shuffle / extra bolt, level skip |
| Nut Sort Puzzle Games | Bobodoo Game | 4.5 / 206K | 10M+ | Tap or drag, daily gifts, missions |
| Nut Sort Puzzle: Color Sorting | FelicityGames | 4.6 / 9.9K | 100K+ | Color‑sealed, one‑way, key‑locked, color‑restricted bolts; hard level every 10th |
| Rope Escape Master | PoseidonJoy | 4.3 / 57K | 10M+ | Untangle, themes, achievements, axe tool, **30‑sec timer** |
| Rope Unravel! | CYLINDER GLOBAL | 4.3 / 246 | 50K+ | Countdown timer, scissors, freeze |

All 11 are rated 3+, contain ads and in‑app purchases, and play offline.

**Baseline we must match:** tap‑to‑select / tap‑to‑place, undo, extra container, restart, thousands of levels, mystery "?" pieces, lock obstacles, themes, daily rewards, offline, no timer (sort games).

**What players complain about, and our answer:**

| Complaint in reviews | Our answer |
|---|---|
| Too many ads, ads with no close button, ads that redirect to the store | Ad charter for later integration: rewarded ads only, always opt‑in, never mid‑level, never in levels 1–20 |
| "Some levels can NOT be completed without the extras" | Every one of the 20,000 levels has a solver‑found solution **without boosters** (checked in CI) |
| "Levels repeat, difficulty doesn't increase" | Canonical‑hash de‑duplication + automated test that each 10‑level row is harder on average than the one before |
| Timers in rope games make them stressful | No timers anywhere |
| "Rules are unclear" | Interactive first levels + a one‑card intro for every new mechanic + "How to play" in the pause menu |
| "Remove ads" doesn't remove everything | Honest wording when ads/IAP are added |

---

## 3. Technology decision

**Chosen: Native Android — Kotlin + Jetpack Compose (UI) + custom hardware‑accelerated 2D game engine (gameplay).**

Why not Godot (it was offered as an option):

| Requirement | Native Kotlin | Godot 4 |
|---|---|---|
| Terms/Privacy `.html` from assets in a new screen | `WebView` – built in | Needs a third‑party Android WebView plugin |
| Ads later (AdMob rewarded) | Official SDK, direct | Plugin, version lag |
| Play's 16 KB page‑size rule | No native libs → compliant automatically | Native engine libs must be aligned |
| APK size / cold start | ~10–15 MB, fast start | ~30–40 MB, slower first frame |
| Our graphics style (crisp 2D vector + gradients + particles + shaders) | GPU Canvas + AGSL shaders (Android 13+) with gradient fallback | Strong, but not needed for 2D |

All art is drawn **procedurally in code** (vector paths, gradients, lighting, particles). It stays sharp on any screen (HD/QHD), costs almost no APK size, and is 100 % original.

**Toolchain (already in this project):** AGP 9.4.1, Kotlin 2.2.10, Gradle 9.6, Compose BOM 2026.02.01, JDK 21, compileSdk 37.
**Settings:** `targetSdk 37` (Play requires ≥ 36 since 31 Aug 2026), `minSdk 26` (Android 8.0; raised from 24; drops roughly 1 % of devices).

---

## 4. Project structure

```
Sorting/
├─ app/                        Android app
│  ├─ ui/        Compose screens, game‑styled components, theme, navigation
│  ├─ engine/    GameView (Choreographer loop), tweens/easing, timelines,
│  │             particle system (pooled), layout solver, render caches, AGSL shaders
│  ├─ modes/     water/ bird/ nut/ rope/  → renderer + controller + tutorial per world
│  ├─ audio/     SoundPool SFX, music player (crossfade, ducking), haptics
│  ├─ data/      progress store (DataStore + kotlinx.serialization), settings, economy
│  ├─ ads/       AdGateway interface: FakeAdGateway (debug) / NoAdGateway (release for now)
│  └─ assets/    levels/*.lvl, legal/terms.html, legal/privacy.html, audio/*, fonts
├─ game-core/                  Pure Kotlin/JVM: rules, solvers, level codec, difficulty metrics
│                              (shared by the app AND the generator → zero logic drift)
└─ tools/                      JVM command‑line tools (run on the Mac):
   ├─ LevelForge   generates + validates all 20,000 levels → app/src/main/assets/levels
   ├─ SoundForge   synthesizes every SFX + music loop → WAV → AAC (.m4a) via macOS afconvert
   └─ ArtForge     renders Play Store icon 512×512, feature graphic 1024×500
```

Libraries: Compose (Material3 only as base, fully restyled), navigation‑compose, core‑splashscreen, datastore, kotlinx‑serialization, lifecycle‑viewmodel‑compose. No heavy third‑party engines.

---

## 5. App flow and screens

```
System splash (Android 12+ API, animated icon)
  └─► Animated splash (Lumo + logo + liquid loading bar, preloads sounds/levels)
        ├─ first launch ─► Onboarding (4 pages, NO skip) ─► Home
        └─ later       ─► Home
Home (bottom bar: Play · Daily · Style · Trophies)  + gear ⚙ → Settings
  Play tab ─► World card ─► Star Path map (levels) ─► Gameplay ─► Win / Pause
Settings ─► Terms of Use (WebView: assets/legal/terms.html)
         ─► Privacy Policy (WebView: assets/legal/privacy.html)
```

### 5.1 Splash
- Android 12+ system splash themed to the brand (deep violet background + icon) so the hand‑off into our animated splash is seamless.
- Animated splash ≈ 1.6 s: Lumo flies in leaving a light trail; the logo letters drop in as colored liquid; a flask‑shaped progress bar fills while assets preload.

### 5.2 Onboarding (no skip button, shown once)
4 full‑screen animated pages, only a large **Next** button (last page: **Let's Play!**), page dots, back swipe allowed:
1. *Meet Lumo* — the mascot lights up a night sky.
2. *Pour & Sort* — live mini water demo pouring.
3. *Flocks & Bolts* — birds hop between branches; a nut spins onto a bolt.
4. *Untangle* — a rope un‑crosses and glows → **Let's Play!**

### 5.3 Home – bottom bar with 4 tabs
- **Play**: header (coins, stars, ⚙), big animated **Continue** button (last world + level), 4 world cards (live animated thumbnails, progress "Level 37 / 5000", stars collected), Daily Challenge banner, Daily Gift chest.
- **Daily**: one daily challenge per world, month calendar with ✓ marks, streak flame counter, 7‑day login gift track.
- **Style**: earnable skins and backgrounds per world (flask shapes, bird palettes, nut materials — glossy, chrome, gold, gem — rope textures, scene backgrounds). Paid only with coins/stars earned in play.
- **Trophies**: ~36 achievements with progress bars, plus statistics (levels, stars, perfect clears, best streak, play time, total moves).

### 5.4 Star Path level map (new – not in any reference app)
- One vertical map per world. **Each row of 10 levels is a "constellation"**; level 10 of each row is a **Nova (boss) level** (hardest of the row, bonus chest).
- Every 50 levels starts a new **chapter** with a new scene palette (dawn → day → sunset → night → aurora → winter, repeating with variations).
- Completed levels glow and show 1–3 stars; locked levels are dim with a lock; the current level pulses with Lumo hovering over it.
- Virtualized list (500 rows per world), auto‑scrolls to the current level.

### 5.5 Gameplay HUD
- Top: Pause, `Level 47` + constellation progress (●●●●●●○○○○), Restart. Star bar (3 / 2 / 1 star vs move target).
- Bottom booster bar: **Undo** (5 free per level), **Smart Hint**, **+1 Slot** (extra tube / branch / bolt; Knot Harbor: **Snip** one rope). Count badges; refill with coins.
- Nova levels open with a short "NOVA LEVEL" banner and a stronger color treatment.
- Win overlay: Lumo cheers, stars fly in one by one, coins count up, confetti → **Next** (primary) / Replay / Map.
- Pause: Resume, Restart, How to play, Music / SFX / Haptics toggles, Home.
- Mid‑level progress auto‑saves; reopening the app resumes the level.

### 5.6 Settings
Music (toggle + volume), Sound effects, Haptics (Off / Light / Strong), **Color‑blind patterns**, Reduced motion, Show crossings hint (rope), Left‑handed booster bar, Language (English; all strings in resources, ready to translate), Reset progress (double confirm), **Terms of Use**, **Privacy Policy**, About (version).

### 5.7 Terms & Privacy HTML (in `assets/legal/`)
- Two self‑contained HTML files styled like the game (night‑violet gradient, glowing cards, rounded fonts, small star ornaments), no external resources.
- Opened in a dedicated **LegalScreen**: game‑styled top bar with back button + WebView (JavaScript off, file access limited to `android_asset`, external links open in the browser).
- The privacy text describes the real v1 behavior (offline, no data collected, no ads yet), with placeholder developer name/email for you to fill. It must be updated when ads are added.

### 5.8 Dialogs
Unlock level (watch ad), Not enough coins, Booster refill, New mechanic intro card, Reset confirm, Daily gift, Achievement toast.

---

## 6. Level unlocking and the "Watch Ad" rule (exactly as requested)

| Situation | Debug build | Release build |
|---|---|---|
| Fresh install | Only **Level 1** of each world is unlocked | Same |
| Finish level N | Level N+1 unlocks | Same |
| Tap a locked level | **"Unlock Level N" dialog → Watch Ad button** → simulated ad (3‑second fullscreen countdown, "Ad placeholder") → **that level unlocks** and opens | Dialog "Level locked — finish Level X first" with **Play Level X** (ad button hidden until a real ad SDK is added) |

- Implemented behind `AdGateway`: `FakeAdGateway` (debug) and `NoAdGateway` (release). Adding AdMob later = one new `AdMobGateway` class plus UMP consent; no screen changes.
- Progress stores separate **unlocked** and **completed** bitsets per world (5,000 bits each), so an ad‑unlocked level does not mark earlier levels as completed.

---

## 7. The four game modes in detail

### 7.1 Aqua Lab (water sort)
**Rules:** tap a flask, then a target. The top run of one color pours into the target if the target is empty or its top color matches; as much as fits is poured. Win when every flask is empty or full of one color.

**Mechanics introduced over time** (each with a one‑time intro card):

| From level | Mechanic |
|---|---|
| 1 | Basic pour (levels 1–10 hand‑made) |
| 141 | **Mystery layers "?"** (only the top color is visible; layers reveal when exposed) |
| 461 | **Tall flasks** (capacity 5) |
| 791 | **Ice‑capped flask**: frozen until a named color is completed elsewhere |
| 2751 | Capacity 6; up to 14 colors and 2 ice caps by the end |

**Graphics and animation (main quality focus):**
- Glass flasks: inner shadow, rim highlight, two vertical specular streaks, soft drop shadow, faint refraction tint of the liquid behind.
- Liquid: per‑color vertical gradient, curved meniscus, gently moving surface wave, tiny rising bubbles.
- **Realistic pour**: the source flask lifts, flies over the target and tilts. The liquid surface **stays level with the world while the flask rotates**: each layer's polygon is recomputed by area‑preserving clipping, as in top‑tier games. A tapered bezier stream with droplets falls into the target, the target fills with a splash ring, and the surface ripples settle.
- Completed flask: a cork pops on, a glow sweep, sparkles, a soft chime.
- Selection: lift with ease‑out‑back + glow outline; invalid move: horizontal shake + soft "bonk".
- Scene: deep‑teal underwater lab, animated caustic light rays (AGSL shader on Android 13+, gradient fallback), drifting bubbles and plankton glow.

### 7.2 Nest Grove (bird sort)
**Rules:** branches come from the left and right edges. Tap a branch, then another: the end group of same‑species birds hops over (as many as fit). **A full flock of one species flies away and the branch becomes free again.** Win when every bird has flown away.

| From level | Mechanic |
|---|---|
| 1 | Basic flocks (levels 1–10 hand‑made) |
| 101 | **Mystery birds** (grey silhouette with "?" until they reach the end of the branch) |
| 231 | **Sleepy bird**: cannot move until enough flocks have flown away |
| 541 | **Vine‑wrapped branch**: locked until N flocks have left |
| 1401 | 5 birds per flock; up to 14 species and combined mechanics by the end |

**Graphics:** a 14‑species original cast drawn in code. Each species has its own body color + belly pattern + crest shape (tuft, curl, crown, spikes, plume) + beak style. Radial‑gradient bodies, blushed cheeks, glossy eyes. Idle life: breathing bob, random blinks, head tilts towards the selected branch. Hops use squash‑and‑stretch arcs with wing flaps; the flock take‑off is a V‑formation with drifting feathers. Bark‑textured branches with leaf clusters that sway. Seasonal painterly backgrounds with sun glow and drifting petals or snow.

### 7.3 Bolt Forge (nut sort)
**Rules:** tap a bolt to lift the top run of same‑colored nuts, then tap a target bolt (empty, or matching top color, with space). Win when every bolt holds one color.

| From level | Mechanic |
|---|---|
| 1 | Basic (levels 1–10 hand‑made), 4 nuts per bolt |
| 181 | **Mystery nuts "?"** (dark matte until exposed) |
| 291 | **Taller bolts** (5 nuts; 6 from level 1831) |
| 771 | **Padlocked bolt**: opens when a named color is completed |
| 1831+ | Up to 12 colors, 15 bolts, 2 padlocks, combinations |

**Graphics:** pseudo‑3D hex nuts. Each visible face is shaded from its own normal, so **the nut really looks like it spins** as it unscrews: rising with rotation and a ratchet tick, arcing across, then screwing down with a clink and tiny metal sparks. Threaded chrome bolts with helical highlights, washers and contact shadows. Completed bolt: a golden cap screws on plus a shock‑ring glow. Steel workbench scene with rivets, warm spotlight and floating dust motes.

### 7.4 Knot Harbor (rope untangle)
**Rules:** ropes connect pegs on a grid of holes. Drag (or tap‑tap) a rope end to an empty hole. **Win when no ropes cross.** Ropes that are already free glow softly. No timer.

| From level | Mechanic |
|---|---|
| 1 | One rope over another, a single move (levels 1–10 hand‑made) |
| 81 | **Fixed brass screws** (that rope end cannot move) |
| 181 | **Three‑peg ropes** (a rope bends through a middle peg) |
| 781 | **Short ropes** (a rope cannot stretch beyond its length) |
| 1091 | **Blocked holes** (rocks) |
| 1091+ | Up to 14 ropes on 6×8 boards, fewer free holes |

**Graphics:** twisted‑fibre ropes (base stroke + slanted twist stamps + highlight + drop shadow), with a slight natural sag and a springy wobble when moved. Real over/under drawing at crossings, and optional pulsing crossing markers (setting). Glossy colored pegs in brass cleats, recessed holes with inner shadow, procedural wood‑grain planks, sunset harbor scene with water shimmer. Win: ropes tighten, pegs pop, ropes reel away with sparkles.

### 7.5 Shared feel ("juice")
- Logic updates instantly; visuals catch up. Input is never blocked by animations, so fast players aren't slowed down.
- Easing library (ease‑out‑back, elastic, cubic) + timelines; pooled particle system (sparkles, confetti, bubbles, feathers, sparks, rope fibres).
- Haptic ticks on select / place / complete (respecting the setting).
- **Color‑blind mode:** every color also has a unique symbol (●▲■★◆♥✚☾…) drawn on liquids, birds, nuts and pegs.
- 120 Hz aware (frame‑time based animation). Static layers are cached to bitmaps, and the draw loop makes no memory allocations.

---

## 8. 5,000 levels per world — generation, difficulty curve and proof

### 8.1 Levels 1–10: hand‑made "win zone" (guaranteed wins)
- Designed per world to teach one idea per level: (1) one move wins → (2) two moves → (3) third color → (4) using the empty container as a buffer → (5) partial move → (6–9) 4–5 colors → (10) first gentle Nova.
- Levels 1–10 are checked **exhaustively**: every reachable position is explored, and none is a dead end. Whatever the player does, the level can still be won.
- Levels 1–3 show Lumo's tutorial hand. Smart Hint is free and unlimited in levels 1–10.

### 8.2 Difficulty curve (levels 11–5,000)
Level `L` → row (constellation) `b = ceil(L/10)`, position in row `p = 1..10`.

```
Base(b)    = 8 + 92 × (1 − e^(−(b−1)/120))^0.7        // smooth rise over 500 rows
Wave(p)    = [-3, -2, -1, 0, +1, +2, +1, +3, +4, +8]   // breather start, Nova boss at p=10
Target(L)  = Base(b) + Wave(p) × RowGap(b)
```
Approximate target difficulty (0–100 scale, clamped at 100): L11–20 ≈ 11, L100 ≈ 23, L500 ≈ 51, L1000 ≈ 70, L2000 ≈ 87, L5000 ≈ 99.
**Every row of 10 is harder on average than the row before it**, and an automated test enforces this for all 500 rows in all 4 worlds.

### 8.3 How difficulty is measured (the research part)
For each candidate level, LevelForge computes a **Measured Difficulty Score (MDS)**:
1. **Structure:** colors, containers, spare space, capacity, mechanic weights.
2. **Solver effort:** solution length ("par"), log of search nodes needed, number of forced non‑obvious moves.
3. **Simulated players:** 300 Monte‑Carlo playouts of a "casual player" bot (prefers moves that join colors, avoids undoing its last move, otherwise random). **Stuck rate** = share of playouts that hit a dead end. This approximates how often real people get stuck.
4. MDS = weighted mix → converted to a 0–100 percentile over a large candidate pool.

For each level slot, about 40–200 random candidates are generated with the parameters for that target. Unsolvable ones and duplicates are rejected, and the candidate whose MDS is closest to `Target(L)` is kept.

### 8.4 Generation per world
- **Water / Birds / Nuts:** a seeded shuffle of color units into containers. A solver (depth‑first + best‑first with canonical state hashing and heuristic pruning) must find a full solution **without boosters**, or the candidate is discarded. Mechanics (ice caps, sleepy birds, padlocks, vines) are modelled in the solver.
- **Ropes:** start from a randomly built crossing‑free layout that respects every constraint (fixed screws, rope length, rocks), then scramble with reversible legal moves. The reverse path is a guaranteed solution; a best‑first solver then finds a shorter "par".
- Fully deterministic (seeded): the same command always produces the same 20,000 levels.

### 8.5 Validation suite (runs on every build; "all levels must be perfect")
For every one of the 20,000 levels:
✔ decodes correctly ✔ stored solution replays to a win in the app's own rule engine ✔ not already solved at start ✔ no duplicate (canonical hash) ✔ fits the on‑screen layout limits ✔ mystery pieces never on top at start ✔ mechanics appear only after their intro level ✔ row‑average difficulty strictly increases ✔ levels 1–10 dead‑end‑free.
Output: a CSV + summary report (difficulty chart per world) in `tools/out/`.

### 8.6 Storage and stars
Compact binary `assets/levels/{water,bird,nut,rope}.lvl` with an offset index, about 1.5 MB in total, loaded on demand. Stars: ★★★ ≤ par + small margin, ★★ ≤ par + larger margin, ★ otherwise. Using Smart Hint caps the level at ★★.
Daily challenges: a separate precomputed pool of 366 medium‑difficulty levels per world (chosen by date).

---

## 9. Extra features beyond the reference apps
1. **4 worlds in one** with shared coins, stars and achievements.
2. **Smart Hint**: the on‑device solver shows the *actual* best next move (glowing arrow).
3. **Dead‑End Detector**: when your position becomes unsolvable, Lumo tells you and offers a one‑tap **rewind to the last solvable move**. No reference app has this.
4. **Star Path constellation map** with a Nova boss at every 10th level and new scenes every 50 levels.
5. **Proven‑solvable promise** for all 20,000 levels, without boosters.
6. **No timers, no lives, no energy** — pure relaxing play.
7. **Color‑blind symbols, reduced motion, left‑handed layout, haptic levels.**
8. Daily challenge per world + streak calendar + 7‑day gift track (fixed rewards, no spin wheels or loot boxes).
9. **Style studio**: skins and backgrounds earned only by playing.
10. Replay any finished level to improve stars; resume a level after closing the app.
11. Achievements + statistics.

**Economy (no real money in v1):** +10 coins per level, +5 per extra star, +50 for a Nova; achievements and daily gifts give coins. Coins buy booster refills and Style items.

---

## 10. Audio — "high quality sound", 100 % original
- **SoundForge** (our own synthesizer, Kotlin) produces about 30 sound effects: pour gurgle (variable length), splash, cork pop, flask chime, 14 bird chirps (one voice per species), wing flaps, flock whoosh, nut ratchet, nut clink, bolt‑complete chime, rope swish / twang / peg pop, star dings ×3, coin collect, win fanfare, button tap, invalid bonk, hint sparkle, unlock, gift open.
- **5 ambient music loops** (menu + one per world, ~90 s each, seamless loops): soft pads, kalimba / marimba / harp plucks in pentatonic scales, gentle percussion. Encoded to AAC with macOS `afconvert`.
- Playback: SoundPool (low latency, pitch variation so repeats don't sound robotic) + a music player with crossfade between screens, ducking on win, pause in background, separate volume settings.
- Honest note: synthesized audio will sound polished and pleasant, and it carries zero license risk. If you later want studio‑grade music, the audio system takes drop‑in replacement files.

---

## 11. Branding assets
- **App icon:** adaptive icon (vector foreground + gradient background + monochrome layer for Android 13 themed icons). Design: a glossy tilted flask pouring rainbow‑layered liquid into a swirl that ends in a tiny Lumo spark, on a deep violet→magenta radial glow. Original, bold, readable at 48 dp.
- **Play Store graphics:** icon 512×512 PNG and feature graphic 1024×500 rendered by ArtForge; phone screenshots captured from the real device.
- **Fonts:** two free OFL fonts bundled for a game look — *Fredoka* (titles, buttons) and *Nunito* (body), about 0.5 MB, downloaded from the official `github.com/google/fonts` repository. **This download needs your OK (part of approving this plan).**

---

## 12. Google Play compliance checklist ("no violation")
- **Original IP:** our own name, mascot, art (all procedural), sounds (all synthesized) and level data. No competitor names, characters, artwork, screenshots or listing text copied. The store listing will not use other apps' titles.
- **Target API 37** (≥ 36 required for new apps since 31 Aug 2026).
- **`android:appCategory="game"`** so the portrait lock is kept on tablets and foldables (games are exempt from the Android 16/17 large‑screen orientation override). Layout still scales up nicely on tablets.
- Edge‑to‑edge (mandatory) and predictive back gesture supported.
- **No native libraries** → 16 KB page‑size rule met automatically.
- **No runtime permissions** in v1: only the normal, auto‑granted VIBRATE permission for haptics; no INTERNET until ads are added.
- **Data safety:** v1 collects and shares no data. When AdMob is added: update the Data safety form + privacy policy + add the UMP consent dialog (GDPR/US states).
- **Privacy policy URL:** Play Console also requires a public URL. You'll need to host the same `privacy.html` (e.g. GitHub Pages or Google Sites).
- **Target audience:** recommend declaring **13+** (content still rated "Everyone"). Because the art is cute, Play may still ask about appeal to children. If you choose to include under‑13s, the Families policy applies (certified ad SDKs only, no personalized ads).
- **No gambling‑like mechanics** (no spin wheel, no loot boxes); rewards are fixed.
- Store claims stay true ("5,000 levels in each of 4 worlds"); screenshots show real gameplay.
- Accessibility: touch targets ≥ 48 dp, color‑blind patterns, scalable text.

---

## 13. Testing and quality plan
**Automated (on the Mac):**
- Unit tests: rule engines (every mechanic), solvers, codec, economy, unlock logic (debug vs release behavior).
- Full 20,000‑level validation (section 8.5).
- Compose UI tests: splash → onboarding (no skip) → home tabs → settings → Terms/Privacy pages open and render → level 1 playable → win → level 2 unlocked → locked level shows the right dialog per build type.

**On the Realme device (USB):**
- Install debug and release (R8‑minified) builds; cold‑start time (`am start -W`); screenshots of every screen for visual review.
- Scripted play‑through of levels 1–10 in every world + random later levels + Nova levels.
- Frame pacing (`dumpsys gfxinfo` framestats) during pours, flock flights and particle bursts. **Target: no visible jank at the device's refresh rate.**
- Memory (`dumpsys meminfo`), 20,000‑event `monkey` stress test, logcat scan for crashes / ANRs / StrictMode.
- Rotation, backgrounding, low‑memory kill + resume, sound focus (phone call), dark/light system theme.
- Fix every issue found, then re‑run the full pass.

**Targets:** 0 crashes / ANRs; cold start to Home < 2.5 s; APK < 20 MB; every screen checked by screenshot.

> ⚠️ **The Realme device is not connected right now** (`adb devices` shows nothing). Before the testing step: plug it in, enable *Developer options → USB debugging*, and accept the "Allow USB debugging" prompt on the phone.

---

## 14. Build order (one phase, executed continuously after approval)
1. **Project setup:** modules `game-core` + `tools`, dependencies, minSdk 26, appCategory, edge‑to‑edge, fonts, theme tokens, navigation skeleton.
2. **game-core:** models, rule engines for all 4 worlds + mechanics, solvers, Smart Hint / dead‑end API, level codec, difficulty metrics, unit tests.
3. **LevelForge:** hand‑made levels 1–10 ×4, generator + difficulty curve, daily pools; full generation run (multi‑core, may take up to about an hour on this M5 Mac); validation report.
4. **Engine:** GameView loop, tweens, particles, render caches, shaders, layout solver, input.
5. **World renderers + controllers:** Aqua Lab → Nest Grove → Bolt Forge → Knot Harbor, each with tutorial, boosters, win flow. *Most of the time budget goes here (graphics quality).*
6. **App shell:** splash (system + animated), onboarding, Home + 4 tabs, Star Path map, pause / win / dialogs, Settings, Legal WebView screen, debug fake‑ad unlock.
7. **Content:** Terms & Privacy HTML, achievements, Style items, daily gifts, strings.
8. **Audio:** SoundForge synthesis → AAC, audio manager, haptics.
9. **Branding:** adaptive + themed icon, splash icon, ArtForge store graphics.
10. **Testing on the Realme** (section 13) → fix → re‑test → final debug + release builds.
11. **Hand‑off:** README (how to regenerate levels, add AdMob, change name/icon), store listing text draft, remaining checklist for Play Console.

---

## 15. Decisions included in this approval (my defaults — tell me to change any)
| # | Decision | Default |
|---|---|---|
| 1 | Game name | **Lumo Sort** (working title; run a quick trademark / Play search before publishing) |
| 2 | Engine | **Native Kotlin + Compose + custom 2D engine** (not Godot) |
| 3 | Release build, tapping a locked level | "Finish Level X first" + **Play Level X** (ad button appears once real ads exist) |
| 4 | Font download | Fredoka + Nunito (OFL) from github.com/google/fonts, ~0.5 MB |
| 5 | minSdk | 26 (Android 8.0) |
| 6 | Developer name / support email in Terms & Privacy | Placeholders for you to fill in |
| 7 | Release signing | Local release test builds use the debug key; your Play upload key stays yours to create and keep |

## 16. Honest limits
- Art is high‑quality **procedural vector art** (gradients, lighting, particles, shaders). It is not hand‑painted illustration like some reference screenshots. The plus side: it's unique, crisp at any resolution and tiny in size.
- Sounds and music are synthesized in‑house: pleasant and license‑safe, but not a live studio recording.
- Play Store upload, store listing, hosting the privacy URL and the Play upload key remain your steps; I'll prepare the materials.

---

## 17. Addendum (20 Nov 2026) — three more worlds and 3D art

Requested after the first build: add three more sorting games (analysed hands-on on the Realme: Loop Sort, a Triple Goods match-3D game and a bubble-fish sorting game) and raise the graphics to a 3D look using Godot.

| World | Original take | Rules (one line) | Levels |
|---|---|---|---|
| **Candy Loop** | Candy factory: glass candy canisters around a conveyor loop | Tap a canister → its top run of gummies rides the belt and drops into the first canister whose top matches (or an empty one). The belt has limited room. Win when every canister is one colour. | 5,000 (+366 daily) |
| **Lantern Market** | Night market of wooden cubbies with paper lanterns | Drag a treat to an empty slot in another cubby; three alike pop; empty fronts pull the next layer of stock forward; padlocked cubbies open after N matches. | 5,000 (+366 daily) |
| **Bubble Reef** | Coral reef: pearl shells request fish | Tap a fish: it swims to a shell that wants it, otherwise into the holding tray. Full shells close and the next request opens; tray fish jump in automatically. A tap that would overflow the tray is blocked (no fail state). | 5,000 (+366 daily) |

* Solvable without boosters, unique, harder row by row: proven for all 35,000 levels (`tools validate`). Market levels are generated **backwards from a finished board** so each ships with a known winning sequence (kept in `tools/solutions/`).
* Mechanic intro levels: Candy Loop — mystery candy L321, wrapped (sealed) canisters L861, tall canisters L1391. Lantern Market — deep stock L211, hidden stock L431, padlocked cubbies L1341. Bubble Reef — deep bubbles L121, hidden deep bubbles L421, smaller tray L1091.
* Boosters: +1 canister / +1 cubby / +1 tray slot; Smart Hint and Dead-End rewind work in all seven worlds.
* **3D art:** Godot 4.7.2 is used as an offline art studio (decision taken with the user: keeps the app native, fast and small). ~300 procedural 3D models are rendered to WebP sprites (2.2 MB): fish, birds, hex nuts with spin frames, threaded bolts, 24 market goods, gummy candies, push pins, brass screws, rocks. See `tools/godot/README.md`.
* QA: `tools/qa/qa.py` runs structure checks, a UI walkthrough, solver autoplay of levels in every world on the device, performance and a monkey stress test.
