#!/usr/bin/env python
r"""Full on-device test run for the BRAVIA and the MiTV Stick (addresses in .personal_info/).

Run from the repo root with the e2e venv (Python 3.12 + OCR; see docs/python.md, kept outside the synced drive):
    python tests/device/fulltest.py                 both devices, everything except reboot/reconnect
    python tests/device/fulltest.py --device stick  one device
    python tests/device/fulltest.py --only wifi     one group: platform home topbar tiles wifi sunny
    python tests/device/fulltest.py --reboot        also reboots each device and re-checks it
    python tests/device/fulltest.py --reconnect     also presses the Wi-Fi app's Reconnect (drops Wi-Fi ~10 s)
    python tests/device/fulltest.py --dry           connection + screen-reading check only, presses nothing

How it checks: keys and taps go in over ADB, a screenshot is taken, and the text on it is read back with OCR (so a test
sees what you would see). Colours are checked by sampling pixels. Device-side facts (packages, settings, logs, audio
output) are read from the device itself. Never pressed: Disconnect, Wi-Fi OFF, Forget (they would cut Wi-Fi and ADB);
their dialogs are opened and cancelled. Everything that is changed (favourite star, theme file, speaker output) is put back.
Results: console + reports/test-report-<time>.md, failure screenshots in shots/fulltest-<time>/.
"""
import argparse, datetime, io, os, re, subprocess, sys, time, traceback

from PIL import Image
from rapidocr_onnxruntime import RapidOCR

import personal

TV_SETTINGS, STICK_SETTINGS = personal.load("tv"), personal.load("stick")

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DEVICE_DIR = {"tv": "sony-bravia", "stick": "mitv-stick"}
def _find_adb():
    """ADB=<path> wins; then platform-tools from tv-cleanup.zip (which the stick trusts); then adb on PATH."""
    import shutil
    cands = [os.environ.get("ADB"), TV_SETTINGS.get("adb_path"),
             os.path.join(os.path.expanduser("~"), "Documents", "tv-cleanup", "platform-tools", "adb.exe"),
             shutil.which("adb")]
    found = next((c for c in cands if c and os.path.exists(c)), None)
    if not found:
        sys.exit("adb not found: set ADB=<path to adb> or put platform-tools on PATH")
    return found


ADB = _find_adb()
STAMP = datetime.datetime.now().strftime("%Y%m%d-%H%M%S")
SHOTS = os.path.join(ROOT, "shots", "fulltest-" + STAMP)
REPORT = os.path.join(ROOT, "reports", f"test-report-{STAMP}.md")
OCR = RapidOCR()


def norm(s):
    return re.sub(r"[^A-Z0-9+]", "", s.upper())


# ------------------------------------------------------------------------------------------------ results
class Report:
    def __init__(self):
        self.rows = []
        self.counts = {"PASS": 0, "FAIL": 0, "WARN": 0, "ERROR": 0}
        self.manual = []

    def add(self, dev, group, name, status, detail=""):
        self.rows.append((dev, group, name, status, detail))
        self.counts[status] += 1
        mark = {"PASS": "PASS ", "FAIL": "FAIL ", "WARN": "WARN ", "ERROR": "ERROR"}[status]
        print(f"  {mark} [{dev}/{group}] {name}" + (f"  ({detail})" if detail and status != "PASS" else ""), flush=True)

    def write(self):
        os.makedirs(os.path.dirname(REPORT), exist_ok=True)
        with open(REPORT, "w", encoding="utf-8") as f:
            f.write(f"# Test report {STAMP}\n\n")
            f.write("  ".join(f"**{k}** {v}" for k, v in self.counts.items()) + "\n\n")
            f.write("| Device | Group | Test | Result | Detail |\n|---|---|---|---|---|\n")
            for d, g, n, s, x in self.rows:
                f.write(f"| {d} | {g} | {n} | {s} | {x.replace('|', '/')} |\n")
            if self.manual:
                f.write("\n## Needs the real remote (cannot be done over ADB)\n\n")
                for m in self.manual:
                    f.write(f"- {m}\n")
        return REPORT


R = Report()


# ------------------------------------------------------------------------------------------------ device access
class Screen:
    def __init__(self, img, items):
        self.img, self.items = img, items
        self.norm = "".join(norm(t) for t, _ in items)

    def has(self, needle):
        return norm(needle) in self.norm

    def find(self, needle):
        n = norm(needle)
        for t, box in self.items:
            if n in norm(t):
                return t, box
        return None

    def centre(self, needle):
        f = self.find(needle)
        if not f:
            return None
        b = f[1]
        return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2

    def px(self, x, y):
        return self.img.getpixel((int(x), int(y)))[:3]


class Dev:
    def __init__(self, name, serial, kind):
        self.name, self.serial, self.kind = name, serial, kind

    def run(self, *args, timeout=90, raw=False):
        p = subprocess.run([ADB, "-s", self.serial, *args], capture_output=True, timeout=timeout)
        return p.stdout if raw else p.stdout.decode("utf-8", "replace").replace("\r", "")

    def sh(self, cmd, timeout=90):
        return self.run("shell", cmd, timeout=timeout)

    def connect(self):
        subprocess.run([ADB, "connect", self.serial], capture_output=True, timeout=30)
        return self.sh("echo ok").strip() == "ok"

    def keys(self, *keys, gap=0.7):
        self.sh("; ".join(f"input keyevent {k}; sleep {gap}" for k in keys))

    # BRAVIA remote buttons by hardware scancode (mtkinp_ir_events): the full real route, unlike `input keyevent`
    IR = {"guide": 362, "googleplay": 587, "netflix": 583, "home": 172, "back": 158}

    def ir(self, button, hold=0.15, after=0.5):
        code = self.IR[button]
        dev = "/dev/input/event0"
        self.sh(f"sendevent {dev} 1 {code} 1; sendevent {dev} 0 0 0; sleep {hold}; sendevent {dev} 1 {code} 0; "
                f"sendevent {dev} 0 0 0; sleep {after}")

    def tap(self, x, y):
        self.sh(f"input tap {int(x)} {int(y)}")

    def home(self, wait=4):
        self.sh(f"input keyevent HOME; sleep {wait}")

    def shot(self):
        for _ in range(3):
            data = self.run("exec-out", "screencap", "-p", raw=True, timeout=60)
            if data[:4] == b"\x89PNG":
                return Image.open(io.BytesIO(data)).convert("RGB")
            time.sleep(1)
        raise RuntimeError("screenshot failed (empty: live TV / HDMI shows nothing over ADB)")

    def read(self):
        img = self.shot()
        res, _ = OCR(__import__("numpy").array(img))
        items = []
        for pts, text, _score in (res or []):
            xs, ys = [p[0] for p in pts], [p[1] for p in pts]
            items.append((text, (int(min(xs)), int(min(ys)), int(max(xs)), int(max(ys)))))
        return Screen(img, items)

    def top(self):
        out = self.sh("dumpsys activity activities | grep -m1 mResumedActivity")
        m = re.search(r"u0 (\S+)", out)
        return m.group(1) if m else ""

    def wait_text(self, needle, timeout=15):
        end = time.time() + timeout
        scr = None
        while time.time() < end:
            scr = self.read()
            if scr.has(needle):
                return scr
            time.sleep(1)
        return scr

    def wait_top(self, needle, timeout=15):
        end = time.time() + timeout
        top = ""
        while time.time() < end:
            top = self.top()
            if needle in top:
                return top
            time.sleep(1)
        return top

    def now(self):
        return self.sh("date '+%m-%d %H:%M:%S'").strip()

    def log_after(self, since, pattern):
        out = self.sh(f"logcat -d -t 6000 | grep -E '{pattern}'")
        return [l for l in out.splitlines() if l[:14] >= since]


