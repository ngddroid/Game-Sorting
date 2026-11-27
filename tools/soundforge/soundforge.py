#!/usr/bin/env python3
"""
SoundForge — original procedural synthesizer for Lumo Sort.

Python 3 standard library only (no numpy). Fully deterministic (fixed seeds).

Outputs
  * SFX   : 16-bit mono PCM WAV, 32 kHz  ->  app/src/main/res/raw/<name>.wav
  * Music : stereo seamless loops, rendered to WAV in a build dir, then encoded to
            AAC (.m4a) with macOS `afconvert`  ->  app/src/main/res/raw/<name>.m4a

Usage
  python3 tools/soundforge/soundforge.py                 # everything
  python3 tools/soundforge/soundforge.py --sfx-only
  python3 tools/soundforge/soundforge.py --music-only
  python3 tools/soundforge/soundforge.py --only coin,water_pour,music_menu
  python3 tools/soundforge/soundforge.py --build-dir /tmp/sf_build
"""
import argparse
import math
import os
import random
import shutil
import struct  # noqa: F401  (kept for completeness / future use)
import subprocess
import sys
import tempfile
import time
import wave
from array import array
from multiprocessing import Pool

SR = 32000
TAU = 2.0 * math.pi
HERE = os.path.dirname(os.path.abspath(__file__))
PROJECT = os.path.dirname(os.path.dirname(HERE))
RAW_DIR = os.path.join(PROJECT, "app", "src", "main", "res", "raw")


# ----------------------------------------------------------------------------
# Basic helpers
# ----------------------------------------------------------------------------

def zeros(n):
    return array("f", bytes(4 * int(n)))


def mtof(m):
    return 440.0 * 2.0 ** ((m - 69) / 12.0)


def db(x):
    return 10.0 ** (x / 20.0)


# ----------------------------------------------------------------------------
# Instruments
# ----------------------------------------------------------------------------

# Modal partial sets: (frequency ratio, amplitude, t60 seconds)
INST = {
    "marimba": ([(1.0, 1.0, 1.0), (3.93, 0.30, 0.22), (9.84, 0.08, 0.06)], 1.0),
    "kalimba": ([(1.0, 1.0, 1.6), (5.4, 0.22, 0.20), (11.7, 0.05, 0.06)], 1.0),
    "harp": ([(1.0, 1.0, 1.8), (2.0, 0.42, 1.1), (3.0, 0.20, 0.6), (4.0, 0.09, 0.35), (5.0, 0.04, 0.2)], 0.9),
    "glock": ([(1.0, 1.0, 1.5), (2.76, 0.30, 0.5), (5.40, 0.12, 0.2), (8.93, 0.05, 0.1)], 0.8),
    "vibes": ([(1.0, 1.0, 2.4), (4.0, 0.25, 0.6), (10.0, 0.05, 0.12)], 0.9),
    "bass": ([(1.0, 1.0, 2.2), (2.0, 0.30, 0.9), (3.0, 0.10, 0.4)], 1.0),
    "guitar": ([(1.0, 1.0, 2.2), (2.0, 0.55, 1.4), (3.0, 0.32, 0.8), (4.0, 0.16, 0.5), (5.0, 0.08, 0.32), (6.0, 0.04, 0.2)], 0.8),
    "bell": ([(1.0, 1.0, 1.2), (2.0, 0.35, 0.7), (2.76, 0.28, 0.5), (5.40, 0.14, 0.22), (8.93, 0.06, 0.1)], 0.8),
    "metal": ([(1.0, 1.0, 0.35), (1.59, 0.55, 0.25), (2.14, 0.40, 0.18), (2.65, 0.25, 0.12), (3.90, 0.12, 0.08)], 1.0),
    "coinbell": ([(1.0, 1.0, 0.45), (2.0, 0.25, 0.25), (3.0, 0.10, 0.12), (4.2, 0.06, 0.06)], 1.0),
    "wood": ([(1.0, 1.0, 0.14), (2.4, 0.40, 0.06), (4.1, 0.18, 0.03)], 1.0),
    "tick": ([(1.0, 1.0, 0.03), (1.48, 0.6, 0.02), (2.13, 0.35, 0.012)], 1.0),
}


def modal(bus, t0, freq, partials, vel=1.0, damp_after=None, damp_t60=0.06, cut=0.85):
    """Sum of exponentially decaying sinusoids via 2-pole resonator recursion (cheap & exact)."""
    s0 = int(t0 * SR)
    nb = len(bus)
    if s0 < 0 or s0 >= nb - 2:
        return
    cosf = math.cos
    sinf = math.sin
    for ratio, amp, t60 in partials:
        f = freq * ratio
        if f >= SR * 0.45 or amp <= 0.0:
            continue
        w = TAU * f / SR
        n = int(t60 * SR * cut)
        m = n if damp_after is None else min(n, int(damp_after * SR))
        r = 10.0 ** (-3.0 / (t60 * SR))
        c1 = 2.0 * r * cosf(w)
        c2 = r * r
        y2 = 0.0
        y1 = amp * vel * r * sinf(w)
        end = min(nb, s0 + m)
        for i in range(s0 + 1, end):
            bus[i] += y1
            y = c1 * y1 - c2 * y2
            y2 = y1
            y1 = y
        if m < n and end < nb:
            r2 = 10.0 ** (-3.0 / (damp_t60 * SR))
            # rescale state so the recursion continues smoothly with faster decay
            c1 = 2.0 * r2 * cosf(w)
            c2 = r2 * r2
            end2 = min(nb, end + int(damp_t60 * SR))
            for i in range(end, end2):
                bus[i] += y1
                y = c1 * y1 - c2 * y2
                y2 = y1
                y1 = y


def play(bus, t0, midi_or_freq, inst, vel, is_freq=False, **kw):
    partials, gain = INST[inst]
    f = midi_or_freq if is_freq else mtof(midi_or_freq)
    modal(bus, t0, f, partials, vel * gain, **kw)


# Wavetables (single cycle, band limited)
TS = 4096
TM = TS - 1


def make_table(harmonics):
    t = zeros(TS)
    for i in range(TS):
        x = TAU * i / TS
        s = 0.0
        for h, a in harmonics:
            s += a * math.sin(h * x)
        t[i] = s
    pk = max(abs(v) for v in t) or 1.0
    for i in range(TS):
        t[i] /= pk
    return t


TABLES = {
    "soft": make_table([(h, (1.0 / h) ** 1.25) for h in range(1, 9)]),
    "warm": make_table([(1, 1.0), (2, 0.35), (3, 0.18), (4, 0.08), (5, 0.04)]),
    "airy": make_table([(1, 1.0), (2, 0.15), (3, 0.25), (5, 0.08)]),
    "sine": make_table([(1, 1.0)]),
}


def pad(bus, t0, dur, freq, vel, table="warm", attack=1.0, release=1.6, detune=(-7.0, 0.0, 7.0), seed=0):
    """Three detuned wavetable voices with smooth attack / release."""
    t = TABLES[table]
    s0 = int(t0 * SR)
    attack = min(attack, dur * 0.8)
    sus_n = int(dur * SR)
    a_n = max(1, int(attack * SR))
    r_n = max(1, int(release * SR))
    end = min(len(bus), s0 + sus_n + r_n)
    rnd = random.Random(seed)
    i0, i1, i2 = [TS * freq * 2.0 ** (c / 1200.0) / SR for c in detune]
    p0, p1, p2 = rnd.random() * TS, rnd.random() * TS, rnd.random() * TS
    g = vel / 3.0
    for k in range(end - s0):
        if k < a_n:
            e = k / a_n
            e = e * e * (3.0 - 2.0 * e)
        elif k < sus_n:
            e = 1.0
        else:
            x = 1.0 - (k - sus_n) / r_n
            e = x * x if x > 0.0 else 0.0
        s = t[int(p0) & TM] + t[int(p1) & TM] + t[int(p2) & TM]
        p0 += i0
        p1 += i1
        p2 += i2
        bus[s0 + k] += s * e * g


