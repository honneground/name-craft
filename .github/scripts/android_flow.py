"""Opens a real folder on an emulator, renames its files, undoes that, and checks the storage each time."""
import re, subprocess, time
from android_screen import *

FOLDER = "/sdcard/Documents/NcTest"


def files(folder=None):
    # A file may get another name while they are being listed, which "ls" takes for an error.
    return sorted(shell(f"ls {folder or FOLDER} 2>/dev/null", check=False).split())


def expect(names):
    for _ in range(15):
        if files() == sorted(names):
            print("storage:", files())
            return
        time.sleep(1)
    fail(f"expected {sorted(names)}, found {files()}")


ORIGINAL = ["IMG_1.jpg", "IMG_2.jpg", "notes.txt", "photo.jpg"]
RENAMED = ["trip_" + name for name in ORIGINAL]

install()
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
if "mInputShown=true" in shell("dumpsys input_method", check=False):
    fail("the keyboard came up by itself")

# A click shows what is in a file, and the back key closes that again.
press("photo.jpg")
if find(lambda t: t == "Picture: photo.jpg", 15) is None or find(lambda t: t == "640 × 360", 5) is None:
    fail("the picture does not show")
snap("picture")
press("Previous item")
# The file holds its own name, so it is on the screen as the title and as the text.
if len([n for n in nodes() if (n.get("text") or "").strip() == "notes.txt"]) < 2 or find(lambda t: t.startswith("This "), 1) is not None:
    fail("the text does not show")
snap("text")
shell("input keyevent KEYCODE_BACK")
time.sleep(1)
if find(lambda t: t == "Previous item", 2) is not None:
    fail("the back key does not close the viewer")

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
# The page is where it was left, which is further down.
for _ in range(2):
    shell("input swipe 500 900 500 1700 200")
    time.sleep(1)
tap(next(n for n in nodes() if n.get("class") == "android.widget.EditText"))
shell("input text '{exif_date}-{n}'")
time.sleep(1)
snap("photo-rule")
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


# Copying and moving to another folder, whatever happens to the app meanwhile.
FROM, TO = "/sdcard/Documents/NcFrom", "/sdcard/Documents/NcTo"
COUNT, SIZE = 40, 8


def checksums(folder):
    """By name. The rules from above still apply, so that files arrive under new names."""
    lines = shell(f"md5sum {folder}/* 2>/dev/null", check=False).splitlines()
    return {line.split()[1].split("/")[-1]: line.split()[0] for line in lines}


def app_log():
    """What the app and the system say about its way back."""
    lines = adb("logcat", "-d", "-v", "time", check=False).splitlines()
    for line in [l for l in lines if " NameCraft" in l or "NameCraft(" in l or (APP in l and re.search("Scheduling restart|Start proc|Killing", l))][-14:]:
        print("   ", line[:220])


def start(mode, then, folders=None):
    """Starts a batch from a fresh app and runs the command [then] once some files are there."""
    global wanted, mine
    shell(f"am force-stop {APP}; rm -rf {TO}; mkdir -p {TO}; echo theirs > {TO}/mine.txt")
    mine = checksums(TO)
    wanted = sorted([*originals.values(), *mine.values()])
    shell(START)
    time.sleep(3)
    press("Open folder")
    choose("NcFrom")
    if find(lambda t: t.startswith("v1.bin")) is None:
        fail("the files are not listed")
    press("Rules")
    tap(scroll_to(mode))
    choose("NcTo")
    if folders:
        tap(scroll_to("New"))
        tap(scroll_to(folders))
    snap(f"{mode}-destination")
    press("Preview")
    button = find(lambda t: t.startswith(f"{mode} {COUNT}"))
    if button is None:
        fail(f"the button does not offer to {mode.lower()} {COUNT} items")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", button.get("bounds")))
    adb("logcat", "-c", check=False)
    # All in one shell command, since each call takes longer than several files do.
    print(shell(
        f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}; n=0; while [ $n -lt 3000 ]; do n=$((n+1)); "
        f"if [ $(ls {TO} {TO}/bin 2>/dev/null | wc -l) -ge 8 ]; then {then}; break; fi; done; ls {TO} | wc -l", check=False
    ).strip())


