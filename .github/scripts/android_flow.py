"""Opens a real folder on an emulator, renames its files, undoes that, and checks the storage each time."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
APP = "com.namecraft.app"
FOLDER = "/sdcard/Documents/NcTest"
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


def files(folder=None):
    return sorted(shell(f"ls {folder or FOLDER}").split())


def expect(names):
    for _ in range(15):
        if files() == sorted(names):
            print("storage:", files())
            return
        time.sleep(1)
    fail(f"expected {sorted(names)}, found {files()}")


ORIGINAL = ["IMG_1.jpg", "IMG_2.jpg", "notes.txt", "photo.jpg"]
RENAMED = ["trip_" + name for name in ORIGINAL]

adb("install", "-r", "-g", APK)
# Right after its start Android is still busy with itself, and everything on it seems to hang.
settled = time.time() + 150
while time.time() < settled:
    load = float(shell("cat /proc/loadavg").split()[0])
    if load < 4:
        break
    time.sleep(5)
print("Load:", load)
shell(f"rm -rf {FOLDER}; mkdir -p {FOLDER}; cd {FOLDER} && for f in {' '.join(ORIGINAL[:3])}; do echo $f > $f; done")
adb("push", "composeApp/src/desktopTest/resources/details/exif.jpg", f"{FOLDER}/photo.jpg")
# "am" reports errors in its output only.
print("Start:", shell(f"am start -W -n {APP}/com.namecraft.android.MainActivity 2>&1", check=False).split("\n"))
time.sleep(6)
snap("start")

if find(lambda t: t == "Preview", 40) is None:
    fail("the app did not start")


def choose(name):
    """Goes through the system's folder picker, which is open or about to be."""
    # The first start of the picker can take a while on an emulator.
    if find(lambda t: t in ("Documents", "Show roots"), 60) is None:
        fail("the system folder picker did not open")
    snap("picker")
    # The picker may open anywhere; go through the storage root when the folder is not in sight.
    if find(lambda t: t == "Documents", 8) is None:
        drawer = find(lambda t: t == "Show roots", 5)
        if drawer is None:
            fail("the system folder picker did not open")
        tap(drawer)
        root = find(lambda t: "sdk" in t.lower() or "internal" in t.lower() or "android" in t.lower(), 5)
        if root is None:
            fail("no storage in the folder picker")
        tap(root)
    for attempt in range(3):
        press("Documents")
        # The list may still move while it loads, so the tap can miss.
        if find(lambda t: t == name, 10) is not None:
            break
    press(name)
    snap("folder")
    confirm = find(lambda t: t.lower() in ("use this folder", f"allow access to \"{name.lower()}\"", "select"), 10)
    if confirm is None:
        fail("the folder cannot be chosen")
    tap(confirm)
    time.sleep(1)
    snap("consent")
    allow = find(lambda t: t.lower() == "allow", 5)
    if allow is not None:
        tap(allow)
    snap("chosen")


press("Open folder")
choose("NcTest")
if find(lambda t: "IMG_1" in t) is None:
    fail("the files are not listed")
snap("opened")

press("Rules")
fields = [n for n in nodes() if n.get("class") == "android.widget.EditText"]
if len(fields) < 4:
    fail(f"expected the fields of the simple rules, found {len(fields)}")
tap(fields[3])
shell("input text trip_")
time.sleep(1)
snap("rules")
shell("input keyevent KEYCODE_ESCAPE")
time.sleep(1)

# The open folder and the rules must survive a new activity.
shell("settings put system font_scale 1.15")
time.sleep(5)
press("Preview")
if find(lambda t: "IMG_1" in t, 10) is None:
    fail("the open folder was lost when Android recreated the activity")
snap("preview")
rename = find(lambda t: t.startswith("Rename 4"))
if rename is None:
    fail("the rename button does not offer 4 items")
tap(rename)
expect(RENAMED)
snap("renamed")

press("Undo")
expect(ORIGINAL)
for name in ORIGINAL[:3]:
    if shell(f"cat {FOLDER}/{name}").strip() != name:
        fail(f"{name} has other contents now")
snap("undone")

# The date a photo was taken comes from inside the file. The prefix is still there.
press("Rules")
tap(next(n for n in nodes() if n.get("class") == "android.widget.EditText"))
shell("input text '{exif_date}-{n}'")
time.sleep(1)
shell("input keyevent KEYCODE_ESCAPE")
time.sleep(1)
press("Preview")
snap("photo")
rename = find(lambda t: t.startswith("Rename 4"))
if rename is None:
    fail("the rename button does not offer 4 items")
tap(rename)
for _ in range(15):
    if "trip_2026-07-04-4.jpg" in files():
        break
    time.sleep(1)
else:
    fail(f"the photo did not get its date: {files()}")
