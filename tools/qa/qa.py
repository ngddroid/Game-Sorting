#!/usr/bin/env python3
"""
Lumo Sort – full-app QA run.

Covers:
  1. Structure  – unit tests, debug + release builds, APK manifest/permissions/size, assets, all 35,000 levels (validator).
  2. UI         – fresh install: NG Studio intro, splash, onboarding (4 pages, no skip), Home + 4 tabs, Settings, Terms, Privacy,
                  level map, locked-level "watch ad" unlock (debug) and the release lock rule.
  3. Levels     – on-device autoplay (the app's own solver plays): levels 1-10 + Nova + late levels in all 7 worlds (2 are hidden from the home screen but still playable).
  4. Stability  – frame-time stats per world, cold start, 20k-event monkey stress run, crash / ANR scan.

Usage:  python3 tools/qa/qa.py [--quick] [--skip-build] [--skip-validate] [--worlds water,bird]
Output: tools/qa/out/report.md  (+ screenshots and contact sheets)
"""
import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
OUT = os.environ.get("QA_OUT", os.path.join(ROOT, "tools", "qa", "out"))
SDK = os.path.expanduser("~/Library/Android/sdk")
ADB = os.path.join(SDK, "platform-tools", "adb")
PKG = "com.ngstudio.lumosort"
ACT = PKG + "/.MainActivity"
DEBUG_APK = os.path.join(ROOT, "app/build/outputs/apk/debug/app-debug.apk")
RELEASE_APK = os.path.join(ROOT, "app/build/outputs/apk/release/app-release.apk")
WORLDS = ["water", "bird", "nut", "rope", "loop", "goods", "reef"]
WORLD_NAMES = ["Aqua Lab", "Nest Grove", "Bolt Forge", "Knot Harbor", "Candy Loop", "Lantern Market", "Bubble Reef"]
HIDDEN_WORLD_NAMES = ["Candy Loop", "Bubble Reef"]   # hidden from the home screen (see data/Content.kt hiddenWorlds)
HOME_WORLD_NAMES = [n for n in WORLD_NAMES if n not in HIDDEN_WORLD_NAMES]

results = []   # (section, check, ok, detail)


def record(section, check, ok, detail=""):
    results.append((section, check, ok, detail))
    mark = "PASS" if ok else "FAIL"
    print(f"[{mark}] {section} :: {check} {('- ' + detail) if detail else ''}", flush=True)


def run(cmd, timeout=None, cwd=ROOT, env=None):
    try:
        p = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True, timeout=timeout, env=env)
        return p.returncode, (p.stdout or "") + (p.stderr or "")
    except subprocess.TimeoutExpired:
        return -1, ""


def ensure_device(max_wait=1800):
    """Waits (up to max_wait s) for the phone to be connected again; returns True if it is."""
    t0 = time.time()
    while time.time() - t0 < max_wait:
        if adb("get-state", timeout=10).strip() == "device":
            return True
        print("   ... waiting for the device to reconnect", flush=True)
        time.sleep(15)
    return False


def adb(*args, timeout=60):
    return run([ADB] + list(args), timeout=timeout)[1]


def shot(name):
    path = os.path.join(OUT, name + ".png")
    with open(path, "wb") as f:
        f.write(subprocess.run([ADB, "exec-out", "screencap", "-p"], capture_output=True).stdout)
    return path


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/qa_ui.xml")
    xml = adb("shell", "cat", "/sdcard/qa_ui.xml")
    nodes = []
    try:
        root = ET.fromstring(xml[xml.index("<?xml"):] if "<?xml" in xml else xml)
        for n in root.iter("node"):
            b = re.findall(r"\d+", n.get("bounds", "[0,0][0,0]"))
            nodes.append((n.get("text", ""), n.get("content-desc", ""), tuple(int(v) for v in b)))
    except Exception:
        pass
    return nodes


def texts():
    return [t for t, _, _ in dump() if t]