def check_middle():
    """Every file must exist in full, and the batch must not be over."""
    left, there = checksums(FROM), checksums(TO)
    parts = [name for name in there if name.startswith("__nc_part_")]
    print("In the middle:", len(left), "here,", len(there), "there, of these in progress:", len(parts))
    if not set(originals.values()) <= set(left.values()) | set(there.values()):
        fail("a file is lost")
    for name, checksum in there.items():
        if name not in parts and checksum not in wanted:
            fail(f"{name} is damaged")
    if len(there) - len(parts) > COUNT:
        fail("everything was done already, so this checks nothing")


def arrives(what, seconds, mode="Copy", required=True):
    began = time.time()
    while time.time() - began < seconds:
        names = files(TO)
        if len(names) == COUNT + 1 and not any(name.startswith("__nc") for name in names):
            time.sleep(2)
            there = checksums(TO)
            if sorted(there.values()) != wanted or not mine.items() <= there.items():
                fail(f"{what}: it did not end well: {names}")
            if checksums(FROM) != (originals if mode == "Copy" else {}):
                fail(f"{what}: the originals are wrong: {files(FROM)}")
            print(f"{what}: all {COUNT} files arrived unharmed after {time.time() - began:.0f} s")
            app_log()
            return True
        time.sleep(1)
    if required:
        app_log()
        fail(f"{what}: only {len(files(TO)) - 1} files after {seconds} s")
    return False


shell(f"rm -rf {FROM}; mkdir -p {FROM}")
shell(f"for i in $(seq 1 {COUNT}); do dd if=/dev/urandom of={FROM}/v$i.bin bs=1048576 count={SIZE} 2>/dev/null; done")
originals = checksums(FROM)
if len(originals) != COUNT:
    fail(f"only {len(originals)} test files")
press("More")
press("Settings")

# Whatever GitHub says will do, as long as the app gets to hear it.
press("General")
tap(scroll_to("Check now"))
ANSWERS = ("This is the latest version", "No version has been published yet", "Later", "Too many requests from this network. Try again in an hour.")
reached = False
for attempt in range(6):
    answer = find(lambda t: t in ANSWERS or t.startswith("No answer") or t.startswith("The answer"), 25)
    text = "nothing" if answer is None else answer.get("text")
    print("Check for updates:", text)
    if text in ANSWERS:
        break
    # The app's own reason, and whether the device itself gets there at this moment.
    reachable = shell("nc -w 8 api.github.com 443 < /dev/null > /dev/null 2>&1; echo $?", check=False).strip() == "0"
    reached = reached or reachable
    print("The device reaches GitHub:", reachable, adb("logcat", "-d", "-v", "time", "-s", "NameCraft", check=False)[-3000:])
    time.sleep(8)
    press("Check again")
    time.sleep(1)
else:
    if reached:
        fail("the check for updates does not get through")
    # Nothing on this device gets there, so it says nothing about the app.
    print("::warning::GitHub cannot be reached from this emulator, so the check for updates was not tested")
snap("updates")
if text == "Later":
    tap(answer)
press("Advanced")
switch = find(lambda t: t == "Copy or move to another folder")
if switch is None:
    fail("there is no switch for transfers")
tap(switch)
snap("switched")

# The samples close the settings and are only names.
tap(scroll_to("Open"))
if find(lambda t: t.startswith("meeting_notes"), 10) is None:
    fail("the sample files do not open")
snap("samples")

# A forced stop also takes away what the app had arranged with the system, so it goes on when it is opened.
for mode in ("Copy", "Move"):
    start(mode, f"am force-stop {APP}")
    check_middle()
    shell(START)
    arrives(f"{mode}, forced to stop and opened again", 120, mode)
    snap(f"{mode}-continued")
press("Preview")
press("Undo")
for _ in range(60):
    if files(FROM) == sorted(originals) and files(TO) == ["mine.txt"]:
        break
    time.sleep(1)
if checksums(FROM) != originals or files(TO) != ["mine.txt"]:
    fail(f"undo did not bring all back: {files(FROM)}, {files(TO)}")
print("Undo moved all back")

# Into a folder that has to be made first, and that is gone again afterwards.
start("Move", "true", folders="Type")
for _ in range(60):
    if sorted(checksums(f"{TO}/bin").values()) == sorted(originals.values()) and not files(FROM):
        break
    time.sleep(1)
else:
    app_log()
    fail(f"the files are not in their new folder: {files(FROM)}, {files(TO)}, {files(TO + '/bin')}")
