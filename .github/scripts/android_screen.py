"""Reads and taps the screen of an emulator. Used by the checks next to it."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
APP = "com.namecraft.app"
START = f"am start -W -n {APP}/com.namecraft.android.MainActivity"
os.makedirs(OUT, exist_ok=True)
shots = 0


def adb(*args, check=True):
    done = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    text = done.stdout.decode("utf-8", "replace")
    if check and done.returncode:
        raise SystemExit(f"adb {' '.join(args)} failed: {text}{done.stderr.decode('utf-8', 'replace')}")
    return text


def shell(command, check=True):
    return adb("shell", command, check=check)


def snap(name):
    global shots
    shots += 1
    png = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    open(f"{OUT}/{shots:02d}-{name}.png", "wb").write(png)


def nodes():
    shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", check=False)
    raw = shell("cat /sdcard/ui.xml", check=False)
    try:
        return list(ET.fromstring(raw).iter("node"))
    except ET.ParseError:
        return []


def find(match, seconds=40):
    end = time.time() + seconds
    while time.time() < end:
        shown = nodes()
        blocker = next((n for n in shown if (n.get("text") or "").endswith("isn't responding")), None)
        if blocker is not None:
            print("Dismissed:", blocker.get("text"))
            if "Name Craft" in blocker.get("text"):
                fail("the app stopped responding")
            tap(next(n for n in shown if n.get("text") == "Close app"))
            continue
        for node in shown:
            if match(node.get("text") or "") or match(node.get("content-desc") or ""):
                return node
        time.sleep(1)
    return None


def tap(node):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    time.sleep(1.5)


def fail(reason):
    snap("failed")
    print("On screen:", [n.get("text") or n.get("content-desc") for n in nodes() if n.get("text") or n.get("content-desc")])
    print("Crashes:", adb("logcat", "-b", "crash", "-d", check=False)[-6000:])
    print("Process:", shell(f"pidof {APP}", check=False), shell("dumpsys activity activities | grep -E 'topResumed|Hist|mResumed' | head -20", check=False))
    log = adb("logcat", "-b", "all", "-d", check=False)
    open(f"{OUT}/logcat.txt", "w", encoding="utf-8").write(log)
    print("About the app:")
    for line in [l for l in log.splitlines() if APP in l and re.search("kill|died|stop|crash|start proc", l, re.I)][-25:]:
        print("  ", line[:300])
    raise SystemExit(f"FAILED: {reason}")


def press(label, seconds=40):
    wanted = label.lower()
    node = find(lambda text: text.lower() == wanted, seconds)
    if node is None:
        fail(f"'{label}' is not on the screen")
    tap(node)


def scroll_to(label):
    for _ in range(12):
        node = find(lambda t: t == label, 1)
        if node is not None:
            return node
        shell("input swipe 500 1500 500 900 300")
        time.sleep(1)
    fail(f"'{label}' is not on the screen")


def install():
    adb("install", "-r", "-g", APK)
    # Right after its start Android is still busy with itself, and everything on it seems to hang.
    settled = time.time() + 150
    while time.time() < settled:
        load = float(shell("cat /proc/loadavg").split()[0])
        if load < 4:
            break
        time.sleep(5)
    print("Load:", load)