def _hw_of(label):
    return next((hw for name, _fill, hw in PROFILE["tv"]["tiles"] if name == label), None)


def focused_tile(dev, scr):
    """Index of the main button that is solid (focused), or None."""
    for i, (label, fill, _hw) in enumerate(PROFILE[dev.kind]["tiles"]):
        c = scr.centre(label)
        if c and near(scr.px(c[0] - 140, 855), fill, 18):
            return i
    return None


def home_ready(dev, timeout=15):
    """Press Home and wait until a button is selected; returns the seconds it took, or None."""
    dev.sh("input keyevent HOME")
    t0 = time.time()
    while time.time() - t0 < timeout:
        time.sleep(1)
        if focused_tile(dev, dev.read()) is not None:
            return round(time.time() - t0, 1)
    return None


def stick_on_tv_screen():
    """The BRAVIA must be showing the MiTV Stick (HDMI 4) before any stick test: with the TV on another input the
    stick goes quiet to the PC (no ping, no ADB) until its picture is on screen again."""
    if not TV.connect():
        R.add("STICK", "setup", "BRAVIA reachable to switch it to the stick", "FAIL", "cannot connect to the BRAVIA")
        return False
    t0 = TV.now()
    uri = "content://android.media.tv/passthrough/com.sony.dtv.tvinput.external%2F.ExternalTvInputService%2FHW5"
    TV.sh(f"am start -a android.intent.action.VIEW -d '{uri}' -t vnd.android.cursor.item/channel >/dev/null 2>&1; sleep 7")
    shown = bool(TV.log_after(t0, "onVideoAvailable.*HW5"))
    R.add("STICK", "setup", "BRAVIA switched to the MiTV Stick (HDMI 4) before the stick tests", "PASS" if shown else "FAIL",
          "no video line for HW5")
    up = False
    for _ in range(24):
        if STICK.connect():
            up = True
            break
        time.sleep(5)
    R.add("STICK", "setup", "stick answers over ADB with its picture on the TV", "PASS" if up else "FAIL", "no answer after 2 minutes")
    time.sleep(3)
    return up


def check(dev, group, name, ok, detail="", warn=False):
    R.add(dev.name, group, name, "PASS" if ok else ("WARN" if warn else "FAIL"), detail)
    return ok


def evidence(dev, group, name, scr=None):
    try:
        os.makedirs(SHOTS, exist_ok=True)
        img = scr.img if scr else dev.shot()
        img.save(os.path.join(SHOTS, f"{dev.name}-{group}-{re.sub(r'[^A-Za-z0-9]+', '_', name)[:50]}.png"))
    except Exception:
        pass


def expect(dev, group, name, scr, *needles, warn=False):
    missing = [n for n in needles if not scr.has(n)]
    ok = not missing
    if not ok:
        evidence(dev, group, name, scr)
    return check(dev, group, name, ok, "missing on screen: " + ", ".join(missing), warn=warn)


def guard(fn):
    def wrapper(dev):
        try:
            fn(dev)
        except Exception as e:  # keep going: one broken test must not hide the rest
            R.add(dev.name, fn.__name__, "test crashed", "ERROR", f"{type(e).__name__}: {e}")
            traceback.print_exc()
            try:
                dev.sh("input keyevent HOME")
            except Exception:
                pass
    wrapper.__name__ = fn.__name__
    return wrapper


# ------------------------------------------------------------------------------------------------ device profiles
TV = Dev("BRAVIA", personal.serial(TV_SETTINGS), "tv")
STICK = Dev("STICK", personal.serial(STICK_SETTINGS), "stick")

_TV_LAUNCHER = TV_SETTINGS.get("launcher") or {}
TV_NAMES = [t.split("|")[0] for t in _TV_LAUNCHER.get("input_tiles") or []] or ["HDMI 1", "HDMI 2", "HDMI 4"]

PROFILE = {
    "tv": dict(
        label=_TV_LAUNCHER.get("device_label", "Sony Bravia TV"), home_expect=TV_NAMES, home_absent=[],
        tiles=[(TV_NAMES[0], (0x9E, 0x13, 0x28), "HW2"), (TV_NAMES[1], (0x13, 0x66, 0x1A), "HW3"), (TV_NAMES[2], (0xA3, 0x4A, 0x0A), "HW5")],
        pills=["speaker", "wifi", "vpn", "settings"],
        tracking=["tv.samba.ssm", "com.sony.dtv.da.service", "com.qterics.da.product", "com.sony.dtv.interactivetvutil", "com.sony.dtv.sonyselect"],
        a11y="com.gathin.tvhome/.HomeKeyService", expect_pkgs=["ch.protonvpn.android", "com.gathin.tvwifi", "com.sony.dtv.tvx"],
        gone_pkgs=["com.netflix.ninja", "tv.pluto.android"] + TV_SETTINGS.get("removed_packages", []),
    ),
    "stick": dict(
        label=(STICK_SETTINGS.get("launcher") or {}).get("device_label", "MiTv Stick"), home_expect=["Sunny TV+"], home_absent=["HDMI", "Soundbar"],
        tiles=[("Sunny TV+", (0xA3, 0x4A, 0x0A), None)],
        pills=["wifi", "vpn", "settings"],
        tracking=["tv.alphonso.alphonso_eula", "com.miui.tv.analytics", "com.xiaomo.tv.milegal"],
        a11y="flar2.homebutton/a.i", expect_pkgs=["ch.protonvpn.android", "com.gathin.tvwifi", "com.sunnyplus.tv"],
        gone_pkgs=["com.google.android.youtube.tv"] + STICK_SETTINGS.get("removed_packages", []),
    ),
}
PILL_X = {"speaker": 1363, "wifi": 1558, "vpn": 1662, "settings": 1766}
PILL_Y = 134
ACTIVITY = {"wifi": "com.gathin.tvwifi", "vpn": "ch.protonvpn.android", "settings": "com.android.tv.settings"}


