"""Lets a packaged program update itself from a server on this machine, and checks what becomes of it.

desktop_update.py <program> <new package> <new version>
"""
import base64, functools, glob, hashlib, http.server, json, os, plistlib, shutil, subprocess, sys, tempfile, threading, time

PROGRAM, PACKAGE, VERSION = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2]), sys.argv[3]
WINDOWS, MAC = os.name == "nt", sys.platform == "darwin"
IMAGE = PROGRAM.endswith(".AppImage")
work = tempfile.mkdtemp(prefix="nc-update-")
site, settings = os.path.join(work, "site"), os.path.join(work, "settings")
release = os.path.join(site, f"v{VERSION}")
os.makedirs(release)
os.makedirs(settings)


def digest(path):
    return hashlib.sha256(open(path, "rb").read()).hexdigest()


def openssl(*args):
    return subprocess.run(["openssl", *args], check=True, capture_output=True, cwd=work).stdout


def write(path, text):
    open(path, "w", encoding="utf-8", newline="\n").write(text)


# A release like a real one, with a key that only this run knows.
suffix = next(s for s in ("windows-x64.msi", "windows-x64-portable.zip", "macos-arm64.dmg", "linux-x64.AppImage") if PACKAGE.endswith(s) or s.endswith(".msi") and PACKAGE.endswith(".msi") or s.endswith(".dmg") and PACKAGE.endswith(".dmg"))
name = f"NameCraft-{VERSION}-{suffix}"
shutil.copy(PACKAGE, os.path.join(release, name))
sums = os.path.join(release, "SHA256SUMS.txt")
write(sums, f"{digest(PACKAGE)}  {name}\n")
openssl("genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048", "-out", "key.pem")
public = base64.b64encode(openssl("pkey", "-in", "key.pem", "-pubout", "-outform", "DER")).decode()
write(sums + ".sig", base64.b64encode(openssl("dgst", "-sha256", "-sign", "key.pem", sums)).decode())
write(os.path.join(site, "latest.json"), json.dumps({"tag_name": f"v{VERSION}", "body": "- Newer", "html_url": ""}))
handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=site)
server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler)
threading.Thread(target=server.serve_forever, daemon=True).start()
address = f"http://127.0.0.1:{server.server_port}"
source = os.path.join(work, "source.json").replace("\\", "/")
write(source, json.dumps({
    "latest": f"{address}/latest.json", "latestSums": address, "downloads": address, "publicKey": public, "installAtStart": True,
}))

folder = os.path.dirname(PROGRAM)
app = PROGRAM.split(".app/")[0] + ".app" if MAC else None


def is_new():
    if IMAGE:
        return digest(PROGRAM) == digest(PACKAGE)
    if MAC:
        try:
            return plistlib.load(open(os.path.join(app, "Contents", "Info.plist"), "rb"))["CFBundleShortVersionString"] == VERSION
        except (OSError, ValueError):
            return False
    for path in glob.glob(os.path.join(glob.escape(folder), "app", "*.cfg")):
        try:
            return f"app-version={VERSION}" in open(path, encoding="utf-8").read()
        except OSError:
            pass
    return False


def running():
    if WINDOWS:
        command = "$OutputEncoding=[Console]::OutputEncoding=[Text.Encoding]::UTF8; Get-CimInstance Win32_Process | ForEach-Object { \"$($_.ProcessId)|$($_.ExecutablePath)\" }"
        out = subprocess.run(["powershell", "-NoProfile", "-Command", command], capture_output=True).stdout.decode("utf-8", "replace")
        return {int(l.split("|")[0]) for l in out.splitlines() if l.strip().lower().endswith("|" + PROGRAM.lower())}
    out = subprocess.run(["ps", "-eo", "pid=,args="], capture_output=True, text=True).stdout
    # An AppImage runs from a folder of its own, where the program has this name.
    wanted = "/usr/bin/" if IMAGE else PROGRAM
    return {int(l.split()[0]) for l in out.splitlines() if wanted in l and ("Name Craft" in l or "name-craft" in l) and "desktop_update.py" not in l}


def end(message, code):
    print(message)
    for pid in running():
        subprocess.run(["taskkill", "/F", "/PID", str(pid)] if WINDOWS else ["kill", str(pid)], capture_output=True)
    server.shutdown()
    shutil.rmtree(work, ignore_errors=True)
    raise SystemExit(code)


print("Updating", PROGRAM, "to", VERSION)
if is_new():
    end("FAILED: it has this version already", 1)
environment = {**os.environ, "JAVA_TOOL_OPTIONS": f"-Dnamecraft.updateSource={source}", "APPDATA": settings, "XDG_CONFIG_HOME": settings}
output = open(os.path.join(work, "output.txt"), "wb")
began = time.time()
first = subprocess.Popen([PROGRAM], env=environment, stdout=output, stderr=output)
while time.time() - began < 150 and not is_new():
    # Asking for its state lets a program that has ended disappear. Until then it seems to run on.
    first.poll()
    time.sleep(1)
if not is_new():
    print(open(output.name, errors="replace").read()[-4000:])
    print("Ended:", first.poll(), "Running:", running(), "Beside it:", os.listdir(os.path.dirname(app or PROGRAM)))
    end("FAILED: it is still the old version", 1)
print(f"Replaced after {time.time() - began:.0f} s")
while time.time() - began < 210 and not running():
    time.sleep(1)
time.sleep(12)
pids = running()
if not pids or first.pid in pids:
    end(f"FAILED: the new version does not run: {pids}, the old one was {first.pid}", 1)
where = os.path.dirname(app or PROGRAM)
left = [f for f in os.listdir(where) if f.startswith(".") and ("new" in f or "update" in f)]
if left:
    end(f"FAILED: something is left behind: {left}", 1)
if not MAC and any("updates" in dirs for _, dirs, _ in os.walk(settings)):
    end("FAILED: the download is still there", 1)
end("Updated and started again", 0)