def tone(bus, t0, dur, ffn, amp, harm=((1, 1.0),), attack=0.005, release=0.02, decay=None, envfn=None):
    """Swept oscillator: ffn(x) gives the frequency for normalized time x in [0,1)."""
    s0 = int(t0 * SR)
    n = max(1, int(dur * SR))
    end = min(len(bus), s0 + n)
    a_n = max(1, int(attack * SR))
    r_n = max(1, int(release * SR))
    kdec = 10.0 ** (-3.0 / (decay * SR)) if decay else 1.0
    ph = 0.0
    g = amp
    sinf = math.sin
    for k in range(end - s0):
        x = k / n
        ph += TAU * ffn(x) / SR
        if k < a_n:
            e = k / a_n
        elif k > n - r_n:
            e = (n - k) / r_n
            if e < 0.0:
                e = 0.0
        else:
            e = 1.0
        if envfn is not None:
            e *= envfn(x)
        s = 0.0
        for h, a in harm:
            s += a * sinf(h * ph)
        bus[s0 + k] += s * e * g
        g *= kdec


def exp_sweep(f0, f1):
    lr = math.log(f1 / f0)
    return lambda x: f0 * math.exp(lr * x)


def biquad(kind, f, q):
    w0 = TAU * f / SR
    cw = math.cos(w0)
    sw = math.sin(w0)
    alpha = sw / (2.0 * q)
    if kind == "bp":
        b0, b1, b2 = alpha, 0.0, -alpha
    elif kind == "lp":
        b0, b1, b2 = (1 - cw) / 2.0, 1 - cw, (1 - cw) / 2.0
    else:  # hp
        b0, b1, b2 = (1 + cw) / 2.0, -(1 + cw), (1 + cw) / 2.0
    a0 = 1.0 + alpha
    return b0 / a0, b1 / a0, b2 / a0, (-2.0 * cw) / a0, (1.0 - alpha) / a0


def nburst(bus, t0, dur, amp, rng, kind="bp", f=1000.0, q=0.8, f_end=None,
           attack=0.003, release=0.02, decay=None, envfn=None):
    """Biquad-filtered white noise burst, with optional exponential filter sweep."""
    s0 = int(t0 * SR)
    n = max(1, int(dur * SR))
    end = min(len(bus), s0 + n)
    a_n = max(1, int(attack * SR))
    r_n = max(1, int(release * SR))
    kdec = 10.0 ** (-3.0 / (decay * SR)) if decay else 1.0
    lf = math.log(f_end / f) if f_end else 0.0
    rnd = rng.random
    x1 = x2 = y1 = y2 = 0.0
    b0, b1, b2, a1, a2 = biquad(kind, min(f, SR * 0.45), q)
    g = amp
    for k in range(end - s0):
        if f_end and (k & 15) == 0:
            fc = f * math.exp(lf * k / n)
            b0, b1, b2, a1, a2 = biquad(kind, min(fc, SR * 0.45), q)
        x = rnd() * 2.0 - 1.0
        y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = x
        y2 = y1
        y1 = y
        if k < a_n:
            e = k / a_n
        elif k > n - r_n:
            e = (n - k) / r_n
            if e < 0.0:
                e = 0.0
        else:
            e = 1.0
        if envfn is not None:
            e *= envfn(k / n)
        bus[s0 + k] += y * e * g
        g *= kdec


def bubble(bus, t0, f0, dur, amp, rise=2.0):
    """Rising-pitch sine blip — the classic sound of an air bubble."""
    s0 = int(t0 * SR)
    n = max(1, int(dur * SR))
    end = min(len(bus), s0 + n)
    lr = math.log(rise)
    ph = 0.0
    sinf = math.sin
    expf = math.exp
    for k in range(end - s0):
        x = k / n
        ph += TAU * f0 * expf(lr * x) / SR
        if x < 0.15:
            e = sinf(0.5 * math.pi * x / 0.15) ** 2
        else:
            e = ((1.0 - x) / 0.85) ** 1.5
        bus[s0 + k] += sinf(ph) * e * amp


def ks_pluck(bus, t0, freq, dur, amp, rng, decay=0.996):
    """Karplus-Strong plucked string."""
    N = max(2, int(SR / freq))
    line = [rng.random() * 2.0 - 1.0 for _ in range(N)]
    for _ in range(2):
        line = [(line[i] + line[i - 1]) * 0.5 for i in range(N)]
    mean = sum(line) / N
    line = [v - mean for v in line]
    s0 = int(t0 * SR)
    n = int(dur * SR)
    end = min(len(bus), s0 + n)
    fade_n = int(0.03 * SR)
    idx = 0
    for k in range(end - s0):
        cur = line[idx]
        j = idx + 1
        if j == N:
            j = 0
        line[idx] = decay * 0.5 * (cur + line[j])
        idx = j
        e = 1.0
        if k > n - fade_n:
            e = (n - k) / fade_n
        bus[s0 + k] += cur * amp * e


def lowpass(bus, cutoff, passes=1):
    a = 1.0 - math.exp(-TAU * cutoff / SR)
    for _ in range(passes):
        y = 0.0
        for i in range(len(bus)):
            y += a * (bus[i] - y)
            bus[i] = y


def highpass(bus, cutoff):
    a = math.exp(-TAU * cutoff / SR)
    y = 0.0
    xp = 0.0
    for i in range(len(bus)):
        x = bus[i]
        y = a * (y + x - xp)
        xp = x
        bus[i] = y


# ----------------------------------------------------------------------------
# Reverb (Freeverb-style: parallel damped combs + series allpasses)
# ----------------------------------------------------------------------------
_S = SR / 44100.0
COMBS_L = [int(d * _S) for d in (1116, 1188, 1277, 1356)]
COMBS_R = [int((d + 23) * _S) for d in (1116, 1188, 1277, 1356)]
APS_L = [int(d * _S) for d in (556, 441)]
APS_R = [int((d + 23) * _S) for d in (556, 441)]


def reverb(inp, combs, aps, fb=0.84, damp=0.3):
    n = len(inp)
    out = zeros(n)
    d1 = 1.0 - damp
    for d in combs:
        buf = [0.0] * d
        idx = 0
        filt = 0.0
        for i in range(n):
            o = buf[idx]
            filt = o * d1 + filt * damp
            buf[idx] = inp[i] + filt * fb
            out[i] += o
            idx += 1
            if idx == d:
                idx = 0
    scale = 1.0 / len(combs)
    for i in range(n):
        out[i] *= scale
    for d in aps:
        buf = [0.0] * d
        idx = 0
        for i in range(n):
            bo = buf[idx]
            v = out[i]
            buf[idx] = v + bo * 0.5
            out[i] = bo - v
            idx += 1
            if idx == d:
                idx = 0
    return out


# ----------------------------------------------------------------------------
# Post-processing & IO
# ----------------------------------------------------------------------------

def finish_sfx(b, level_db):
    highpass(b, 25.0)
    n = len(b)
    fi = int(0.0015 * SR)
    fo = int(0.010 * SR)
    for i in range(min(fi, n)):
        b[i] *= i / fi
    for i in range(min(fo, n)):
        b[n - 1 - i] *= i / fo
    pk = 0.0
    for v in b:
        if v != v:
            raise ValueError("NaN in buffer")
        a = -v if v < 0 else v
        if a > pk:
            pk = a
    if pk <= 0:
        raise ValueError("silent buffer")
    g = db(level_db) / pk
    for i in range(n):
        b[i] *= g
    return b


def to_pcm16(samples):
    out = array("h", [0]) * len(samples)
    for i, v in enumerate(samples):
        x = int(v * 32767.0 + (0.5 if v >= 0 else -0.5))
        if x > 32767:
            x = 32767
        elif x < -32767:
            x = -32767
        out[i] = x
    if sys.byteorder == "big":
        out.byteswap()
    return out


def write_wav(path, data, channels=1):
    pcm = to_pcm16(data)
    with wave.open(path, "wb") as w:
        w.setnchannels(channels)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())


# ----------------------------------------------------------------------------
# SFX definitions
# ----------------------------------------------------------------------------
UI = -6.0
FX = -1.0
CHIRP = -8.0   # pure tones are perceptually loud: keep chirps gentle
SOFT = -4.0    # frequent / sustained gameplay sounds


def sfx_ui_tap(r):
    b = zeros(0.08 * SR)
    tone(b, 0, 0.05, lambda x: 1100 * (1 - 0.35 * x), 1.0, harm=((1, 1.0), (2, 0.15)), attack=0.002, decay=0.045)
    nburst(b, 0, 0.004, 0.15, r, kind="hp", f=4000, q=0.7, attack=0.0005, release=0.002)
    return b


def sfx_ui_back(r):
    b = zeros(0.16 * SR)
    tone(b, 0.0, 0.06, lambda x: 760, 1.0, harm=((1, 1.0), (2, 0.12)), attack=0.003, decay=0.07)
    tone(b, 0.055, 0.08, lambda x: 560, 0.9, harm=((1, 1.0), (2, 0.12)), attack=0.003, decay=0.08)
    return b