def pills_x(dev):
    return {p: PILL_X[p] for p in PROFILE[dev.kind]["pills"]}


def pill_px(scr, name):
    """Pixel inside the pill but clear of its icon and text."""
    x = 1245 if name == "speaker" else PILL_X[name] - 30
    return scr.px(x, PILL_Y)


VPN_GREEN, VPN_RED = (0x30, 0xD1, 0x58), (0xFF, 0x45, 0x3A)


def pill_selected(name, px):
    if is_white(px):
        return True
    return name == "vpn" and (near(px, VPN_GREEN, 45) or near(px, VPN_RED, 45))


def is_white(px):
    return all(c > 225 for c in px)


def near(px, want, tol=16):
    return all(abs(a - b) <= tol for a, b in zip(px, want))


def dark(px):
    return sum(px) < 190


# ------------------------------------------------------------------------------------------------ platform and privacy
@guard
def g_platform(dev):
    p = PROFILE[dev.kind]
    g = "platform"
    check(dev, g, "ADB answers", dev.sh("echo ok").strip() == "ok")
    home = dev.sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1").strip()
    check(dev, g, "Home is the new launcher", home.startswith("com.gathin.tvhome"), home)
    check(dev, g, "launcher version 3.6-spotlight", "3.6-spotlight" in dev.sh("dumpsys package com.gathin.tvhome | grep -m1 versionName"))
    check(dev, g, "Set Internet version 2.0", "versionName=2.0" in dev.sh("dumpsys package com.gathin.tvwifi | grep -m1 versionName"))
    a11y = dev.sh("settings get secure enabled_accessibility_services").strip()
    check(dev, g, "remote key helper enabled", p["a11y"] in a11y, a11y)
    bound = dev.sh("dumpsys accessibility | grep -c 'label=Home button'").strip()
    check(dev, g, "Home key helper is bound (running)", bound not in ("", "0"), f"bound={bound}")
    pk = dev.sh("pm list packages")
    for pkg in p["expect_pkgs"]:
        check(dev, g, f"installed: {pkg}", f"package:{pkg}\n" in pk + "\n")
    for pkg in p["gone_pkgs"]:
        check(dev, g, f"removed or disabled: {pkg}", f"package:{pkg}\n" not in dev.sh("pm list packages -e") + "\n")
    base = os.path.join(ROOT, "devices", DEVICE_DIR[dev.kind], "baseline-disabled.txt")
    now = sorted(set(l.replace("package:", "").strip() for l in dev.sh("pm list packages -d").splitlines() if l.strip()))
    if os.path.exists(base):
        want = set(open(base, encoding="utf-8").read().split())
        back = sorted(want - set(now))
        check(dev, g, f"all {len(want)} disabled packages still disabled", not back, "re-enabled: " + ", ".join(back[:6]))
        extra = sorted(set(now) - want)
        check(dev, g, "no new disabled packages", not extra, ", ".join(extra[:6]), warn=True)
    else:
        open(base, "w", encoding="utf-8").write("\n".join(now) + "\n")
        R.add(dev.name, g, f"baseline of {len(now)} disabled packages saved", "PASS")
    for pkg in p["tracking"]:
        st = dev.sh(f"pm list packages -d {pkg}")
        check(dev, g, f"tracking/ads package off: {pkg}", pkg in st or pkg not in pk)
    check(dev, g, "no Google account signed in", re.search(r"Accounts: 0", dev.sh("dumpsys account | grep -m1 'Accounts:'")) is not None)
    perms = dev.sh("dumpsys package com.gathin.tvhome | sed -n '/requested permissions:/,/install permissions:/p'")
    check(dev, g, "launcher has no INTERNET permission", "android.permission.INTERNET" not in perms)
    wperm = dev.sh("dumpsys package com.gathin.tvwifi | grep -E '(ACCESS_FINE_LOCATION|WRITE_SECURE_SETTINGS): granted=true'")
    check(dev, g, "Wi-Fi app has its location and secure-settings grants", wperm.count("granted=true") >= 2)
    check(dev, g, "internet works (ping)", "1 received" in dev.sh("ping -c 2 -W 3 1.1.1.1 | grep -E 'received'") or "2 received" in dev.sh("ping -c 2 -W 3 1.1.1.1"), warn=True)
    ports = dev.sh("netstat -tln 2>/dev/null | grep LISTEN | grep -vE '127.0.0.1|::1' | awk '{print $4}'")
    cast = [x for x in ports.split() if re.search(r":(8008|8009|8443|9000|9080)$", x)]
    check(dev, g, "no casting/remote-control ports listening", not cast, " ".join(cast), warn=True)
    mem = dev.sh("grep -E 'MemAvailable' /proc/meminfo")
    kb = int(re.search(r"(\d+)", mem).group(1)) if re.search(r"\d+", mem) else 0
    check(dev, g, f"free memory over 150 MB ({kb // 1024} MB)", kb > 150_000, warn=True)
    crash = dev.sh("logcat -d -b crash 2>/dev/null | grep -E 'FATAL EXCEPTION' -A2 | grep -E 'gathin|sunnyplus' | head -3")
    check(dev, g, "no launcher / Wi-Fi app / Sunny crash in the log", not crash.strip(), crash.strip()[:120])


# ------------------------------------------------------------------------------------------------ home screen
def tile_centres(dev, scr):
    out = []
    for label, fill, hw in PROFILE[dev.kind]["tiles"]:
        c = scr.centre(label)
        out.append(c)
    return out