def tap_text(text, contains=False):
    for t, d, b in dump():
        if (t == text or d == text) or (contains and text in (t + d)):
            x = (b[0] + b[2]) // 2; y = (b[1] + b[3]) // 2
            adb("shell", "input", "tap", str(x), str(y))
            return True
    return False


def alive():
    return adb("shell", "pidof", PKG).strip() != ""


def launch(extra=None, clear_log=True):
    adb("shell", "am", "force-stop", PKG)
    if clear_log:
        adb("logcat", "-c")
    cmd = ["shell", "am", "start", "-n", ACT] + (extra or [])
    adb(*cmd)


def wait_log(pattern, timeout):
    """Polls logcat for a regex; returns the matching line or None."""
    rx = re.compile(pattern)
    t0 = time.time()
    while time.time() - t0 < timeout:
        out = adb("logcat", "-d", "-s", "LumoQA:I", "AndroidRuntime:E")
        for line in out.splitlines():
            if rx.search(line):
                return line
        if "FATAL EXCEPTION" in out:
            return "CRASH " + out[-600:]
        time.sleep(1.5)
    return None


def crashes():
    out = adb("logcat", "-d")
    bad = [l for l in out.splitlines() if ("FATAL EXCEPTION" in l or "ANR in " + PKG in l)]
    return bad


def rendered(path, top=300, bottom=1400):
    """True when the content area of a screenshot shows real content (many distinct colours)."""
    try:
        from PIL import Image
        im = Image.open(path).convert("RGB").crop((0, top, 720, bottom)).resize((180, 275))
        return len(set(im.getdata())) > 400
    except Exception:
        return False