def sfx_ui_toggle(r):
    b = zeros(0.1 * SR)
    tone(b, 0, 0.07, exp_sweep(520, 830), 1.0, harm=((1, 1.0), (2, 0.18)), attack=0.003, decay=0.08)
    return b


def sfx_ui_popup(r):
    b = zeros(0.26 * SR)
    tone(b, 0, 0.16, exp_sweep(320, 980), 0.8, harm=((1, 1.0), (2, 0.1)), attack=0.004, decay=0.15)
    play(b, 0.05, 1320.0, "glock", 0.3, is_freq=True)
    return b


def sfx_ui_error(r):
    b = zeros(0.26 * SR)
    tri = ((1, 1.0), (3, 0.11), (5, 0.04))
    tone(b, 0.0, 0.1, lambda x: 233, 1.0, harm=tri, attack=0.003, decay=0.12)
    tone(b, 0.11, 0.12, lambda x: 196, 1.0, harm=tri, attack=0.003, decay=0.12)
    return b


def sfx_select(r):
    b = zeros(0.4 * SR)
    modal(b, 0.0, 1568.0, [(1, 1.0, 0.35), (2.76, 0.25, 0.12), (5.4, 0.08, 0.05)], 0.6)
    tone(b, 0.0, 0.08, exp_sweep(600, 900), 0.2, attack=0.004, decay=0.08)
    return b


def sfx_invalid(r):
    b = zeros(0.3 * SR)
    tone(b, 0.0, 0.18, exp_sweep(200, 140), 1.0, harm=((1, 1.0), (2, 0.2)), attack=0.002, decay=0.12)
    nburst(b, 0.0, 0.05, 0.6, r, kind="lp", f=400, q=0.7, attack=0.001, decay=0.03)
    tone(b, 0.07, 0.16, exp_sweep(170, 120), 0.6, harm=((1, 1.0), (2, 0.2)), attack=0.002, decay=0.1)
    return b


def sfx_undo(r):
    b = zeros(0.26 * SR)
    tone(b, 0.0, 0.18, exp_sweep(900, 450), 0.7, harm=((1, 1.0), (2, 0.15)), attack=0.004, decay=0.16)
    nburst(b, 0.0, 0.15, 0.5, r, kind="bp", f=3000, f_end=800, q=1.0, attack=0.04, release=0.05)
    return b


def sfx_booster(r):
    b = zeros(0.8 * SR)
    notes = [84, 88, 91, 96, 100]
    for i, m in enumerate(notes):
        play(b, i * 0.06, m, "glock", 0.55 - i * 0.06)
    nburst(b, 0.0, 0.5, 0.12, r, kind="hp", f=6000, q=0.7, attack=0.15, release=0.25)
    return b


def sfx_hint(r):
    b = zeros(0.75 * SR)
    play(b, 0.0, 93, "glock", 0.6)
    play(b, 0.12, 100, "glock", 0.5)
    for i in range(8):
        play(b, 0.05 + i * 0.05 + r.random() * 0.02, 2600 + r.random() * 1800, "glock", 0.06, is_freq=True)
    return b


def sfx_unlock(r):
    b = zeros(0.95 * SR)
    for t in (0.0, 0.06):
        nburst(b, t, 0.012, 0.6, r, kind="hp", f=2500, q=0.7, attack=0.0005, decay=0.006)
        play(b, t, 2400.0 - t * 2000, "tick", 0.5, is_freq=True)
    play(b, 0.14, 84, "bell", 0.55)
    play(b, 0.14, 91, "bell", 0.4)
    play(b, 0.20, 88, "bell", 0.45)
    return b


def sfx_level_start(r):
    b = zeros(1.2 * SR)
    nburst(b, 0.0, 0.4, 0.5, r, kind="bp", f=400, f_end=2400, q=0.9, attack=0.2, release=0.15)
    for i, m in enumerate((72, 76, 79)):
        play(b, 0.25 + i * 0.03, m, "glock", 0.4)
    return b


def sfx_water_pour(r):
    b = zeros(0.6 * SR)
    nburst(b, 0.0, 0.55, 0.22, r, kind="bp", f=1100, q=0.9, attack=0.04, release=0.12,
           envfn=lambda x: 0.75 + 0.25 * math.sin(TAU * 7.0 * x))
    t = 0.02
    while t < 0.47:
        f0 = 220 + r.random() * 200
        d = 0.05 + r.random() * 0.03
        bubble(b, t, f0, d, 0.7 + r.random() * 0.3, rise=1.8 + r.random() * 0.6)
        t += 0.045 + r.random() * 0.035
    return b


def sfx_water_splash(r):
    b = zeros(0.4 * SR)
    nburst(b, 0.0, 0.3, 1.0, r, kind="bp", f=2200, f_end=700, q=0.8, attack=0.002, decay=0.18)
    nburst(b, 0.0, 0.08, 0.5, r, kind="lp", f=600, q=0.7, attack=0.002, decay=0.05)
    for _ in range(6):
        bubble(b, 0.03 + r.random() * 0.22, 500 + r.random() * 700, 0.03 + r.random() * 0.02, 0.3, rise=1.9)
    return b


def sfx_water_cork(r):
    b = zeros(0.18 * SR)
    tone(b, 0.0, 0.03, exp_sweep(1300, 350), 1.0, attack=0.001, decay=0.025)
    nburst(b, 0.0, 0.015, 0.5, r, kind="bp", f=1800, q=1.0, attack=0.0005, decay=0.01)
    modal(b, 0.004, 310.0, [(1, 1.0, 0.12), (2.1, 0.3, 0.05)], 0.4)
    return b


def sfx_water_complete(r):
    b = zeros(1.15 * SR)
    for i, (f, v) in enumerate(((1046.5, 0.7), (1318.5, 0.65), (1568.0, 0.6), (2093.0, 0.55))):
        modal(b, i * 0.07, f, [(1, 1.0, 1.2), (2.76, 0.3, 0.45), (5.4, 0.12, 0.2), (8.93, 0.05, 0.1)], v)
    nburst(b, 0.0, 0.6, 0.05, r, kind="hp", f=7000, q=0.7, attack=0.1, release=0.35)
    for _ in range(6):
        play(b, 0.2 + r.random() * 0.6, 2600 + r.random() * 1600, "glock", 0.08, is_freq=True)
    return b


CHIRP_H = ((1, 1.0), (2, 0.12))


def sfx_bird_chirp_1(r):
    b = zeros(0.2 * SR)
    tone(b, 0.0, 0.07, exp_sweep(2600, 3900), 1.0, harm=CHIRP_H, attack=0.006, release=0.02)
    tone(b, 0.09, 0.08, exp_sweep(2800, 4200), 0.9, harm=CHIRP_H, attack=0.006, release=0.025)
    return b


def sfx_bird_chirp_2(r):
    b = zeros(0.25 * SR)
    d = 0.22
    tone(b, 0.0, d, lambda x: 4100 * math.exp(math.log(0.68) * x) * (1 + 0.05 * math.sin(TAU * 28 * x * d)),
         1.0, harm=CHIRP_H, attack=0.01, release=0.06)
    return b


def sfx_bird_chirp_3(r):
    b = zeros(0.24 * SR)
    for i, (f0, f1) in enumerate(((3300, 3700), (3300, 3700), (3600, 4100))):
        tone(b, i * 0.075, 0.045, exp_sweep(f0, f1), 1.0 - i * 0.08, harm=CHIRP_H, attack=0.005, release=0.015)
    return b


def sfx_bird_chirp_4(r):
    b = zeros(0.33 * SR)
    d = 0.3
    tone(b, 0.0, d, lambda x: (3200 - 300 * x) + 450 * math.sin(TAU * 32 * x * d), 0.9,
         harm=CHIRP_H, attack=0.01, release=0.08)
    return b


def sfx_bird_chirp_5(r):
    b = zeros(0.17 * SR)
    tone(b, 0.0, 0.14, lambda x: 2200 + 1400 * math.sin(math.pi * x) ** 1.5 + 400 * x, 1.0,
         harm=CHIRP_H, attack=0.008, release=0.03)
    return b