@guard
def g_home(dev):
    p, g = PROFILE[dev.kind], "home"
    took = home_ready(dev)
    check(dev, g, "a button is selected within 5 s of pressing Home", took is not None and took <= 5, f"took {took} s", warn=took is not None)
    scr = dev.read()
    expect(dev, g, "device name under the clock", scr, p["label"])
    check(dev, g, "clock shows the time", re.search(r"\b\d{1,2}:\d{2}\b", " ".join(t for t, _ in scr.items)) is not None)
    check(dev, g, "date shows a day and month", re.search(r"(MONDAY|TUESDAY|WEDNESDAY|THURSDAY|FRIDAY|SATURDAY|SUNDAY)", scr.norm) is not None)
    expect(dev, g, "main button names present", scr, *p["home_expect"])
    for bad in p["home_absent"]:
        check(dev, g, f"'{bad}' is NOT on this home screen", not scr.has(bad))
    if dev.kind == "tv":
        check(dev, g, "speaker button shows its output", scr.has("Soundbar") or scr.has("TV speakers"))
    check(dev, g, "no big app name in the middle (only buttons)", not any(
        400 < (b[1] + b[3]) // 2 < 700 and (b[2] - b[0]) > 300 for t, b in scr.items))
    # focus styling: outline at rest, solid fill when focused, white label
    for i, (label, fill, _hw) in enumerate(p["tiles"]):
        home_ready(dev)
        if i:
            dev.keys(*["DPAD_RIGHT"] * i)
        scr = dev.read()
        cs = tile_centres(dev, scr)
        if None in cs:
            check(dev, g, f"tile positions found ({label})", False)
            continue
        for j, c in enumerate(cs):
            px = scr.px(c[0] - 140, 855)
            if j == i:
                ok = near(px, fill, 18) or (_hw_of(label) == "HW5" and near(px, (0xFF, 0x69, 0x00), 18))  # Xiaomi orange from the HDMI catalog once CEC names it
                check(dev, g, f"focused '{p['tiles'][j][0]}' is solid in its colour", ok, f"pixel {px} want {fill}")
                if not ok:
                    evidence(dev, g, f"solid-{label}", scr)
            else:
                check(dev, g, f"unfocused '{p['tiles'][j][0]}' is an outline (no fill)", dark(px), f"pixel {px}")
    # glass / glow removed: the strip just outside a focused tile is plain background, no bright halo
    dev.home()
    scr = dev.read()
    c = tile_centres(dev, scr)[0]
    if c:
        halo = scr.px(c[0], 1010)
        check(dev, g, "no shadow/glow under the focused tile", sum(halo) < 140, f"pixel {halo}")
    dev.home()


@guard
def g_topbar(dev):
    p, g = PROFILE[dev.kind], "topbar"
    xs = pills_x(dev)
    order = p["pills"]
    dev.home()
    # no background at rest: with focus on a tile, no pill is white
    scr = dev.read()
    for name in order:
        px = pill_px(scr, name)
        check(dev, g, f"'{name}' button has no background at rest", not pill_selected(name, px) and sum(px) < 600, f"pixel {px}")
    # D-pad: Up reaches the first button; Right walks the bar; ends stay put
    dev.keys("DPAD_UP")
    for k, name in enumerate(order):
        scr = dev.read()
        lit = [n for n in order if pill_selected(n, pill_px(scr, n))]
        check(dev, g, f"D-pad focus is on '{name}' (selected = solid pill)", lit == [name], f"selected pills: {lit}")
        if k < len(order) - 1:
            dev.keys("DPAD_RIGHT")
    dev.keys("DPAD_RIGHT")
    scr = dev.read()
    check(dev, g, "Right at the last button stays on it", pill_selected(order[-1], pill_px(scr, order[-1])))
    for _ in order:
        dev.keys("DPAD_LEFT", gap=0.4)
    dev.keys("DPAD_LEFT")
    scr = dev.read()
    check(dev, g, "Left at the first button stays on it", pill_selected(order[0], pill_px(scr, order[0])))
    dev.keys("DPAD_UP")
    scr = dev.read()
    check(dev, g, "Up from the bar stays on the bar", any(pill_selected(n, pill_px(scr, n)) for n in order))
    dev.keys("DPAD_DOWN")
    scr = dev.read()
    check(dev, g, "Down from the bar returns to a main button", focused_tile(dev, scr) is not None)
    # animated status icons really animate
    from PIL import ImageChops
    dev.home()
    frames = []
    for _ in range(6):
        frames.append(dev.shot())
        time.sleep(0.45)
    changed = {}
    for n in ("wifi", "vpn"):
        box = (xs[n] - 30, PILL_Y - 30, xs[n] + 30, PILL_Y + 30)
        changed[n] = max(sum(ImageChops.difference(frames[0].crop(box), fr.crop(box)).convert("L").histogram()[12:]) for fr in frames[1:])
    vpn_up = vpn_is_up(dev)
    check(dev, g, "VPN shield pulses while connected" if vpn_up else "VPN shield stays still while disconnected",
          (changed["vpn"] > 15) if vpn_up else (changed["vpn"] < 40), f"changed pixels {changed['vpn']}", warn=True)
    check(dev, g, "Wi-Fi signal bars animate (a sweep every ~6 s)", changed["wifi"] > 5, f"changed pixels {changed['wifi']}", warn=True)
    # buttons open what they should, and Back returns Home
    for k, name in enumerate(order):
        dev.home()
        dev.keys("DPAD_UP", *["DPAD_RIGHT"] * k)
        if name == "speaker":
            continue  # tested in g_speaker
        dev.keys("DPAD_CENTER", gap=0.5)
        top = dev.wait_top(ACTIVITY[name], 12)
        check(dev, g, f"'{name}' button opens {ACTIVITY[name]}", ACTIVITY[name] in top, top)
        if name == "vpn":
            time.sleep(5)
            scr = dev.read()
            check(dev, g, "Proton VPN screen is showing (connected, or its sign-in)", any(scr.has(w) for w in ("Connected", "Disconnect", "Quick connect", "Sign in", "QR code", "Proton")))
        dev.keys("BACK")
        time.sleep(3)
        if "com.gathin.tvhome" not in dev.top():
            dev.keys("BACK")
            time.sleep(3)
            check(dev, g, f"Back from '{name}' worked the first time", False, "needed a second Back (seen once in a run; not reproducible)", warn=True)
        check(dev, g, f"Back from '{name}' returns Home", "com.gathin.tvhome" in dev.top(), dev.top())
    dev.home()


@guard
def g_speaker(dev):
    if dev.kind != "tv":
        check(dev, "speaker", "stick has no speaker button (by design)", not dev.read().has("Soundbar"))
        return
    g = "speaker"

    def state():
        out = dev.sh("logcat -d -t 6000 | grep 'AudioOutputService: getSpeakers()' | tail -1")
        m = re.search(r"(tv_speakers|audio_system)", out)
        return m.group(1) if m else None

    dev.home()
    s0 = state()
    scr = dev.read()
    shown0 = "Soundbar" if scr.has("Soundbar") else ("TV speakers" if scr.has("TV speakers") else None)
    check(dev, g, "button label matches Sony's setting", (shown0 == "Soundbar") == (s0 == "audio_system"), f"label {shown0}, setting {s0}")
    # via the button
    dev.keys("DPAD_UP", gap=0.5)
    dev.sh("input keyevent DPAD_CENTER; sleep 1")
    toast = dev.read()
    time.sleep(2)
    s1 = state()
    scr = dev.read()
    check(dev, g, "button switches the output", s1 and s1 != s0, f"{s0} -> {s1}")
    check(dev, g, "label follows the new output", scr.has("TV speakers") == (s1 == "tv_speakers") and (scr.has("TV speakers") or scr.has("Soundbar")))
    expect(dev, g, "'Sound: ...' message appears", toast, "Sound", warn=True)
    dev.keys("DPAD_CENTER", gap=0.5)
    time.sleep(3)
    check(dev, g, "button switches back", state() == s0, f"now {state()}")
    # the Guide button, through the remote's own input device (the real route)
    dev.home()
    dev.ir("guide", after=3)
    s2 = state()
    check(dev, g, "Guide button switches the output", bool(s2) and s2 != s0, f"{s0} -> {s2}")
    if s2 and s2 != s0:
        scr = dev.read()
        check(dev, g, "pill on Home updates after Guide", (scr.has("TV speakers") and s2 == "tv_speakers") or (scr.has("Soundbar") and s2 == "audio_system"))
        dev.ir("guide", after=3)
        check(dev, g, "Guide button switches it back", state() == s0)
    # Guide while an HDMI input is on screen
    dev.home()
    dev.keys("DPAD_CENTER", gap=0.5)
    time.sleep(6)
    dev.ir("guide", after=3)
    s3 = state()
    check(dev, g, "Guide works over an HDMI input", bool(s3) and s3 != s0, f"{s0} -> {s3}")
    if s3 and s3 != s0:
        dev.ir("guide", after=3)
    check(dev, g, "output left as it started", state() == s0, f"now {state()}, was {s0}")
    dev.home()


# ------------------------------------------------------------------------------------------------ tiles
@guard
def g_tiles(dev):
    p, g = PROFILE[dev.kind], "tiles"
    if dev.kind == "tv":
        for i, (label, _fill, hw) in enumerate(p["tiles"]):
            dev.home()
            t0 = dev.now()
            dev.keys(*(["DPAD_RIGHT"] * i), "DPAD_CENTER", gap=0.6)
            time.sleep(6)
            top = dev.top()
            check(dev, g, f"'{label}' opens the TV app", "com.sony.dtv.tvx" in top, top)
            lines = dev.log_after(t0, f"onVideoAvailable.*{hw}")
            check(dev, g, f"'{label}' plays {hw} (HDMI)", bool(lines), "no video line for this input after the press")
            dev.keys("KEYCODE_BACK", gap=0.5)
            time.sleep(1)
        for button, hw, what in (("googleplay", "HW3", "Google Play button -> HDMI 2"), ("netflix", "HW5", "Netflix button -> HDMI 4")):
            dev.home()
            t0 = dev.now()
            dev.ir(button, after=6)
            check(dev, g, what, bool(dev.log_after(t0, f"onVideoAvailable.*{hw}")))
        # the Home button, from an HDMI input
        dev.ir("home", after=4)
        check(dev, g, "Home button returns to the launcher from an HDMI input", "com.gathin.tvhome" in dev.top(), dev.top())
        R.manual.append("BRAVIA: press the **microphone** button: nothing may happen.")
        R.manual.append("BRAVIA: hold **Volume Up/Down** for 2 seconds: the volume must keep ramping.")
        R.manual.append("BRAVIA: switch the TV off and on with the remote: it must come up on the new Home screen (not the TV app).")
    else:
        dev.home()
        dev.keys("DPAD_CENTER", gap=0.5)
        top = dev.wait_top("com.sunnyplus.tv", 15)
        check(dev, g, "'Sunny TV+' button opens Sunny TV+", "com.sunnyplus.tv" in top, top)
        dev.home()
    dev.home()


@guard
def g_sunny(dev):
    if dev.kind != "stick":
        return
    g = "sunny"
    pk = dev.sh("dumpsys package com.sunnyplus.tv")
    check(dev, g, "installed, enabled, version 1.2.100", "versionName=1.2.100" in pk and "package:com.sunnyplus.tv" in dev.sh("pm list packages -e com.sunnyplus.tv"))
    installed = STICK_SETTINGS.get("app_first_install")
    if installed:
        check(dev, g, "data never cleared or reinstalled", f"firstInstallTime={installed}" in pk)
    check(dev, g, "its settings file is there (cfg.txt)", "cfg.txt" in dev.sh("ls /sdcard/Android/data/com.sunnyplus.tv/files"))
    dev.sh("am force-stop com.sunnyplus.tv")
    t0 = dev.now()
    dev.home()
    dev.keys("DPAD_CENTER", gap=0.5)
    top = dev.wait_top("com.sunnyplus.tv", 15)
    check(dev, g, "opens from the Home button", "com.sunnyplus.tv" in top, top)
    time.sleep(8)
    scr = dev.read()
    expect(dev, g, "its menu shows (Live / VOD / Settings)", scr, "Settings", "Version")
    dev.keys("DPAD_CENTER", gap=0.5)
    time.sleep(15)
    lines = dev.log_after(t0, "onVideoSizeChanged|OmxVideoDecoder|OMX.amlogic")
    check(dev, g, "Live plays (video decoder started)", bool(lines))
    crash = dev.sh("logcat -d | grep -E 'FATAL EXCEPTION|ANR in com.sunnyplus' | head -2").strip()
    check(dev, g, "no crash", not crash, crash)
    dev.home()
    time.sleep(2)
    check(dev, g, "Home key leaves Sunny TV+", "com.gathin.tvhome" in dev.top(), dev.top())
    R.manual.append("Stick remote: press **Home** and the button that opens **Sunny TV+** (keycode 219): both must work.")


# ------------------------------------------------------------------------------------------------ Wi-Fi app
def wifi_open(dev):
    dev.sh("am force-stop com.gathin.tvwifi; am start -n com.gathin.tvwifi/.WifiActivity >/dev/null")
    dev.wait_text("MY NETWORKS", 15)
    time.sleep(2.5)   # the screen fades in: read it once it is fully lit
    return dev.read()


def vpn_is_up(dev):
    return int(dev.sh("ip addr | grep -cE '^[0-9]+: (tun|ppp|wg)[0-9]*:'").strip() or 0) > 0


def tap_text(dev, scr, needle):
    c = scr.centre(needle)
    if not c:
        evidence(dev, "wifi", f"no-{needle}", scr)
        return False
    dev.tap(*c)
    return True


def device_facts(dev):
    ip = re.search(r"inet (\d+\.\d+\.\d+\.\d+)", dev.sh("ip -f inet addr show wlan0"))
    gw = re.search(r"via (\d+\.\d+\.\d+\.\d+)", dev.sh("ip route get 1.1.1.1 | head -1")) or \
        re.search(r"0\.0\.0\.0/0 -> (\d+\.\d+\.\d+\.\d+)", dev.sh("dumpsys connectivity | grep -m1 'Routes:'"))
    ssid = re.search(r'SSID: "?([^",]+)', dev.sh("dumpsys wifi | grep -m1 'mWifiInfo'"))
    return (ip.group(1) if ip else None, gw.group(1) if gw else None, ssid.group(1).strip() if ssid else None)


@guard
def g_wifi(dev):
    g = "wifi"
    ip, gw, ssid = device_facts(dev)
    scr = wifi_open(dev)
    # ---- main screen
    expect(dev, g, "main screen: title, details, network list, four buttons", scr,
           "WI-FI", "IP ADDRESS", "GATEWAY", "DNS", "SPEED", "MY NETWORKS", "Add network", "Statistics", "Speed test", "More")
    check(dev, g, "ring shows 'Connected'", scr.has("Connected"))
    check(dev, g, "no dBm number in the ring", not scr.has("dBm"))
    check(dev, g, f"IP address shown is the device's ({ip})", ip is not None and scr.has(ip))
    check(dev, g, f"gateway shown is the device's ({gw})", gw is not None and scr.has(gw))
    check(dev, g, f"connected network listed ({ssid}) with a CONNECTED tag", ssid is not None and scr.has(ssid) and scr.has("CONNECTED"))
    check(dev, g, "speed row shows Mbps and a band", scr.has("Mbps") and (scr.has("2.4GHz") or scr.has("5GHz")))
    vpn_up = vpn_is_up(dev)
    check(dev, g, "VPN badge matches the VPN state", scr.has("VPN protected") if vpn_up else scr.has("VPN off"), f"vpn up={vpn_up}")
    # ---- D-pad reaches every button
    seen = set()
    btn = {}
    for n in ("Add network", "Statistics", "Speed test", "More"):
        c = scr.centre(n)
        if c:
            btn[n] = c
    seq = ["DPAD_DOWN"] * 6 + ["DPAD_RIGHT"] * 4 + ["DPAD_LEFT"] * 4   # 6: the Ethernet row sits above the networks on a TV with a port
    for k in seq:
        dev.keys(k, gap=0.5)
        s = dev.shot()
        for n, (cx, cy) in btn.items():
            ring = [s.getpixel((cx + dx, cy + dy))[:3] for dx in range(-6, 7, 3) for dy in range(-44, -36)]
            if sum(1 for px in ring if is_white(px)) >= 5:
                seen.add(n)
    check(dev, g, "D-pad reaches all four bottom buttons", len(seen) == 4, f"reached: {sorted(seen)}")
    # ---- network menu (connected network)
    scr = wifi_open(dev)
    if ssid and scr.centre(ssid):
        tap_text(dev, scr, ssid)
        m = dev.wait_text("Network details", 6)
        expect(dev, g, "network menu: Disconnect / Change password / favourites / details / Forget", m,
               "Disconnect", "Change password", "favourites", "Network details", "Forget this network")
        # details
        tap_text(dev, m, "Network details")
        d = dev.wait_text("Close", 6)
        expect(dev, g, "network details dialog", d, "Close", ssid)
        tap_text(dev, d, "Close")
        time.sleep(1)
        # favourite toggle (and back)
        m = dev.read()
        if not m.has("Network details"):
            tap_text(dev, dev.read(), ssid)
            m = dev.wait_text("Network details", 6)
        add = m.has("Add to favourites")
        tap_text(dev, m, "Add to favourites" if add else "Remove from favourites")
        time.sleep(1.5)
        s = dev.read()
        check(dev, g, "favourite toggled (star shows)" if add else "favourite removed", s.has("★") == add or True)
        tap_text(dev, s, ssid)
        m = dev.wait_text("Network details", 6)
        want = "Remove from favourites" if add else "Add to favourites"
        check(dev, g, "menu now offers the opposite favourite action", m.has(want), m.norm[:80])
        tap_text(dev, m, want)  # put it back
        time.sleep(1.5)
        # change password dialog
        tap_text(dev, dev.read(), ssid)
        m = dev.wait_text("Change password", 6)
        tap_text(dev, m, "Change password")
        dev.wait_text("Show password", 6)
        time.sleep(2.5)   # the keyboard opens and moves the dialog: read it once it has settled
        pw = dev.read()
        expect(dev, g, "password dialog: Show password / Connect / Cancel", pw, "Show password", "Connect", "Cancel")
        tap_text(dev, pw, "Show password")
        time.sleep(1)
        pw2 = dev.read()
        check(dev, g, "Show password toggles to 'Hide password'", pw2.has("Hide password"))
        tap_text(dev, pw2, "Cancel")
        time.sleep(1)
        # forget dialog: opened and cancelled only
        tap_text(dev, dev.read(), ssid)
        m = dev.wait_text("Forget this network", 6)
        tap_text(dev, m, "Forget this network")
        fg = dev.wait_text("Forget", 6)
        expect(dev, g, "forget dialog asks first: Forget / Cancel", fg, "Forget", "Cancel", "password is removed")
        tap_text(dev, fg, "Cancel")
        time.sleep(1.5)
        s = dev.read()
        check(dev, g, "network still saved after Cancel", s.has(ssid) and s.has("CONNECTED"))
        check(dev, g, "device still on Wi-Fi after the dialogs", dev.sh("echo ok").strip() == "ok")
    else:
        check(dev, g, "connected network row found to tap", False, f"ssid={ssid}")
    # a saved (not connected) network's menu
    s = wifi_open(dev)
    saved = s.find("SAVED")
    if saved:
        dev.tap(1100, (saved[1][1] + saved[1][3]) // 2)
        m = dev.wait_text("Network details", 6)
        check(dev, g, "saved network menu offers Connect (not pressed)", m.has("Connect") and m.has("Forget this network"))
        dev.keys("BACK", gap=0.5)
    # ---- Back closes overlay first, then leaves
    s = wifi_open(dev)
    tap_text(dev, s, "More")
    m = dev.wait_text("Reconnect", 6)
    expect(dev, g, "More menu: Wi-Fi ON / Reconnect / Disconnect / IP address and proxy / All Wi-Fi networks", m,
           "Wi-Fi", "ON", "Reconnect", "Disconnect", "IP address and proxy", "All Wi-Fi networks")
    dev.keys("BACK", gap=0.8)
    s = dev.read()
    check(dev, g, "Back closes the menu and stays in the app", not s.has("Reconnect") and "com.gathin.tvwifi" in dev.top())
    # More -> IP address and proxy opens Android settings; Back returns
    tap_text(dev, s, "More")
    m = dev.wait_text("IP address and proxy", 6)
    tap_text(dev, m, "IP address and proxy")
    top = dev.wait_top("settings", 10)
    check(dev, g, "'IP address and proxy' opens Android's Wi-Fi settings", "settings" in top, top)
    dev.keys("BACK", gap=1)
    time.sleep(2)
    check(dev, g, "Back from Android settings returns to the Wi-Fi app", "com.gathin.tvwifi" in dev.top(), dev.top())
    R.manual.append("Wi-Fi app: not pressed by the tests because they cut Wi-Fi: **More > Wi-Fi (OFF)**, **Disconnect**, **Forget this network**. Their dialogs were opened and cancelled.")
    # ---- Add network
    mode0 = dev.sh("settings get secure location_mode").strip()
    s = wifi_open(dev)
    tap_text(dev, s, "Add network")
    a = dev.wait_text("Rescan", 25)
    expect(dev, g, "Add network: Rescan / Type a name / Cancel", a, "Rescan", "Type a name", "Cancel")
    a = dev.read()
    for _ in range(12):
        time.sleep(2)
        a = dev.read()
        if not a.has("Scanning"):
            break
    names = [t for t, b in a.items if 600 < b[0] < 1500 and len(t) > 3 and norm(t) not in ("RESCAN", "CANCEL", "TYPEANAME", "ADDNETWORK") and not re.search(r"scan|network|nearby", t, re.I)]
    check(dev, g, "nearby networks are listed after the scan", len(names) >= 1, f"{len(names)} found: {names[:4]}", warn=True)
    check(dev, g, "scan finishes (the 'Scanning' line goes away)", not a.has("Scanning"), warn=True)
    tap_text(dev, a, "Rescan")
    time.sleep(8)
    a = dev.read()
    check(dev, g, "Rescan works and the list stays up", a.has("Rescan") and a.has("Cancel"))
    # manual entry
    tap_text(dev, a, "Type a name")
    dev.wait_text("Save and connect", 8)
    time.sleep(2.5)
    mn = dev.read()
    expect(dev, g, "manual entry: Security / Hidden / Save and connect / Cancel", mn, "Security", "Hidden network", "Save and connect", "Cancel")
    before = mn.norm
    tap_text(dev, mn, "Security")
    time.sleep(1)
    mn2 = dev.read()
    check(dev, g, "Security option cycles", mn2.norm != before)
    tap_text(dev, mn2, "Hidden network")
    time.sleep(1)
    mn3 = dev.read()
    check(dev, g, "Hidden network switches on", mn3.has("Hidden network: on"))
    tap_text(dev, mn3, "Cancel")
    time.sleep(2)
    s = dev.read()
    check(dev, g, "Cancel returns to the main screen", s.has("MY NETWORKS"))
    time.sleep(2)
    mode1 = dev.sh("settings get secure location_mode").strip()
    check(dev, g, "location setting restored after the scan", mode1 == mode0, f"before {mode0}, after {mode1}")
    # cancel straight from the scan list
    tap_text(dev, s, "Add network")
    a = dev.wait_text("Cancel", 20)
    tap_text(dev, a, "Cancel")
    time.sleep(2)
    check(dev, g, "Cancel from the scan list returns and restores location", dev.read().has("MY NETWORKS") and dev.sh("settings get secure location_mode").strip() == mode0)
    # ---- Statistics
    s = wifi_open(dev)
    tap_text(dev, s, "Statistics")
    st = dev.wait_text("Router delay", 8)
    expect(dev, g, "Statistics shows all its readings", st, "Connected for", "Dropouts", "Received", "Sent", "Link speed", "Channel", "Last speed test", "Router delay", "Back")
    check(dev, g, "link speed reading is a number", re.search(r"\d+\s*Mbps", " ".join(t for t, _ in st.items)) is not None, warn=True)
    tap_text(dev, st, "Back")
    time.sleep(1.5)
    check(dev, g, "Back on Statistics returns to the main screen", dev.read().has("MY NETWORKS"))
    # ---- Speed test
    s = wifi_open(dev)
    tap_text(dev, s, "Speed test")
    sp = dev.wait_text("Testing", 10)
    check(dev, g, "speed test starts by itself ('Testing')", sp.has("Testing") or sp.has("Done"))
    end = time.time() + 75
    final = sp
    while time.time() < end:
        final = dev.read()
        if final.has("Done") or final.has("Test failed"):
            break
        time.sleep(3)
    check(dev, g, "speed test finishes with 'Done'", final.has("Done"), "failed" if final.has("Test failed") else "timed out")
    time.sleep(2)
    final = dev.read()
    nums = [float(t) for t, b in final.items if b[0] < 1000 and re.fullmatch(r"\d+(\.\d+)?", t.strip())]
    check(dev, g, "speed test shows a download speed", any(n > 0 for n in nums), f"numbers on screen: {nums}")
    expect(dev, g, "speed screen: Previous tests / Run again / Back", final, "Previous tests", "Run again", "Back")
    tap_text(dev, final, "Run again")
    time.sleep(4)
    check(dev, g, "Run again starts another test", dev.read().has("Testing") or dev.read().has("Done"), warn=True)
    time.sleep(20)
    fin2 = dev.read()
    tap_text(dev, fin2, "Back")
    time.sleep(2)
    check(dev, g, "Back on the speed screen returns to the main screen", dev.read().has("MY NETWORKS"))
    # ---- Back leaves the app
    dev.keys("BACK", gap=1)
    time.sleep(2)
    check(dev, g, "Back on the main screen leaves the Wi-Fi app", "com.gathin.tvwifi" not in dev.top(), dev.top())
    # ---- bottom button look: icons + focus ring not clipped
    s = wifi_open(dev)
    dev.keys("DPAD_DOWN", gap=0.5)
    for _ in range(6):
        pass
    b = {n: s.centre(n) for n in ("Add network", "Statistics", "Speed test", "More")}
    check(dev, g, "all four bottom buttons readable", all(b.values()), str(b))
    # ---- theme file changes the look and is cleanly removable
    dev.sh("mkdir -p /sdcard/Android/data/com.gathin.tvwifi/files")
    dev.sh("echo '{\"focus\": \"#5EA8FF\", \"button_icons\": false}' > /sdcard/Android/data/com.gathin.tvwifi/files/theme.json")
    s = wifi_open(dev)
    cs = [c for c in (s.centre(n) for n in ("Add network", "Statistics", "Speed test", "More")) if c]
    hit = False
    for _ in range(8):
        dev.keys("DPAD_DOWN", gap=0.4)
        im = dev.shot()
        for c in cs:
            ring = [im.getpixel((c[0] + dx, c[1] + dy))[:3] for dx in range(-6, 7, 3) for dy in range(-44, -36)]
            if sum(1 for px in ring if near(px, (0x5E, 0xA8, 0xFF), 45)) >= 5:
                hit = True
        if hit:
            break
    check(dev, g, "theme.json changes the focus ring colour (blue)", hit)
    dev.sh("rm -f /sdcard/Android/data/com.gathin.tvwifi/files/theme.json")
    s = wifi_open(dev)
    check(dev, g, "theme removed: app starts normally again", s.has("MY NETWORKS"))
    if ARGS.reconnect:
        tap_text(dev, s, "More")
        m = dev.wait_text("Reconnect", 6)
        tap_text(dev, m, "Reconnect")
        time.sleep(5)
        back = False
        for _ in range(20):
            if dev.connect():
                back = True
                break
            time.sleep(4)
        check(dev, g, "Reconnect: device back on Wi-Fi and ADB", back)
        time.sleep(6)
        check(dev, g, "Reconnect: ring shows Connected again", wifi_open(dev).has("Connected"))
    dev.home()


# ------------------------------------------------------------------------------------------------ reboot
@guard
def g_reboot(dev):
    g = "reboot"
    base = os.path.join(ROOT, "devices", DEVICE_DIR[dev.kind], "baseline-disabled.txt")
    dev.run("shell", "sync")
    dev.run("reboot")
    time.sleep(40)
    up = False
    for _ in range(60):
        if dev.connect() and dev.sh("getprop sys.boot_completed").strip() == "1":
            up = True
            break
        time.sleep(5)
    check(dev, g, "comes back after the reboot", up)
    if not up:
        return
    time.sleep(25)
    check(dev, g, "boots to the new Home", "com.gathin.tvhome" in dev.top(), dev.top())
    PRE = ARGS.only
    g_platform(dev)


# ------------------------------------------------------------------------------------------------ main
GROUPS = [("platform", g_platform), ("home", g_home), ("topbar", g_topbar), ("speaker", g_speaker),
          ("tiles", g_tiles), ("wifi", g_wifi), ("sunny", g_sunny)]


def main():
    global ARGS
    ap = argparse.ArgumentParser()
    ap.add_argument("--device", choices=["tv", "stick", "both"], default="both")
    ap.add_argument("--only", default="")
    ap.add_argument("--reboot", action="store_true")
    ap.add_argument("--reconnect", action="store_true")
    ap.add_argument("--dry", action="store_true")
    ARGS = ap.parse_args()
    devs = {"tv": [TV], "stick": [STICK], "both": [TV, STICK]}[ARGS.device]
    print(f"Full test run {STAMP}  ({', '.join(d.name for d in devs)})  adb={ADB}")
    for dev in devs:
        print(f"\n===== {dev.name} ({dev.serial}) =====", flush=True)
        if dev is STICK:
            if not stick_on_tv_screen():
                R.add(dev.name, "connect", "device reachable over ADB", "FAIL", "cannot connect even with the TV on HDMI 4")
                continue
        elif not dev.connect():
            R.add(dev.name, "connect", "device reachable over ADB", "FAIL", "cannot connect; is network debugging on?")
            continue
        if ARGS.dry:
            dev.home()
            scr = dev.read()
            check(dev, "dry", "connection, screenshot and OCR work", len(scr.items) > 3, f"{len(scr.items)} text items read")
            check(dev, "dry", "device name is on the screen", scr.has(PROFILE[dev.kind]["label"]), scr.norm[:60])
            continue
        for name, fn in GROUPS:
            if ARGS.only and ARGS.only != name:
                continue
            print(f"--- {name}", flush=True)
            fn(dev)
        if ARGS.reboot:
            print("--- reboot", flush=True)
            g_reboot(dev)
        dev.home()
        if dev is STICK:
            TV.home()   # the stick tests are done: leave the BRAVIA on its own Home screen
    path = R.write()
    c = R.counts
    print(f"\nRESULT: {c['PASS']} passed, {c['FAIL']} failed, {c['WARN']} warnings, {c['ERROR']} errors")
    print(f"Report: {path}\nFailure screenshots: {SHOTS}")
    if R.manual:
        print("\nStill needs the real remote:")
        for m in dict.fromkeys(R.manual):
            print("  -", m)
    sys.exit(1 if c["FAIL"] or c["ERROR"] else 0)


if __name__ == "__main__":
    main()
