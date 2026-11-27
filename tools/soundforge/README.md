# SoundForge — Lumo Sort audio generator

Every sound and music track in the game is synthesized from scratch by `soundforge.py`. The audio is 100 % original: no samples and no third-party licences.

- **Python 3 standard library only.** No numpy is needed.
- **Deterministic.** Fixed seeds, so each run gives the same files.
- **Music needs macOS.** It is encoded with the built-in `afconvert` tool.

## Regenerate

```bash
python3 tools/soundforge/soundforge.py                    # all SFX + all 7 music tracks (~20 s on an M-series Mac)
python3 tools/soundforge/soundforge.py --sfx-only         # < 1 s
python3 tools/soundforge/soundforge.py --music-only
python3 tools/soundforge/soundforge.py --only coin,water_pour,music_menu
python3 tools/soundforge/soundforge.py --build-dir /tmp/sf_build   # where intermediate music WAVs go
```

Output goes to `app/src/main/res/raw/`. Android resource IDs are `R.raw.<name>`.

## Formats

| Kind | Format | Level |
|---|---|---|
| SFX | 16-bit mono PCM WAV, 32 kHz (low latency for SoundPool) | Peak −1 dBFS (UI sounds −6, bird chirps −8, water_pour −4, achievement −3, belt_full −6, goods_pick −6, stock_advance −8) |
| Music | Stereo AAC `.m4a`, 32 kHz, 112 kbps, seamless loop | Peak −3 dBFS |

Every SFX is high-passed at 25 Hz (to remove DC) and has 1.5 ms fade-in and 10 ms fade-out ramps, so there are no clicks.

Music loops are made seamless like this:

1. The track is rendered with a 5 s tail.
2. That tail, which holds the ringing notes and reverb, is folded back onto the start.

The script prints the loop-boundary jump, which should be far below the typical sample step.

## Sound list

**UI:** `ui_tap`, `ui_back`, `ui_toggle`, `ui_popup`, `ui_error`

**Gameplay, general:** `select`, `invalid`, `undo`, `booster`, `hint`, `unlock`, `level_start`

**Aqua Lab:** `water_pour` (bubbly glugs + stream), `water_splash`, `water_cork`, `water_complete`

**Nest Grove:** `bird_chirp_1` … `bird_chirp_6` (six distinct voices), `bird_hop`, `bird_flap`, `bird_flyaway`

**Bolt Forge:** `nut_lift` (ratchet spin-up), `nut_drop` (ratchet + clink), `nut_clink`, `bolt_complete`

**Knot Harbor:** `rope_pick`, `rope_drop` (wooden peg), `rope_free` (Karplus-Strong twang), `rope_snip`

**Candy Loop:** `candy_pour` (cascade of tiny candy clicks), `candy_land` (glassy rattle in a jar), `belt_full` (soft rubbery bonk), `jar_done` (lid pop + sweet chime)

**Lantern Market:** `goods_pick` (soft lift pop), `goods_place` (light wooden tap), `goods_match` (three rising notes into a shimmer), `stock_advance` (wooden slide)

**Rewards:** `star_1`, `star_2`, `star_3`, `coin`, `win_fanfare`, `nova_fanfare`, `gift_open`, `achievement`

**Music (loops):**

| Track | Feel | Tempo | Key and instruments |
|---|---|---|---|
| `music_menu` | Dreamy night sky | 72 BPM | D major; warm pads, glockenspiel, kalimba |
| `music_water` | Underwater lab | 70 BPM | E minor; dark soft pads, kalimba, bubbles |
| `music_bird` | Dawn meadow | 92 BPM | G major; harp arpeggios, kalimba, airy pad |
| `music_nut` | Cozy workshop | 88 BPM | F major; marimba ostinato, vibes, clock ticks |
| `music_rope` | Sunset harbor | 76 BPM | A minor; warm pads, plucked guitar, harp, waves |
| `music_loop` | Candy factory groove | 100 BPM | C major; xylophone melody, bouncy staccato bass, glockenspiel, shaker, snaps, candy pops |
| `music_goods` | Lantern-lit night market | 78 BPM | A♭ major; Karplus-Strong plucked strings, kalimba, warm pad, brushed percussion, wind chimes |

New sounds are appended at the end of the `SFX` list, so the seeds (`1000 + index`) of every earlier sound are unchanged and their files regenerate byte-identically.

## How it works (short)

- **Plucked and struck instruments:** modal synthesis. Each instrument has its own partial ratios and decay times. Each partial is an exact damped sinusoid made with a cheap 2-pole resonator recursion.
- **Pads:** three detuned voices read from band-limited wavetables, with smooth attack and release, then low-passed.
- **Noise sounds** (whooshes, splashes, rustles, flaps): white noise through a biquad band-pass, low-pass or high-pass filter, with optional filter sweeps.
- **Bubbles:** rising-pitch sine blips. **Rope twang:** Karplus-Strong string.
- **Reverb:** Freeverb-style, 4 damped combs + 2 allpasses per channel. Left and right use slightly different delays for stereo width.
- **Composition:** seeded generators for chord pads, bass, arpeggios and pentatonic melodies (rhythm templates, chord tones on strong beats), plus per-track ambience.

## Note for playback code

The AAC encoder adds a few milliseconds of priming. For perfectly gapless loops on Android, use two `MediaPlayer`s chained with `setNextMediaPlayer`, or accept the tiny gap that `setLooping(true)` gives.