def sfx_bird_chirp_6(r):
    b = zeros(0.34 * SR)
    soft = ((1, 1.0), (2, 0.3), (3, 0.1))
    tone(b, 0.0, 0.12, exp_sweep(1600, 1750), 0.9, harm=soft, attack=0.015, release=0.03)
    tone(b, 0.13, 0.17, exp_sweep(2000, 2500), 1.0, harm=soft, attack=0.015, release=0.06)
    return b


def flap(b, t, amp, r):
    nburst(b, t, 0.06, amp, r, kind="bp", f=600, q=0.7, attack=0.008, decay=0.05)
    nburst(b, t, 0.04, amp * 0.5, r, kind="lp", f=1200, q=0.7, attack=0.005, decay=0.03)


def sfx_bird_hop(r):
    b = zeros(0.2 * SR)
    flap(b, 0.0, 0.8, r)
    flap(b, 0.05, 0.6, r)
    play(b, 0.1, 1800.0, "tick", 0.2, is_freq=True)
    return b


def sfx_bird_flap(r):
    b = zeros(0.42 * SR)
    for i in range(5):
        flap(b, i * 0.075, 0.9 - i * 0.07, r)
    return b


def sfx_bird_flyaway(r):
    b = zeros(0.88 * SR)
    nburst(b, 0.0, 0.8, 0.6, r, kind="bp", f=350, f_end=2200, q=0.8, attack=0.01, release=0.05,
           envfn=lambda x: math.sin(math.pi * x) ** 1.5)
    for i in range(6):
        flap(b, i * 0.075, 0.8 * (1 - i * 0.13), r)
    tone(b, 0.02, 0.07, exp_sweep(2600, 3900), 0.35, harm=CHIRP_H, attack=0.006, release=0.02)
    return b


def ratchet(b, r, t_start, t_end, i0, i1, f0, f1, vel=0.5):
    t = t_start
    while t < t_end:
        x = (t - t_start) / (t_end - t_start)
        f = f0 + (f1 - f0) * x
        play(b, t, f, "tick", vel, is_freq=True)
        nburst(b, t, 0.003, 0.15, r, kind="hp", f=3000, q=0.7, attack=0.0003, release=0.001)
        t += i0 + (i1 - i0) * x


def sfx_nut_lift(r):
    b = zeros(0.38 * SR)
    ratchet(b, r, 0.0, 0.33, 0.032, 0.018, 2600, 3400)
    tone(b, 0.0, 0.34, exp_sweep(300, 520), 0.08, attack=0.03, release=0.06)
    return b


def sfx_nut_drop(r):
    b = zeros(0.78 * SR)
    ratchet(b, r, 0.0, 0.33, 0.018, 0.04, 3400, 2600)
    play(b, 0.36, 1900.0, "metal", 0.9, is_freq=True)
    nburst(b, 0.36, 0.02, 0.25, r, kind="lp", f=900, q=0.7, attack=0.001, decay=0.015)
    return b


def sfx_nut_clink(r):
    b = zeros(0.28 * SR)
    play(b, 0.0, 2300.0, "metal", 1.0, is_freq=True)
    nburst(b, 0.0, 0.004, 0.2, r, kind="hp", f=4000, q=0.7, attack=0.0003, release=0.002)
    return b


def sfx_bolt_complete(r):
    b = zeros(1.15 * SR)
    for i, f in enumerate((1568.0, 2349.3, 3136.0)):
        modal(b, i * 0.06, f, [(1, 1.0, 1.0), (2.0, 0.4, 0.6), (2.76, 0.3, 0.4), (5.4, 0.15, 0.2), (8.93, 0.06, 0.1)], 0.7 - i * 0.12)
    nburst(b, 0.0, 0.6, 0.05, r, kind="hp", f=6500, q=0.7, attack=0.08, release=0.35)
    return b


def sfx_rope_pick(r):
    b = zeros(0.27 * SR)
    walk = [0.5]
    for _ in range(64):
        walk.append(min(1.0, max(0.15, walk[-1] + (r.random() - 0.5) * 0.5)))
    nburst(b, 0.0, 0.22, 0.6, r, kind="bp", f=1400, q=0.6, attack=0.02, release=0.06,
           envfn=lambda x: walk[int(x * 64)])
    creak_h = ((1, 1.0), (2, 0.6), (3, 0.5), (4, 0.3), (5, 0.2))
    d = 0.18
    tone(b, 0.02, d, lambda x: 150 + 12 * math.sin(TAU * 3 * x), 0.25, harm=creak_h, attack=0.02, release=0.05,
         envfn=lambda x: (0.5 + 0.5 * math.sin(TAU * 35 * x * d)) ** 4)
    return b


def sfx_rope_drop(r):
    b = zeros(0.22 * SR)
    play(b, 0.0, 420.0, "wood", 1.0, is_freq=True)
    tone(b, 0.0, 0.09, exp_sweep(170, 105), 0.6, attack=0.001, decay=0.07)
    nburst(b, 0.0, 0.01, 0.3, r, kind="lp", f=1500, q=0.7, attack=0.0005, decay=0.006)
    return b


def sfx_rope_free(r):
    b = zeros(0.85 * SR)
    ks_pluck(b, 0.0, 196.0, 0.8, 0.9, r, decay=0.997)
    ks_pluck(b, 0.03, 294.0, 0.7, 0.35, r, decay=0.996)
    return b


def sfx_rope_snip(r):
    b = zeros(0.18 * SR)
    nburst(b, 0.0, 0.045, 0.1, r, kind="bp", f=5000, q=0.8, attack=0.005, release=0.01)
    for t, f in ((0.0, 4600.0), (0.045, 4200.0)):
        nburst(b, t, 0.012, 1.0, r, kind="hp", f=3500, q=0.7, attack=0.0003, decay=0.006)
        modal(b, t, f, [(1, 1.0, 0.06), (1.4, 0.5, 0.04)], 0.3)
    return b


def star_ding(r, f):
    b = zeros(0.95 * SR)
    modal(b, 0.0, f, [(1, 1.0, 1.0), (2.76, 0.3, 0.4), (5.4, 0.12, 0.18), (8.93, 0.05, 0.08)], 0.8)
    modal(b, 0.02, f * 2, [(1, 1.0, 0.5)], 0.15)
    nburst(b, 0.0, 0.4, 0.03, r, kind="hp", f=7000, q=0.7, attack=0.05, release=0.25)
    return b


def sfx_star_1(r):
    return star_ding(r, 1046.5)


def sfx_star_2(r):
    return star_ding(r, 1318.5)


def sfx_star_3(r):
    return star_ding(r, 1568.0)


def sfx_coin(r):
    b = zeros(0.5 * SR)
    play(b, 0.0, 987.8, "coinbell", 0.8, is_freq=True, damp_after=0.07)
    play(b, 0.07, 1318.5, "coinbell", 1.0, is_freq=True)
    return b


def chord_pad(b, t, dur, notes, vel, table="warm"):
    for i, m in enumerate(notes):
        pad(b, t, dur, mtof(m), vel, table=table, attack=0.12, release=0.35, seed=i + 7)


def sfx_win_fanfare(r):
    b = zeros(1.65 * SR)
    for i, m in enumerate((72, 76, 79, 84)):
        play(b, i * 0.1, m, "marimba", 0.8)
        play(b, i * 0.1, m + 12, "glock", 0.3)
    t = 0.45
    for m in (72, 76, 79, 84, 88):
        play(b, t, m, "glock", 0.35)
        play(b, t, m, "marimba", 0.4)
    chord_pad(b, t, 0.75, (60, 64, 67, 72), 0.25)
    for _ in range(6):
        play(b, 0.55 + r.random() * 0.7, mtof(r.choice((96, 100, 103, 108))), "glock", 0.07, is_freq=True)
    return b


def sfx_nova_fanfare(r):
    b = zeros(2.25 * SR)
    for i, m in enumerate((60, 67, 72, 76, 79, 84, 88)):
        play(b, i * 0.08, m, "marimba", 0.75)
        play(b, i * 0.08, m + 12, "glock", 0.25)
    t = 0.6
    for m in (72, 76, 79, 84, 88, 91):
        play(b, t, m, "glock", 0.3)
        play(b, t, m, "marimba", 0.35)
    play(b, t, 48, "bass", 0.8)
    chord_pad(b, t, 1.2, (48, 60, 64, 67, 72, 76), 0.25)
    tone(b, t, 0.7, exp_sweep(65, 45), 0.5, attack=0.004, decay=0.6)
    for _ in range(12):
        play(b, 0.6 + r.random() * 1.2, mtof(r.choice((96, 98, 100, 103, 105, 108))), "glock", 0.06, is_freq=True)
    nburst(b, 0.6, 1.2, 0.04, r, kind="hp", f=7000, q=0.7, attack=0.1, release=0.6)
    return b