snap("new-folder")
press("Preview")
press("Undo")
for _ in range(60):
    if files(FROM) == sorted(originals) and files(TO) == ["mine.txt"]:
        break
    time.sleep(1)
if checksums(FROM) != originals or files(TO) != ["mine.txt"]:
    fail(f"undo did not take the new folder away: {files(FROM)}, {files(TO)}")
print("Files went into a new folder and back")

# Another app in front, and this one swiped away.
start("Copy", "input keyevent KEYCODE_HOME")
service = shell(f"dumpsys activity services {APP}", check=False)
if "TransferService" not in service or "isForeground=true" not in service:
    fail(f"no service keeps the app alive: {service[:1500]}")
if f"pkg={APP}" not in shell("dumpsys notification", check=False):
    fail("there is no notification")
shell("input swipe 540 5 540 1500 300")
time.sleep(4)
snap("notification")
shell("input keyevent KEYCODE_BACK")
stacks = shell("am stack list", check=False)
block = next((part for part in re.split(r"(?m)^(?=\S*(?:Stack|Task) id=)", stacks) if APP in part), "")
number = re.search(r"id=(\d+)", block)
if number is None:
    print("NOTE: could not swipe the app away:", stacks[:600])
else:
    print("Swiped away:", shell(f"am stack remove {number.group(1)} 2>&1", check=False).strip() or "yes")
arrives("In the background", 180)
snap("background-done")

# The system takes the process away, as it does when it needs the memory.
start("Copy", f"input keyevent KEYCODE_HOME; su 0 kill -9 $(pidof {APP})")
check_middle()
if not arrives("Process killed, came back by itself", 100, required=False):
    print("NOTE: the service did not come back, so the job has to")
    print(shell(f"cmd jobscheduler run -f {APP} 1 2>&1", check=False).strip())
    arrives("Process killed, continued by the job", 120)
snap("killed-done")

# Android 15 and later: the six hours for the service are over, and then the minutes for the job.
if int(shell("getprop ro.build.version.sdk")) >= 35:
    shell("device_config put activity_manager data_sync_fgs_timeout_duration 3000")
    start("Copy", "input keyevent KEYCODE_HOME")
    for command in ("is used up", "Job 2: going on"):
        for _ in range(40):
            if command in adb("logcat", "-d", "-s", "NameCraft", check=False):
                break
            time.sleep(0.5)
        else:
            app_log()
            fail(f"the log never said '{command}'")
    stopped = shell(f"cmd jobscheduler timeout {APP} 2>&1", check=False).strip()
    print("Stopping the job:", stopped)
    if "No matching" in stopped:
        app_log()
        fail(f"the job did not run on, with {len(files(TO)) - 1} of {COUNT} files there")
    check_middle()
    arrives("Out of time, continued by jobs", 150)
    shell("device_config delete activity_manager data_sync_fgs_timeout_duration")

# The device restarts, and nobody opens the app.
start("Copy", "sync; input keyevent KEYCODE_HOME")
subprocess.run(["adb", "reboot"], timeout=60)
time.sleep(10)
subprocess.run(["adb", "wait-for-device"], timeout=240)
for _ in range(120):
    if shell("getprop sys.boot_completed", check=False).strip() == "1" and "Documents" in shell("ls /sdcard", check=False):
        break
    time.sleep(2)
else:
    fail("the device did not come back")
time.sleep(5)
check_middle()
if f"{APP}/com.namecraft.android.TransferJobService" not in shell("dumpsys jobscheduler", check=False):
    fail("the system has forgotten the transfer")
# It would come within a quarter of an hour. Nothing else is different when it is told to do it now.
print(shell(f"cmd jobscheduler run -f {APP} 1 2>&1", check=False).strip())
arrives("Device restarted, continued by the job", 180)
snap("restarted-done")
listed = [l.strip() for l in shell("dumpsys jobscheduler", check=False).splitlines() if l.strip().startswith("JOB #") and APP in l]
if listed:
    fail(f"the system still has work for the app: {listed}")
shell(START)
time.sleep(4)
if find(lambda t: t == "Continue", 4) is not None:
    fail("something is still open")
if not shell(f"pidof {APP}", check=False).strip():
    fail("the app is not running any more")
shell(f"am force-stop {APP}")
time.sleep(3)
again = shell(f"am start -W -n {APP}/com.namecraft.android.MainActivity")
print("Second start:", re.search(r"TotalTime: (\d+)", again).group(1), "ms")
print("PASSED")