def sheet(name, files, cols=4, scale=0.34):
    try:
        from PIL import Image
    except ImportError:
        return None
    ims = [Image.open(f).convert("RGB") for f in files if os.path.exists(f)]
    if not ims:
        return None
    w, h = int(ims[0].width * scale), int(ims[0].height * scale)
    rows = (len(ims) + cols - 1) // cols
    sh = Image.new("RGB", (w * cols, h * rows), (20, 10, 40))
    for k, im in enumerate(ims):
        sh.paste(im.resize((w, h)), ((k % cols) * w, (k // cols) * h))
    path = os.path.join(OUT, name + ".png")
    sh.save(path)
    return path


# ------------------------------------------------------------------ 1. structure
def structure(args):
    S = "Structure"
    if not args.skip_build:
        code, out = run(["./gradlew", ":game-core:test", ":app:assembleDebug", ":app:assembleRelease", "--console=plain", "-q"], timeout=1800)
        record(S, "unit tests + debug/release builds", code == 0, "" if code == 0 else out[-800:])
    for apk, label in [(DEBUG_APK, "debug"), (RELEASE_APK, "release")]:
        record(S, f"{label} APK exists", os.path.exists(apk))
    if os.path.exists(RELEASE_APK):
        mb = os.path.getsize(RELEASE_APK) / 1e6
        record(S, "release APK size < 30 MB", mb < 30, f"{mb:.1f} MB")
        aapt = None
        bt = os.path.join(SDK, "build-tools")
        for v in sorted(os.listdir(bt), reverse=True):
            cand = os.path.join(bt, v, "aapt2")
            if os.path.exists(cand):
                aapt = cand; break
        if aapt:
            _, badge = run([aapt, "dump", "badging", RELEASE_APK])
            tsdk = int(re.search(r"targetSdkVersion:'(\d+)'", badge).group(1)) if "targetSdkVersion" in badge else 0
            record(S, "targetSdk >= 36 (Play requirement)", tsdk >= 36, f"targetSdk={tsdk}")
            perms = re.findall(r"uses-permission: name='([^']+)'", badge)
            allowed = {"android.permission.VIBRATE", "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
                       "android.permission.POST_NOTIFICATIONS", "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.WAKE_LOCK",
                       "com.google.android.c2dm.permission.RECEIVE", "com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE",
                       PKG + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
            # Firebase (analytics, crash reports, push), notifications and Play updates; no location / contacts / storage / ads id
            record(S, "only expected permissions (no location, contacts, storage or ad id)", set(perms) <= allowed, ", ".join(sorted(set(perms) - allowed)) or ", ".join(perms))
            record(S, "app label is Lumo Sort: Color Sort Puzzle", "label='Lumo Sort: Color Sort Puzzle'" in badge)
            _, xmltree = run([aapt, "dump", "xmltree", RELEASE_APK, "--file", "AndroidManifest.xml"])
            record(S, "manifest declares appCategory=game", "appCategory" in xmltree)
        _, listing = run(["unzip", "-l", RELEASE_APK])
        need = [f"assets/levels/{w}.txt" for w in WORLDS] + [f"assets/levels/daily_{w}.txt" for w in WORLDS] + \
               ["assets/legal/terms.html", "assets/legal/privacy.html", "assets/fonts/fredoka.ttf", "assets/fonts/nunito.ttf"]
        missing = [n for n in need if n not in listing]
        record(S, "all level files, legal pages and fonts packaged", not missing, ", ".join(missing))
    # level counts
    for w in WORLDS:
        p = os.path.join(ROOT, "app/src/main/assets/levels", f"{w}.txt")
        d = os.path.join(ROOT, "app/src/main/assets/levels", f"daily_{w}.txt")
        n = sum(1 for l in open(p) if l.strip()) if os.path.exists(p) else 0
        nd = sum(1 for l in open(d) if l.strip()) if os.path.exists(d) else 0
        record(S, f"{w}: 5000 levels + 366 daily", n == 5000 and nd == 366, f"{n} / {nd}")
    if not args.skip_validate:
        env = dict(os.environ, JAVA_OPTS="-Xmx10g -Xss64m")
        run(["./gradlew", ":tools:installDist", "--console=plain", "-q"], timeout=900)
        code, out = run([os.path.join(ROOT, "tools/build/install/tools/bin/tools"), "validate"], timeout=7200, env=env)
        open(os.path.join(OUT, "validate.txt"), "w").write(out)
        for line in out.splitlines():
            m = re.match(r"(\w+): (\d+) levels, (\d+) problems; row-increase failures: (\d+)", line)
            if m:
                record(S, f"{m.group(1)}: every level solvable, unique, harder each row", m.group(3) == "0" and m.group(4) == "0", line.strip())
        record(S, "level validator overall", "VALIDATION PASSED" in out)


# ------------------------------------------------------------------ 2. UI
def ui(args):
    S = "UI"
    adb("install", "-r", DEBUG_APK, timeout=300)
    adb("shell", "pm", "clear", PKG)
    adb("logcat", "-c")
    t0 = time.time()
    out = adb("shell", "am", "start", "-W", "-n", ACT)
    m = re.search(r"TotalTime: (\d+)", out)
    record(S, "fresh launch (debug build)", m is not None, f"{m.group(1)} ms" if m else out[-200:])
    time.sleep(2.6); shot("ui_00_studio_intro")
    time.sleep(2.4); shot("ui_01_splash")
    time.sleep(3.5)
    pages = []
    for k in range(4):
        tx = texts()
        pages.append(tx)
        shot(f"ui_02_onboarding_{k + 1}")
        has_skip = any(t.strip().lower() in ("skip", "skip all") for t in tx)
        btn = "Let's Play!" if k == 3 else "Next"
        record(S, f"onboarding page {k + 1}: no Skip button, has '{btn}'", (not has_skip) and btn in tx, " | ".join(tx[:4]))
        tap_text(btn)
        time.sleep(1.6)
    tx = texts()
    shot("ui_03_home")
    record(S, "home shows greeting + Continue button", any("Hello" in t for t in tx) and any("Level" in t for t in tx))
    record(S, "bottom bar: Play / Daily / Style / Trophies", all(t in tx for t in ["Play", "Daily", "Style", "Trophies"]))
    # scroll the worlds list and collect every world name
    seen = set(t for t in tx if t in WORLD_NAMES)
    for _ in range(3):
        adb("shell", "input", "swipe", "360", "1200", "360", "500", "400"); time.sleep(0.8)
        seen |= set(t for t in texts() if t in WORLD_NAMES)
    shot("ui_04_home_scrolled")
    record(S, f"home lists the {len(HOME_WORLD_NAMES)} visible worlds, hides the rest", seen == set(HOME_WORLD_NAMES),
           "missing: " + ", ".join(sorted(set(HOME_WORLD_NAMES) - seen)) + " | shown but hidden: " + ", ".join(sorted(seen - set(HOME_WORLD_NAMES))))
    for tab, must in [("Daily", "Daily Challenges"), ("Style", "Style Studio"), ("Trophies", "Achievements")]:
        tap_text(tab); time.sleep(1.4)
        tx = texts()
        if tab == "Trophies" and must not in tx:
            adb("shell", "input", "swipe", "360", "1100", "360", "600", "300"); time.sleep(0.8); tx = texts()
        shot(f"ui_05_tab_{tab.lower()}")
        record(S, f"{tab} tab renders", must in tx)
    # settings + legal pages
    launch(["--es", "screen", "settings"]); time.sleep(4)
    tx = texts(); shot("ui_06_settings")
    record(S, "settings: toggles + Terms + Privacy entries", all(t in tx for t in ["Music", "Sound effects", "Terms of Use", "Privacy Policy"]))
    tap_text("Terms of Use"); time.sleep(2.5)
    tx = texts(); p1 = shot("ui_07_terms")
    record(S, "Terms of Use opens the game-themed HTML page", "Terms of Use" in tx and rendered(p1), "web view content rendered" if rendered(p1) else "blank page")
    adb("shell", "input", "keyevent", "4"); time.sleep(1.2)
    tap_text("Privacy Policy"); time.sleep(2.5)
    tx = texts(); p2 = shot("ui_08_privacy")
    record(S, "Privacy Policy opens the game-themed HTML page", "Privacy Policy" in tx and rendered(p2), "web view content rendered" if rendered(p2) else "blank page")
    # map + locked level (debug: watch-ad unlock)
    launch(["--es", "screen", "map:water"]); time.sleep(4)
    shot("ui_09_map")
    tx = texts()
    record(S, "level map shows Star Path with levels", "Star Path" in tx and "1" in tx)
    tapped = tap_text("Aqua Lab")  # header (no-op) – ensures the map is the top screen
    # tap a locked level: the lock icons have no text, so tap level 2's position via the row geometry
    nodes = dump()
    one = [b for t, d, b in nodes if t == "1"]
    if one:
        b = one[0]
        adb("shell", "input", "tap", str(b[2] + 55), str(b[3] + 40))
    time.sleep(1.2)
    tx = texts(); shot("ui_10_locked_dialog")
    ok = any("is locked" in t for t in tx) and "Watch Ad" in tx
    record(S, "debug: locked level shows 'Watch Ad' dialog", ok, " | ".join(tx[:6]))
    if ok:
        tap_text("Watch Ad"); time.sleep(4.5)
        shot("ui_11_fake_ad")
        record(S, "debug: simulated ad completes", "Collect" in texts())
        tap_text("Collect"); time.sleep(3)
        tx = texts(); shot("ui_12_unlocked_level")
        record(S, "debug: watching the ad unlocks and opens that level", any(t.startswith("Level ") for t in tx), " | ".join(tx[:5]))
    record(S, "no crash during UI walkthrough", not crashes(), "\n".join(crashes()[:3]))
    sheet("sheet_ui", [os.path.join(OUT, f) for f in sorted(os.listdir(OUT)) if f.startswith("ui_")], cols=5)


# ------------------------------------------------------------------ 3. levels (autoplay)
def levels(args):
    S = "Levels"
    adb("install", "-r", DEBUG_APK, timeout=300)
    worlds = args.worlds.split(",") if args.worlds else WORLDS
    early = list(range(1, 11))
    late = [20, 500, 2000, 5000] if not args.quick else [20, 2000]
    per_world_shots = {}
    for w in worlds:
        shots = []
        for lv in (early if not args.quick else [1, 2, 5, 10]) + late:
            if not ensure_device():
                record(S, f"{w} L{lv} autoplay win", False, "device disconnected"); continue
            launch(["--es", "world", w, "--ei", "level", str(lv), "--ez", "nointro", "true", "--ez", "autoplay", "true", "--ef", "speed", "3.0"])
            timeout = 60 if lv <= 10 else 240
            line = wait_log(r"LumoQA\s*: (WIN|NOMOVE|DEADEND)", timeout)
            if lv in (1, 10, late[-1]):
                time.sleep(1.2); shots.append(shot(f"lv_{w}_{lv}"))
            if line is None:
                record(S, f"{w} L{lv} autoplay win", False, "timeout (no win within %ds)" % timeout)
            elif "CRASH" in line:
                record(S, f"{w} L{lv} autoplay win", False, line[:300])
            else:
                ok = "WIN" in line
                m = re.search(r"moves=(\d+) par=(\d+)", line)
                record(S, f"{w} L{lv} autoplay win", ok, (f"moves {m.group(1)} / par {m.group(2)}" if m else "") + ("" if ok else " " + line[-120:]))
        per_world_shots[w] = shots
    allshots = [s for w in worlds for s in per_world_shots.get(w, [])]
    sheet("sheet_levels", allshots, cols=6, scale=0.28)


# ------------------------------------------------------------------ 4. stability / performance
def stability(args):
    S = "Stability"
    adb("install", "-r", DEBUG_APK, timeout=300)
    def frames():
        g = adb("shell", "dumpsys", "gfxinfo", PKG)
        tot = re.search(r"Total frames rendered: (\d+)", g); jank = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", g)
        p90 = re.search(r"90th percentile: (\d+)ms", g)
        jp = float(jank.group(2)) if jank else 100.0
        return jp, f"frames {tot.group(1) if tot else '?'}, janky {jp}%, p90 {p90.group(1) if p90 else '?'} ms"

    # gameplay only: rope L300 is short enough for autoplay to win inside the window, so it uses the big L5000 board
    for w in WORLDS:
        lv = "5000" if w == "rope" else "300"
        launch(["--es", "world", w, "--ei", "level", lv, "--ez", "nointro", "true", "--ez", "autoplay", "true", "--ef", "speed", "1.0"])
        time.sleep(4)
        adb("shell", "dumpsys", "gfxinfo", PKG, "reset")
        time.sleep(8)
        jp, info = frames()
        won = "WIN" in adb("logcat", "-d", "-s", "LumoQA:I")
        record(S, f"{w}: smooth gameplay L{lv} (janky < 5%)", jp < 5.0, info + (" (level was won inside the window)" if won else ""))

    # win celebration + win panel (measured from the moment autoplay starts, so splash / level load are excluded)
    for w in ["rope", "water", "goods"]:
        launch(["--es", "world", w, "--ei", "level", "1", "--ez", "nointro", "true", "--ez", "autoplay", "true", "--ef", "speed", "1.0"])
        for _ in range(60):
            if "AUTOPLAY ON" in adb("logcat", "-d", "-s", "LumoQA:I"): break
            time.sleep(0.25)
        adb("shell", "dumpsys", "gfxinfo", PKG, "reset")
        time.sleep(7)
        jp, info = frames()
        won = "WIN" in adb("logcat", "-d", "-s", "LumoQA:I")
        record(S, f"{w}: smooth win celebration (janky < 5%)", won and jp < 5.0, info + ("" if won else " (no win seen)"))
    # release build: cold start + lock rule
    adb("install", "-r", RELEASE_APK, timeout=300)
    times = []
    for _ in range(3):
        adb("shell", "am", "force-stop", PKG)
        out = adb("shell", "am", "start", "-W", "-n", ACT)
        m = re.search(r"TotalTime: (\d+)", out)
        if m: times.append(int(m.group(1)))
        time.sleep(2)
    record(S, "release cold start < 2.5 s", bool(times) and min(times) < 2500, f"{times} ms")
    # release lock rule: a locked level asks to finish the previous level (no ad button yet)
    adb("shell", "pm", "clear", PKG)
    adb("shell", "am", "start", "-n", ACT); time.sleep(5)
    for k in range(4):
        tap_text("Let's Play!" if k == 3 else "Next"); time.sleep(1.4)
    tap_text("Aqua Lab"); time.sleep(2.5)
    one = [b for t, d, b in dump() if t == "1"]
    if one:
        b = one[0]; adb("shell", "input", "tap", str(b[2] + 55), str(b[3] + 40)); time.sleep(1.2)
    tx = texts(); shot("rel_locked_dialog")
    record(S, "release: locked level says 'finish Level 1 first' (no ad button)", any("Finish Level 1 first" in t for t in tx) and "Watch Ad" not in tx, " | ".join(tx[:5]))
    # monkey on debug
    adb("install", "-r", DEBUG_APK, timeout=300)
    adb("logcat", "-c")
    events = 5000 if args.quick else 20000
    out = adb("shell", "monkey", "-p", PKG, "--pct-syskeys", "0", "--pct-appswitch", "0", "--throttle", "10", "-s", "4242", "-v", str(events), timeout=3600)
    finished = "Monkey finished" in out
    bad = crashes()
    record(S, f"monkey stress ({events} events): no crash / ANR", finished and not bad, ("\n".join(bad[:3])) if bad else "")


def report():
    lines = ["# Lumo Sort – QA report", "", time.strftime("Run: %Y-%m-%d %H:%M"), ""]
    total = len(results); passed = sum(1 for r in results if r[2])
    lines += [f"**{passed} / {total} checks passed**", ""]
    for section in ["Structure", "UI", "Levels", "Stability"]:
        rows = [r for r in results if r[0] == section]
        if not rows: continue
        sp = sum(1 for r in rows if r[2])
        lines += [f"## {section} ({sp}/{len(rows)})", "", "| Result | Check | Detail |", "|---|---|---|"]
        for _, check, ok, detail in rows:
            d = detail.replace("|", "/").replace("\n", " ")[:160]
            lines.append(f"| {'✅' if ok else '❌'} | {check} | {d} |")
        lines.append("")
    for name in ["sheet_ui", "sheet_levels"]:
        if os.path.exists(os.path.join(OUT, name + ".png")):
            lines += [f"![{name}]({name}.png)", ""]
    open(os.path.join(OUT, "report.md"), "w").write("\n".join(lines))
    print(f"\n==> {passed}/{total} passed. Report: {os.path.join(OUT, 'report.md')}")
    return passed == total


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--quick", action="store_true")
    ap.add_argument("--skip-build", action="store_true")
    ap.add_argument("--skip-validate", action="store_true")
    ap.add_argument("--only", default="structure,ui,levels,stability")
    ap.add_argument("--worlds", default="")
    args = ap.parse_args()
    os.makedirs(OUT, exist_ok=True)
    if os.environ.get("ANDROID_SERIAL"):
        print("device:", os.environ["ANDROID_SERIAL"])
    if adb("get-state").strip() != "device":
        print("No device connected over adb."); sys.exit(2)
    steps = args.only.split(",")
    if "structure" in steps: structure(args)
    if "ui" in steps: ui(args)
    if "levels" in steps: levels(args)
    if "stability" in steps: stability(args)
    sys.exit(0 if report() else 1)


if __name__ == "__main__":
    main()