print("storage:", files())
press("Undo")
expect(ORIGINAL)
shell("settings put system font_scale 1.0")
time.sleep(4)


# Copying and moving to another folder, with the app killed in the middle.
FROM, TO = "/sdcard/Documents/NcFrom", "/sdcard/Documents/NcTo"
COUNT = 40


def checksums(folder):
    """By name. The rules from above still apply, so that files arrive under new names."""
    lines = shell(f"md5sum {folder}/* 2>/dev/null", check=False).splitlines()
    return {line.split()[1].split("/")[-1]: line.split()[0] for line in lines}


def scroll_to(label):
    for _ in range(12):
        node = find(lambda t: t == label, 1)
        if node is not None:
            return node
        shell("input swipe 500 1500 500 900 300")
        time.sleep(1)
    fail(f"'{label}' is not on the screen")


def interrupt(mode, before):
    """Starts the batch, kills the app once some files are there, and lets it go on after a new start."""
    shell(f"rm -rf {TO}; mkdir -p {TO}; echo theirs > {TO}/mine.txt")
    mine = checksums(TO)
    wanted = sorted([*before.values(), *mine.values()])
    press("Open folder")
    choose("NcFrom")
    if find(lambda t: t.startswith("v1.bin")) is None:
        fail("the files are not listed")
    press("Rules")
    tap(scroll_to(mode))
    choose("NcTo")
    snap(f"{mode}-destination")
    press("Preview")
    button = find(lambda t: t.startswith(f"{mode} {COUNT}"))
    if button is None:
        fail(f"the button does not offer to {mode.lower()} {COUNT} items")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", button.get("bounds")))
    # All in one shell command, since each call takes longer than several files do.
    print(mode, "killed with", shell(
        f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}; n=0; while [ $n -lt 2000 ]; do n=$((n+1)); "
        f"if [ $(ls {TO} | wc -l) -ge 8 ]; then am force-stop {APP}; break; fi; done; ls {TO} | wc -l"
    ).strip(), "files there")
    left, there = checksums(FROM), checksums(TO)
    parts = [name for name in there if name.startswith("__nc_part_")]
    print("After the kill:", len(left), "here,", len(there), "there, of these in progress:", shell(f"ls -l {TO} | grep __nc_part_", check=False).strip() or "none")
    if not set(before.values()) <= set(left.values()) | set(there.values()):
        fail("a file is lost")
    for name, checksum in there.items():
        if name not in parts and checksum not in wanted:
            fail(f"{name} is damaged")
    if len(there) - len(parts) > COUNT:
        fail("everything was done before the kill, so this checks nothing")

    shell(f"am start -W -n {APP}/com.namecraft.android.MainActivity")
    time.sleep(4)
    press("Preview")
    if find(lambda t: t == "Continue", 15) is None:
        fail("the app does not offer to go on")
    snap(f"{mode}-unfinished")
    press("Continue")
    for _ in range(60):
        if find(lambda t: t == "Continue", 1) is None and sorted(checksums(TO).values()) == wanted:
            break
        time.sleep(1)
    time.sleep(3)
    snap(f"{mode}-continued")
    if sorted(checksums(TO).values()) != wanted or not mine.items() <= checksums(TO).items():
        fail(f"it did not end well: {files(TO)}")
    if checksums(FROM) != (before if mode == "Copy" else {}):
        fail(f"the originals are wrong: {files(FROM)}")
    print(mode, "went on after the kill: all", COUNT, "files are there and unharmed")


shell(f"rm -rf {FROM}; mkdir -p {FROM}")
shell(f"for i in $(seq 1 {COUNT}); do dd if=/dev/urandom of={FROM}/v$i.bin bs=1048576 count=3 2>/dev/null; done")
originals = checksums(FROM)
if len(originals) != COUNT:
    fail(f"only {len(originals)} test files")
press("More")
press("Settings")
press("Advanced")
switch = find(lambda t: t == "Copy or move to another folder")
if switch is None:
    fail("there is no switch for transfers")
tap(switch)
snap("switched")
shell("input keyevent KEYCODE_BACK")
time.sleep(1)
interrupt("Copy", originals)
interrupt("Move", originals)
press("Undo")
for _ in range(40):
    if checksums(FROM) == originals:
        break
    time.sleep(1)
snap("moved-back")
if checksums(FROM) != originals or files(TO) != ["mine.txt"]:
    fail(f"undo did not bring all back: {files(FROM)}, {files(TO)}")
print("Undo moved all back")
if not shell(f"pidof {APP}", check=False).strip():
    fail("the app is not running any more")
shell(f"am force-stop {APP}")
time.sleep(3)
again = shell(f"am start -W -n {APP}/com.namecraft.android.MainActivity")
print("Second start:", re.search(r"TotalTime: (\d+)", again).group(1), "ms")
print("PASSED")