def sfx_gift_open(r):
    b = zeros(1.0 * SR)
    tone(b, 0.0, 0.03, exp_sweep(1100, 380), 0.6, attack=0.001, decay=0.03)
    pent = [0, 2, 4, 7, 9]
    for i in range(14):
        m = 84 + pent[i % 5] + 12 * (i // 5)
        play(b, 0.05 + i * 0.04, m, "glock", 0.25 + 0.15 * (i / 13.0))
    nburst(b, 0.05, 0.8, 0.06, r, kind="hp", f=6000, q=0.7, attack=0.2, release=0.4)
    return b


def sfx_achievement(r):
    b = zeros(1.2 * SR)
    brass = tuple((h, 1.0 / h ** 1.1) for h in range(1, 7))
    seq = ((79, 0.0, 0.12), (84, 0.12, 0.12), (88, 0.24, 0.12), (91, 0.36, 0.7))
    for m, t, d in seq:
        f = mtof(m)
        if d > 0.5:
            tone(b, t, d, lambda x, f=f, d=d: f * (1 + 0.004 * math.sin(TAU * 5 * x * d) * min(1.0, x * 3)),
                 0.45, harm=brass, attack=0.015, release=0.25)
        else:
            tone(b, t, d, lambda x, f=f: f, 0.45, harm=brass, attack=0.015, release=0.05)
        play(b, t, m, "glock", 0.3)
    return b



# ---- Candy Loop / Lantern Market additions (appended; existing sounds unchanged) ----

def candy_click(b, t, f, vel, r):
    """One tiny hard-candy click: short bright modal ping + a whisper of noise."""
    modal(b, t, f, [(1.0, 1.0, 0.045), (2.32, 0.45, 0.025), (4.1, 0.2, 0.012)], vel)
    nburst(b, t, 0.004, 0.25 * vel, r, kind="hp", f=5000, q=0.7, attack=0.0003, release=0.002)


def sfx_candy_pour(r):
    b = zeros(0.62 * SR)
    # soft rolling bed under the cascade
    nburst(b, 0.0, 0.55, 0.05, r, kind="bp", f=3200, q=0.6, attack=0.05, release=0.18,
           envfn=lambda x: math.sin(math.pi * min(1.0, x * 1.1)) ** 0.8)
    t = 0.0
    while t < 0.5:
        x = t / 0.5
        f = 2600 + r.random() * 2600
        vel = (0.55 + 0.45 * r.random()) * (1.0 - 0.6 * x)
        candy_click(b, t, f, vel, r)
        t += 0.008 + 0.02 * (x ** 1.5) + r.random() * 0.012   # dense start, thinning out
    for i in range(4):  # a few bigger gumballs bouncing
        candy_click(b, 0.08 + i * 0.1 + r.random() * 0.03, 1700 + r.random() * 500, 0.8 - i * 0.12, r)
    return b


def sfx_candy_land(r):
    b = zeros(0.3 * SR)
    for i in range(9):
        t = i * 0.022 + r.random() * 0.015
        candy_click(b, t, 1900 + r.random() * 1600, (0.9 - i * 0.08) * (0.7 + 0.3 * r.random()), r)
    modal(b, 0.0, 1180.0, [(1.0, 1.0, 0.22), (2.71, 0.35, 0.12), (5.1, 0.12, 0.05)], 0.18)  # glass jar body
    lowpass(b, 7000)
    return b


def sfx_belt_full(r):
    b = zeros(0.25 * SR)
    lr = math.log(135.0 / 230.0)
    tone(b, 0.0, 0.2, lambda x: 230.0 * math.exp(lr * x) * (1.0 + 0.05 * math.sin(TAU * 3.5 * x)), 1.0,
         harm=((1, 1.0), (2, 0.35), (3, 0.12)), attack=0.004, decay=0.12)
    tone(b, 0.0, 0.08, exp_sweep(120, 70), 0.6, attack=0.002, decay=0.05)
    nburst(b, 0.0, 0.03, 0.15, r, kind="lp", f=700, q=0.7, attack=0.001, decay=0.02)
    return b


def sfx_jar_done(r):
    b = zeros(1.0 * SR)
    # lid pop
    tone(b, 0.0, 0.03, exp_sweep(1500, 420), 0.9, attack=0.001, decay=0.025)
    nburst(b, 0.0, 0.015, 0.4, r, kind="bp", f=2200, q=1.0, attack=0.0005, decay=0.01)
    modal(b, 0.005, 520.0, [(1, 1.0, 0.1), (2.3, 0.3, 0.04)], 0.35)
    # sweet chime
    for i, m in enumerate((84, 88, 91, 96)):
        t = 0.06 + i * 0.065
        play(b, t, m, "glock", 0.55 - i * 0.05, damp_after=0.78 - t, damp_t60=0.12)
    nburst(b, 0.1, 0.5, 0.035, r, kind="hp", f=7000, q=0.7, attack=0.08, release=0.3)
    return b


def sfx_goods_pick(r):
    b = zeros(0.15 * SR)
    bubble(b, 0.0, 520.0, 0.09, 1.0, rise=1.9)
    tone(b, 0.0, 0.05, exp_sweep(900, 1500), 0.25, attack=0.002, decay=0.03)
    nburst(b, 0.0, 0.01, 0.1, r, kind="hp", f=3500, q=0.7, attack=0.0005, release=0.006)
    return b


def sfx_goods_place(r):
    b = zeros(0.18 * SR)
    play(b, 0.0, 640.0, "wood", 1.0, is_freq=True)
    play(b, 0.0, 1150.0, "wood", 0.35, is_freq=True)
    tone(b, 0.0, 0.07, exp_sweep(190, 120), 0.45, attack=0.001, decay=0.05)
    nburst(b, 0.0, 0.02, 0.2, r, kind="bp", f=1500, q=0.8, attack=0.0005, decay=0.012)
    return b


def sfx_goods_match(r):
    b = zeros(0.8 * SR)
    for i, m in enumerate((84, 88, 91)):  # three quick rising notes
        t = i * 0.075
        play(b, t, m, "bell", 0.5, damp_after=0.6 - t, damp_t60=0.1)
    nburst(b, 0.18, 0.5, 0.06, r, kind="hp", f=6500, q=0.7, attack=0.05, release=0.3)  # merge shimmer
    for _ in range(8):
        t = 0.2 + r.random() * 0.4
        play(b, t, 2800 + r.random() * 2000, "glock", 0.09, is_freq=True, damp_after=max(0.02, 0.62 - t), damp_t60=0.08)
    play(b, 0.22, 96, "glock", 0.3, damp_after=0.4, damp_t60=0.12)
    return b


def sfx_stock_advance(r):
    b = zeros(0.35 * SR)
    rough = [0.6 + 0.4 * r.random() for _ in range(48)]
    nburst(b, 0.0, 0.3, 0.7, r, kind="bp", f=500, f_end=1400, q=0.7, attack=0.04, release=0.1,
           envfn=lambda x: math.sin(math.pi * x) * rough[min(47, int(x * 48))])
    play(b, 0.27, 420.0, "wood", 0.5, is_freq=True)
    return b


SFX = [
    ("ui_tap", sfx_ui_tap, UI), ("ui_back", sfx_ui_back, UI), ("ui_toggle", sfx_ui_toggle, UI),
    ("ui_popup", sfx_ui_popup, UI), ("ui_error", sfx_ui_error, UI),
    ("select", sfx_select, FX), ("invalid", sfx_invalid, FX), ("undo", sfx_undo, FX),
    ("booster", sfx_booster, FX), ("hint", sfx_hint, FX), ("unlock", sfx_unlock, FX),
    ("level_start", sfx_level_start, FX),
    ("water_pour", sfx_water_pour, SOFT), ("water_splash", sfx_water_splash, FX),
    ("water_cork", sfx_water_cork, FX), ("water_complete", sfx_water_complete, FX),
    ("bird_chirp_1", sfx_bird_chirp_1, CHIRP), ("bird_chirp_2", sfx_bird_chirp_2, CHIRP),
    ("bird_chirp_3", sfx_bird_chirp_3, CHIRP), ("bird_chirp_4", sfx_bird_chirp_4, CHIRP),
    ("bird_chirp_5", sfx_bird_chirp_5, CHIRP), ("bird_chirp_6", sfx_bird_chirp_6, CHIRP),
    ("bird_hop", sfx_bird_hop, FX), ("bird_flap", sfx_bird_flap, FX), ("bird_flyaway", sfx_bird_flyaway, FX),
    ("nut_lift", sfx_nut_lift, FX), ("nut_drop", sfx_nut_drop, FX), ("nut_clink", sfx_nut_clink, FX),
    ("bolt_complete", sfx_bolt_complete, FX),
    ("rope_pick", sfx_rope_pick, FX), ("rope_drop", sfx_rope_drop, FX), ("rope_free", sfx_rope_free, FX),
    ("rope_snip", sfx_rope_snip, FX),
    ("star_1", sfx_star_1, FX), ("star_2", sfx_star_2, FX), ("star_3", sfx_star_3, FX),
    ("coin", sfx_coin, FX), ("win_fanfare", sfx_win_fanfare, FX), ("nova_fanfare", sfx_nova_fanfare, FX),
    ("gift_open", sfx_gift_open, FX), ("achievement", sfx_achievement, -3.0),
    # Candy Loop / Lantern Market (appended at the end so earlier seeds are unchanged)
    ("candy_pour", sfx_candy_pour, FX), ("candy_land", sfx_candy_land, FX), ("belt_full", sfx_belt_full, -6.0),
    ("jar_done", sfx_jar_done, FX), ("goods_pick", sfx_goods_pick, -6.0), ("goods_place", sfx_goods_place, FX),
    ("goods_match", sfx_goods_match, FX), ("stock_advance", sfx_stock_advance, -8.0),
]


# ----------------------------------------------------------------------------
# Music: composition engine
# ----------------------------------------------------------------------------
TEMPL = [
    [(0, 3), (3, 1), (4, 4), (10, 2), (12, 4)],
    [(0, 2), (2, 2), (4, 2), (6, 2), (8, 6), (14, 2)],
    [(0, 4), (6, 2), (8, 8)],
    [(2, 2), (4, 2), (6, 4), (10, 2), (12, 4)],
    [(0, 6), (6, 2), (8, 2), (10, 6)],
    [(0, 2), (3, 3), (6, 2), (8, 4), (12, 4)],
]
TEMPL_SLOW = [
    [(0, 6), (6, 2), (8, 8)],
    [(0, 4), (4, 4), (8, 8)],
    [(2, 6), (8, 4), (12, 4)],
    [(0, 8), (8, 8)],
]


class Song:
    def __init__(self, name, bpm, bars, seed, chord_len, prog, tail=5.0):
        self.name = name
        self.beat = 60.0 / bpm
        self.bar = 4.0 * self.beat
        self.bars = bars
        self.L = int(round(bars * self.bar * SR))
        self.N = self.L + int(tail * SR)
        self.pad = zeros(self.N)
        self.a = zeros(self.N)
        self.b = zeros(self.N)
        self.perc = zeros(self.N)
        self.rng = random.Random(seed)
        self.chord_len = chord_len
        self.prog = prog
        self.pad_cutoff = 1800.0
        self.wet = 0.5
        self.fb = 0.84
        self.damp = 0.3

    def t(self, bar, beat=0.0):
        return bar * self.bar + beat * self.beat

    def chord(self, bar):
        return self.prog[(bar // self.chord_len) % len(self.prog)]


def C(pad_notes, bass, pcs, arp):
    return {"pad": pad_notes, "bass": bass, "pcs": set(pcs), "arp": arp}


def gen_pads(s, table, vel, attack=1.0, release=1.8):
    seed = 0
    for bar in range(0, s.bars, s.chord_len):
        c = s.chord(bar)
        dur = s.chord_len * s.bar - 0.02
        for m in c["pad"]:
            seed += 1
            pad(s.pad, s.t(bar), dur, mtof(m), vel, table=table, attack=attack, release=release, seed=seed)


def gen_bass(s, vel, bars, pattern=((0.0, 0),), inst="bass"):
    for bar in bars:
        c = s.chord(bar)
        for beat, interval in pattern:
            v = vel * (1.0 if beat == 0 else 0.7)
            play(s.pad, s.t(bar, beat), c["bass"] + interval, inst, v)


def gen_arp(s, bus, inst, vel, bars, steps=8, pattern=(0, 1, 2, 3, 2, 1, 2, 3), drop=0.15, oct_shift=0):
    r = s.rng
    for bar in bars:
        tones = sorted(s.chord(bar)["arp"])
        for st in range(steps):
            if r.random() < drop:
                continue
            m = tones[pattern[st % len(pattern)] % len(tones)] + oct_shift
            acc = 1.0 if st % (steps // 2) == 0 else (0.82 if st % 2 == 0 else 0.68)
            v = vel * acc * (0.85 + 0.3 * r.random())
            play(bus, s.t(bar) + st * s.bar / steps, m, inst, v)


def gen_melody(s, bus, inst, vel, bars, scale_pcs, low, high, templates=TEMPL, rest=0.12):
    r = s.rng
    notes = [m for m in range(low, high + 1) if m % 12 in scale_pcs]
    idx = len(notes) // 2
    for ps in range(bars.start, bars.stop, 2):
        tmpl = r.choice(templates)
        for k, (step, length) in enumerate(tmpl):
            bar = ps + step // 8
            if bar >= bars.stop:
                break
            c = s.chord(bar)
            last = k == len(tmpl) - 1
            strong = step % 4 == 0
            if not last and r.random() < rest:
                continue
            if strong or last:
                cands = [i for i in range(max(0, idx - 3), min(len(notes), idx + 4)) if notes[i] % 12 in c["pcs"]]
                if cands:
                    idx = min(cands, key=lambda i: abs(i - idx) + r.random() * 1.5)
            else:
                idx += r.choice((-2, -1, -1, 1, 1, 2))
                idx = max(0, min(len(notes) - 1, idx))
            v = vel * (1.0 if strong else 0.85) * (0.9 + 0.2 * r.random())
            play(bus, s.t(ps) + step * s.bar / 8, notes[idx], inst, v)


def gen_twinkles(s, bus, bars, count, notes, inst="glock", vel=0.1):
    r = s.rng
    span = len(bars) * s.bar
    for _ in range(count):
        t = s.t(bars.start) + round(r.random() * span / (s.beat / 4)) * (s.beat / 4)
        if t >= s.L / SR - 0.2:
            continue
        play(bus, t, r.choice(notes), inst, vel * (0.6 + 0.6 * r.random()))


def mixdown(s):
    N, L = s.N, s.L
    lowpass(s.pad, s.pad_cutoff, passes=2)
    pad_, a, b, perc = s.pad, s.a, s.b, s.perc
    rin = zeros(N)
    for i in range(N):
        rin[i] = pad_[i] * 0.55 + a[i] * 0.6 + b[i] * 0.5 + perc[i] * 0.15
    wl = reverb(rin, COMBS_L, APS_L, s.fb, s.damp)
    wr = reverb(rin, COMBS_R, APS_R, s.fb, s.damp)
    w = s.wet
    left = zeros(N)
    right = zeros(N)
    for i in range(N):
        c = pad_[i] * 0.9 + perc[i] * 0.9
        left[i] = c + a[i] * 0.78 + b[i] + wl[i] * w
        right[i] = c + a[i] + b[i] * 0.78 + wr[i] * w
    T = N - L
    for i in range(T):  # fold the tail onto the start -> seamless loop
        left[i] += left[L + i]
        right[i] += right[L + i]
    left = left[:L]
    right = right[:L]
    ml = sum(left) / L
    mr = sum(right) / L
    pk = 0.0
    for i in range(L):
        left[i] -= ml
        right[i] -= mr
        v = left[i]
        if v != v:
            raise ValueError("NaN")
        v = abs(v)
        if v > pk:
            pk = v
        v = abs(right[i])
        if v > pk:
            pk = v
    g = db(-3.0) / pk
    for i in range(L):
        left[i] *= g
        right[i] *= g
    return left, right


# ---- the five tracks ----------------------------------------------------------

def song_menu():
    prog = [
        C([57, 61, 64, 66], 38, (2, 6, 9, 1, 4), [62, 66, 69, 73, 76]),   # Dmaj9
        C([59, 62, 66, 69], 47, (11, 2, 6, 9), [59, 62, 66, 69, 71]),     # Bm7
        C([59, 62, 66, 67], 43, (7, 11, 2, 6), [55, 59, 62, 66, 67]),     # Gmaj7
        C([57, 59, 64, 69], 45, (9, 11, 4, 1), [57, 61, 64, 69, 71]),     # Asus2
    ]
    s = Song("music_menu", 72, 24, 101, 2, prog)
    s.pad_cutoff, s.wet, s.fb = 1600.0, 0.7, 0.86
    gen_pads(s, "warm", 0.11)
    gen_bass(s, 0.35, range(0, 24))
    gen_twinkles(s, s.b, range(0, 8), 12, [86, 88, 90, 93, 95], vel=0.09)
    gen_twinkles(s, s.b, range(20, 24), 8, [86, 88, 90, 93, 95], vel=0.08)
    gen_melody(s, s.a, "glock", 0.32, range(8, 24), {2, 4, 6, 9, 11}, 69, 86, rest=0.15)
    gen_arp(s, s.b, "kalimba", 0.18, range(16, 22), pattern=(0, 2, 1, 3, 2, 4, 3, 1), drop=0.2)
    return s


def song_water():
    prog = [
        C([55, 59, 62, 66], 40, (4, 7, 11, 2, 6), [64, 66, 67, 71, 74]),   # Em9
        C([55, 59, 60, 64], 48, (0, 4, 7, 11), [60, 64, 67, 71, 72]),       # Cmaj7
        C([57, 60, 64, 67, 71], 45, (9, 0, 4, 7, 11), [57, 60, 64, 67, 71]),  # Am9
        C([54, 59, 64, 66], 47, (11, 4, 6), [59, 64, 66, 71, 76]),          # Bsus4
    ]
    s = Song("music_water", 70, 24, 202, 2, prog)
    s.pad_cutoff, s.wet, s.fb, s.damp = 1100.0, 0.75, 0.87, 0.4
    gen_pads(s, "soft", 0.12)
    gen_bass(s, 0.3, range(0, 24))
    gen_arp(s, s.b, "kalimba", 0.2, range(4, 8), pattern=(0, 2, 4, 1, 3, 0, 2, 4), drop=0.55)
    gen_arp(s, s.b, "kalimba", 0.2, range(8, 22), pattern=(0, 2, 4, 1, 3, 0, 2, 4), drop=0.35)
    gen_melody(s, s.a, "kalimba", 0.26, range(8, 22), {4, 7, 9, 11, 2}, 64, 81, rest=0.18)
    r = s.rng
    for _ in range(40):
        t = r.random() * (s.L / SR - 0.3)
        bubble(s.perc, t, 500 + r.random() * 600, 0.05 + r.random() * 0.05, 0.05 + r.random() * 0.04, rise=1.9)
    return s


def song_bird():
    prog = [
        C([62, 67, 69, 71], 43, (7, 11, 2, 9), [55, 59, 62, 67, 69, 71]),   # Gadd9
        C([62, 64, 67, 71], 40, (4, 7, 11, 2), [52, 55, 59, 62, 64, 67]),   # Em7
        C([60, 64, 67, 71], 48, (0, 4, 7, 11), [48, 55, 60, 64, 67, 71]),   # Cmaj7
        C([62, 64, 66, 69], 50, (2, 6, 9, 4), [50, 57, 62, 66, 69, 74]),    # D(add9)
    ]
    s = Song("music_bird", 92, 32, 303, 2, prog)
    s.pad_cutoff, s.wet, s.fb = 2600.0, 0.55, 0.84
    gen_pads(s, "airy", 0.07)
    gen_bass(s, 0.25, range(0, 32), pattern=((0.0, 0), (2.0, 7)))
    gen_arp(s, s.b, "harp", 0.22, range(0, 4), pattern=(0, 1, 2, 3, 4, 5, 4, 3), drop=0.4)
    gen_arp(s, s.b, "harp", 0.22, range(4, 32), pattern=(0, 1, 2, 3, 4, 5, 4, 3), drop=0.1)
    gen_melody(s, s.a, "kalimba", 0.28, range(8, 30), {7, 9, 11, 2, 4}, 74, 91, rest=0.12)
    r = s.rng
    for _ in range(10):  # distant, very soft tweets
        t = r.random() * (s.L / SR - 0.3)
        tone(s.perc, t, 0.08, exp_sweep(3000, 4200), 0.03, attack=0.01, release=0.03)
    return s


def song_nut():
    prog = [
        C([57, 60, 64, 65], 41, (5, 9, 0, 4), [53, 57, 60, 64, 65, 69]),    # Fmaj7
        C([57, 60, 62, 65], 38, (2, 5, 9, 0), [50, 57, 60, 62, 65, 69]),    # Dm7
        C([58, 62, 65, 69], 46, (10, 2, 5, 9), [53, 58, 62, 65, 69, 70]),   # Bbmaj7
        C([55, 60, 64, 67], 48, (0, 4, 7), [48, 55, 60, 64, 67, 72]),       # C
    ]
    s = Song("music_nut", 88, 28, 404, 1, prog)
    s.pad_cutoff, s.wet, s.fb = 1500.0, 0.45, 0.8
    gen_pads(s, "warm", 0.07, attack=0.5, release=1.0)
    gen_bass(s, 0.3, range(4, 28), pattern=((0.0, 0), (2.0, 7)))
    gen_arp(s, s.b, "marimba", 0.24, range(0, 4), pattern=(0, 2, 1, 3, 2, 4, 3, 5), drop=0.3)
    gen_arp(s, s.b, "marimba", 0.24, range(4, 28), pattern=(0, 2, 1, 3, 2, 4, 3, 5), drop=0.08)
    gen_melody(s, s.a, "vibes", 0.26, range(8, 26), {5, 7, 9, 0, 2}, 69, 84, rest=0.12)
    r = s.rng
    for bar in range(0, 28):
        for beat in range(4):
            t = s.t(bar, beat)
            f = 3200.0 if beat % 2 == 0 else 2100.0
            play(s.perc, t, f, "tick", 0.1 * (0.9 + 0.2 * r.random()), is_freq=True)
            if 8 <= bar < 24:
                nburst(s.perc, t + s.beat / 2, 0.04, 0.03, r, kind="hp", f=5000, q=0.7, attack=0.004, decay=0.03)
        if 4 <= bar < 26:
            tone(s.perc, s.t(bar), 0.15, exp_sweep(90, 55), 0.2, attack=0.002, decay=0.12)
    return s


def song_rope():
    prog = [
        C([55, 60, 64, 69], 45, (9, 0, 4, 7), [57, 60, 64, 67, 69]),     # Am7
        C([57, 60, 64, 65], 41, (5, 9, 0, 4), [53, 57, 60, 64, 65]),     # Fmaj7
        C([55, 59, 62, 64], 48, (0, 4, 7, 11, 2), [48, 55, 60, 62, 64]),  # Cmaj7(9)
        C([55, 59, 62, 64], 43, (7, 11, 2, 4), [55, 59, 62, 64, 67]),    # G6
    ]
    s = Song("music_rope", 76, 24, 505, 2, prog)
    s.pad_cutoff, s.wet, s.fb = 1500.0, 0.65, 0.86
    gen_pads(s, "soft", 0.12)
    gen_bass(s, 0.3, range(0, 24))
    gen_melody(s, s.a, "guitar", 0.3, range(4, 22), {9, 0, 2, 4, 7}, 64, 79, templates=TEMPL_SLOW, rest=0.08)
    gen_arp(s, s.b, "harp", 0.14, range(8, 24), steps=4, pattern=(0, 2, 1, 3), drop=0.2)
    # gentle harbor waves: periodic swell every 2 bars (loop-consistent, rendered only inside the loop)
    r = s.rng
    period = 2 * s.bar
    a_lp = 1.0 - math.exp(-TAU * 700.0 / SR)
    y1 = y2 = 0.0
    rnd = r.random
    cosf = math.cos
    for i in range(s.L):
        x = rnd() * 2.0 - 1.0
        y1 += a_lp * (x - y1)
        y2 += a_lp * (y1 - y2)
        ph = (i / SR) / period
        e = 0.5 - 0.5 * cosf(TAU * ph)
        s.perc[i] += y2 * e * e * 0.12
    return s



# ---- Candy Loop / Lantern Market tracks -----------------------------------------

INST["xylo"] = ([(1.0, 1.0, 0.45), (3.0, 0.25, 0.12), (6.2, 0.06, 0.04)], 1.0)


def song_loop():
    prog = [
        C([60, 64, 67, 72], 36, (0, 4, 7), [60, 64, 67, 72, 76]),      # C
        C([57, 60, 64, 69], 45, (9, 0, 4), [57, 60, 64, 69, 72]),      # Am
        C([57, 60, 65, 69], 41, (5, 9, 0), [53, 57, 60, 65, 69]),      # F
        C([55, 59, 62, 67], 43, (7, 11, 2), [55, 59, 62, 67, 71]),     # G
    ]
    s = Song("music_loop", 100, 32, 606, 1, prog)
    s.pad_cutoff, s.wet, s.fb = 2400.0, 0.4, 0.8
    gen_pads(s, "soft", 0.05, attack=0.3, release=0.8)
    r = s.rng
    # bouncy staccato bass: 8th-note octave bounce
    bounce = ((0.0, 0), (0.5, 12), (1.0, 0), (1.5, 12), (2.0, 7), (2.5, 12), (3.0, 0), (3.5, 12))
    for bar in range(2, 32):
        c = s.chord(bar)
        for beat, iv in bounce:
            v = 0.28 * (1.0 if beat == 0 else 0.68) * (0.92 + 0.16 * r.random())
            play(s.pad, s.t(bar, beat), c["bass"] + iv, "bass", v, damp_after=0.17, damp_t60=0.05)
    gen_melody(s, s.a, "xylo", 0.32, range(4, 30), {0, 2, 4, 7, 9}, 72, 88, rest=0.1)
    gen_arp(s, s.b, "glock", 0.1, range(12, 28), steps=8, pattern=(0, 2, 4, 2, 1, 3, 4, 3), drop=0.45, oct_shift=12)
    gen_twinkles(s, s.b, range(0, 4), 6, [84, 88, 91, 96], inst="glock", vel=0.08)
    for bar in range(0, 32):
        for st in range(8):  # light shaker
            if bar < 2 and st % 2 == 0:
                continue
            t = s.t(bar) + st * s.bar / 8
            nburst(s.perc, t, 0.05, 0.035 if st % 2 else 0.02, r, kind="hp", f=6500, q=0.7, attack=0.004, decay=0.03)
        if bar >= 2:
            for b4 in (0, 2):  # soft kick
                tone(s.perc, s.t(bar, b4), 0.15, exp_sweep(110, 50), 0.22, attack=0.002, decay=0.1)
        if bar >= 4:
            for b4 in (1, 3):  # finger snap
                nburst(s.perc, s.t(bar, b4), 0.05, 0.07, r, kind="bp", f=1800, q=1.0, attack=0.001, decay=0.035)
    for _ in range(24):  # candy pops sprinkled through the groove
        t = r.random() * (s.L / SR - 0.3)
        bubble(s.perc, t, 700 + r.random() * 600, 0.04, 0.04, rise=1.7)
    return s


def song_goods():
    prog = [
        C([56, 60, 63, 67], 44, (8, 0, 3, 7), [56, 60, 63, 67, 72]),        # Abmaj7
        C([55, 56, 60, 63], 41, (5, 8, 0, 3, 7), [53, 56, 60, 63, 67]),     # Fm9
        C([56, 60, 61, 65], 49, (1, 5, 8, 0), [53, 56, 60, 61, 65]),        # Dbmaj7
        C([55, 58, 63, 65], 39, (3, 7, 10, 5), [51, 55, 58, 63, 65]),       # Eb(add9)
    ]
    s = Song("music_goods", 78, 24, 707, 2, prog)
    s.pad_cutoff, s.wet, s.fb, s.damp = 1300.0, 0.62, 0.85, 0.35
    gen_pads(s, "warm", 0.10, attack=1.2, release=1.8)
    gen_bass(s, 0.3, range(0, 24), pattern=((0.0, 0), (2.5, 7)))
    r = s.rng
    pat = (0, 2, 4, 1, 3, 2, 4, 1)
    for bar in range(2, 24):  # warm plucked strings (Karplus-Strong)
        tones = sorted(s.chord(bar)["arp"])
        for st in range(8):
            if r.random() < (0.35 if bar < 4 else 0.15):
                continue
            m = tones[pat[st] % len(tones)]
            ks_pluck(s.b, s.t(bar) + st * s.bar / 8, mtof(m), 1.6, 0.16 * (0.85 + 0.3 * r.random()), r, decay=0.9965)
    gen_melody(s, s.a, "kalimba", 0.27, range(6, 22), {8, 10, 0, 3, 5}, 63, 80, templates=TEMPL_SLOW + TEMPL[:3], rest=0.12)
    for bar in range(4, 24):  # brushed percussion
        for beat in range(4):
            t = s.t(bar, beat)
            strong = beat in (1, 3)
            nburst(s.perc, t, 0.22 if strong else 0.12, 0.05 if strong else 0.025, r, kind="bp", f=5200, q=0.5,
                   attack=0.035 if strong else 0.01, decay=0.12)
            if beat == 0:
                tone(s.perc, t, 0.18, exp_sweep(95, 50), 0.16, attack=0.003, decay=0.12)
        nburst(s.perc, s.t(bar, 3.5), 0.1, 0.018, r, kind="bp", f=6000, q=0.6, attack=0.02, decay=0.06)
    gen_twinkles(s, s.b, range(0, 24), 14, [80, 84, 87, 91, 92], inst="glock", vel=0.06)  # lantern wind chimes
    return s


SONGS = {
    "music_menu": song_menu,
    "music_water": song_water,
    "music_bird": song_bird,
    "music_nut": song_nut,
    "music_rope": song_rope,
    "music_loop": song_loop,
    "music_goods": song_goods,
}


def encode_m4a(wav_path, out_path):
    last = None
    for br in ("112000", "96000", "128000"):
        cmd = ["afconvert", "-f", "m4af", "-d", "aac", "-b", br, wav_path, out_path]
        p = subprocess.run(cmd, capture_output=True, text=True)
        if p.returncode == 0 and os.path.exists(out_path) and os.path.getsize(out_path) > 0:
            return br
        last = p.stderr
    raise RuntimeError("afconvert failed: %s" % last)


def render_song(args):
    name, build_dir = args
    t0 = time.time()
    s = SONGS[name]()
    left, right = mixdown(s)
    L = len(left)
    inter = zeros(2 * L)
    for i in range(L):
        inter[2 * i] = left[i]
        inter[2 * i + 1] = right[i]
    wav_path = os.path.join(build_dir, name + ".wav")
    write_wav(wav_path, inter, channels=2)
    out = os.path.join(RAW_DIR, name + ".m4a")
    br = encode_m4a(wav_path, out)
    # loop continuity: boundary jump vs. 99.9th percentile of neighbour differences
    diffs = sorted(abs(left[i] - left[i - 1]) for i in range(1, L, 7))
    p999 = diffs[int(len(diffs) * 0.999)]
    jump = max(abs(left[0] - left[-1]), abs(right[0] - right[-1]))
    return {"name": name, "seconds": L / SR, "bitrate": br, "jump": jump, "p999": p999,
            "render_s": time.time() - t0}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--sfx-only", action="store_true")
    ap.add_argument("--music-only", action="store_true")
    ap.add_argument("--only", default="")
    ap.add_argument("--build-dir", default=os.path.join(tempfile.gettempdir(), "soundforge_build"))
    a = ap.parse_args()
    only = set(x.strip() for x in a.only.split(",") if x.strip())
    os.makedirs(RAW_DIR, exist_ok=True)
    os.makedirs(a.build_dir, exist_ok=True)
    if shutil.which("afconvert") is None and not a.sfx_only:
        sys.exit("afconvert (macOS) is required to encode music")

    if not a.music_only:
        for i, (name, fn, level) in enumerate(SFX):
            if only and name not in only:
                continue
            rng = random.Random(1000 + i)
            b = finish_sfx(fn(rng), level)
            write_wav(os.path.join(RAW_DIR, name + ".wav"), b)
            print("sfx  %-16s %.3fs" % (name, len(b) / SR))

    if not a.sfx_only:
        names = [n for n in SONGS if not only or n in only]
        if names:
            with Pool(min(len(names), os.cpu_count() or 2)) as pool:
                for res in pool.imap_unordered(render_song, [(n, a.build_dir) for n in names]):
                    print("music %-12s %.1fs  aac=%sbps  loop-jump=%.4f (p99.9 step %.4f)  [%.0fs]" % (
                        res["name"], res["seconds"], res["bitrate"], res["jump"], res["p999"], res["render_s"]))


if __name__ == "__main__":
    main()
